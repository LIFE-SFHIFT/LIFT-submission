package com.lift.domain.localnotice.service;

import com.rometools.rome.feed.synd.SyndContent;
import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.io.SyndFeedInput;
import com.rometools.rome.io.XmlReader;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 지자체 게시판 RSS 피드를 조회해 표준화된 {@link RawFeedItem} 목록으로 변환한다.
 *
 * <p>지자체마다 CMS가 달라도 RSS 2.0/Atom 스펙 자체는 표준이므로, Rome 라이브러리로
 * 파싱하면 개별 파서를 지자체별로 만들 필요가 없다.
 * {@code com.lift.domain.lifetransition.service.Gov24CatalogClient}가 odcloud.kr
 * serviceList를 페이지 단위로 가져오는 것과 대응하는 역할이다.
 *
 * <p>RSS는 원래 "최근 소식"만 보여주는 포맷이라 한 번의 요청으로는 게시판마다 보통
 * 10건 안팎만 온다(사이트가 자체 CMS 기본 페이지 크기로 응답을 자름). 실제로는 동작구
 * 사례에서 {@code pageIndex} 쿼리 파라미터로 다음 페이지(더 예전 글)를 그대로 요청하면
 * 다른 항목이 오는 걸 확인했다 — 별도 스크래핑이 아니라 사이트가 공식 제공하는 RSS
 * 페이징 기능이다. 그래서 이 클래스는 {@code maxItems}를 채울 때까지 {@code pageIndex}를
 * 늘려가며 여러 번 요청해 누적한다.
 */
@Slf4j
@Component
public class LocalNoticeFeedFetcher {

    private static final int CONNECT_TIMEOUT_MS = (int) Duration.ofSeconds(5).toMillis();
    private static final int READ_TIMEOUT_MS = (int) Duration.ofSeconds(15).toMillis();
    private static final String USER_AGENT = "Mozilla/5.0 (compatible; LiftLocalNoticeBot/1.0)";

    /**
     * 한 소스당 최대 페이지 요청 수. maxItems가 커도 이 값을 넘겨 요청하지 않는다
     * (알 수 없는 사이트를 상대로 무한정 페이지를 넘기지 않기 위한 안전장치). 동작구처럼
     * 페이지당 10건인 게시판에서 maxItems=100을 채우려면 정확히 10페이지가 필요해
     * 여유 없이 10으로 두면 경계에서 어긋나기 쉬우므로 15로 잡는다.
     */
    private static final int MAX_PAGES = 15;

    /**
     * 이보다 오래된 게시글이 나오면 더 이상 과거로 가지 않고 멈춘다. 지원사업 공고는
     * 신청기한이 있어 너무 오래된 글은 이미 마감됐을 가능성이 높고, 게시판은 보통
     * 최신순 정렬이므로 이 기준을 넘는 순간 그 뒤 페이지는 더 오래된 글만 나온다.
     */
    private static final int STALE_CUTOFF_DAYS = 180;

    /** 페이지 요청 사이 예의상 두는 간격(서버에 짧은 시간에 연속 요청을 몰아치지 않기 위함). */
    private static final long PAGE_REQUEST_DELAY_MS = 250;

    /** RSS 항목이 HTML 태그를 포함한 요약을 줄 때가 많아, 태그만 제거한 평문으로 정리한다. */
    private static final java.util.regex.Pattern HTML_TAG = java.util.regex.Pattern.compile("<[^>]+>");

    public FetchResult fetch(String feedUrl, int maxItems) {
        int target = Math.max(1, maxItems);
        Instant staleCutoff = Instant.now().minus(STALE_CUTOFF_DAYS, ChronoUnit.DAYS);
        // guid 기준으로 중복을 걸러 누적한다(페이지네이션 파라미터를 사이트가 무시하고 같은
        // 페이지를 반복해서 주는 경우, 새 항목이 하나도 안 늘면 그 자리에서 멈춘다).
        Map<String, RawFeedItem> accumulated = new LinkedHashMap<>();

        for (int page = 1; page <= MAX_PAGES && accumulated.size() < target; page++) {
            String pageUrl = page == 1 ? feedUrl : appendPageIndex(feedUrl, page);
            List<RawFeedItem> pageItems;
            try {
                pageItems = fetchOnePage(pageUrl);
            } catch (Exception e) {
                if (page == 1) {
                    // 첫 페이지 자체가 실패하면 이 소스는 이번 동기화에서 완전히 실패로 본다.
                    log.warn("지자체 RSS 수집 실패. feedUrl={}", feedUrl, e);
                    return FetchResult.failure(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                }
                // 2페이지 이후 실패는 "이 소스는 페이지네이션을 지원하지 않는다"로 보고
                // 지금까지 모은 것만 반환한다(전체 실패로 처리하지 않는다).
                log.debug("지자체 RSS {}페이지 조회 실패, 여기까지만 수집. feedUrl={}", page, feedUrl, e);
                break;
            }

            if (pageItems.isEmpty()) {
                break; // 더 이상 줄 게 없음(끝까지 다 읽었거나 페이징 미지원)
            }

            int beforeSize = accumulated.size();
            for (RawFeedItem item : pageItems) {
                accumulated.putIfAbsent(item.guid(), item);
            }
            if (accumulated.size() == beforeSize) {
                // 새 항목이 하나도 안 늘었다 = 이 사이트는 pageIndex를 무시하고 같은 페이지를
                // 반복해서 주는 것으로 판단, 더 요청해봐야 의미 없다.
                break;
            }

            boolean reachedStaleItem = pageItems.stream()
                    .anyMatch(item -> item.publishedAt() != null && item.publishedAt().isBefore(staleCutoff));
            if (reachedStaleItem) {
                break; // 게시판은 보통 최신순 정렬 — 오래된 글이 보이면 그 뒤로는 더 오래된 글뿐
            }

            if (page < MAX_PAGES && accumulated.size() < target) {
                sleepBriefly();
            }
        }

        List<RawFeedItem> items = accumulated.values().stream().limit(target).toList();
        return FetchResult.success(items);
    }

    private List<RawFeedItem> fetchOnePage(String pageUrl) throws Exception {
        URL url = URI.create(pageUrl).toURL();
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", USER_AGENT);

        try (InputStream input = connection.getInputStream()) {
            SyndFeed feed = new SyndFeedInput().build(new XmlReader(input));
            List<RawFeedItem> items = new ArrayList<>();
            for (SyndEntry entry : feed.getEntries()) {
                RawFeedItem item = toRawItem(entry);
                if (item != null) {
                    items.add(item);
                }
            }
            return items;
        }
    }

    /** feedUrl에 pageIndex 쿼리 파라미터를 덧붙인다. 이미 pageIndex가 있으면 교체한다. */
    private String appendPageIndex(String feedUrl, int page) {
        String withoutExistingParam = feedUrl.replaceAll("([?&])pageIndex=\\d+&?", "$1")
                .replaceAll("[?&]$", "");
        String separator = withoutExistingParam.contains("?") ? "&" : "?";
        return withoutExistingParam + separator + "pageIndex=" + page;
    }

    private void sleepBriefly() {
        try {
            Thread.sleep(PAGE_REQUEST_DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private RawFeedItem toRawItem(SyndEntry entry) {
        String guid = StringUtils.hasText(entry.getUri()) ? entry.getUri() : entry.getLink();
        if (!StringUtils.hasText(guid)) {
            return null;
        }
        String title = entry.getTitle();
        if (!StringUtils.hasText(title)) {
            return null;
        }
        Instant publishedAt = toInstant(entry.getPublishedDate() != null ? entry.getPublishedDate() : entry.getUpdatedDate());
        return new RawFeedItem(guid, title.trim(), entry.getLink(), stripHtml(description(entry)), publishedAt);
    }

    private String description(SyndEntry entry) {
        SyndContent content = entry.getDescription();
        return content == null ? null : content.getValue();
    }

    private String stripHtml(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String plain = HTML_TAG.matcher(value).replaceAll(" ").replaceAll("&nbsp;", " ").trim();
        return plain.replaceAll("\\s+", " ");
    }

    private Instant toInstant(Date date) {
        return date == null ? null : date.toInstant();
    }

    /** RSS 항목 하나를 표준화한 형태. */
    public record RawFeedItem(String guid, String title, String link, String summary, Instant publishedAt) {
    }

    /** 피드 하나 조회 결과. 성공/실패 여부와 원인을 함께 들고 다녀 소스별 장애를 기록할 수 있게 한다. */
    public record FetchResult(boolean success, List<RawFeedItem> items, String errorMessage) {
        public static FetchResult success(List<RawFeedItem> items) {
            return new FetchResult(true, items, null);
        }

        public static FetchResult failure(String errorMessage) {
            return new FetchResult(false, List.of(), errorMessage);
        }
    }
}
