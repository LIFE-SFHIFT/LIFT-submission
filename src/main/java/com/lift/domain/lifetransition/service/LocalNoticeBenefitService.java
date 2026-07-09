package com.lift.domain.lifetransition.service;

import com.lift.domain.lifetransition.dto.response.PublicBenefitResDTO;
import com.lift.domain.lifetransition.enumtype.PublicBenefitFitLevel;
import com.lift.domain.lifetransition.enumtype.PublicBenefitPriorityGroup;
import com.lift.domain.lifetransition.enumtype.PublicBenefitSourceType;
import com.lift.domain.lifetransition.model.LifeAssessment;
import com.lift.domain.lifetransition.model.LifeReport;
import com.lift.domain.localnotice.model.LocalNoticeItem;
import com.lift.domain.localnotice.model.LocalNoticeSource;
import com.lift.domain.localnotice.repository.LocalNoticeItemRepository;
import com.lift.domain.localnotice.repository.LocalNoticeSourceRepository;
import com.lift.domain.localnotice.service.LocalNoticeProperties;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 지자체 RSS로 수집해 AI가 확정한 지역 공고({@code local_notice_item})를 정부24 혜택과 함께 리포트에
 * 노출한다.
 *
 * <p>지금은 파일럿 수집 범위가 서울특별시 일부 자치구뿐이므로, 사용자 거주지가 정확히
 * "서울특별시"인 경우에만 조회한다. 서울 외 지역은 이 서비스가 항상 빈 리스트를 돌려주므로
 * 기존({@link Gov24PublicBenefitService} 단독) 동작과 동일하게 유지된다.
 *
 * <p>{@link Gov24PublicBenefitService}와 달리 나이·소득 같은 구조화 자격 기준 추출이 없어
 * "확정 매칭" 판정을 할 수 없다 — AI가 확인한 건 "실제 지원사업/장려금이다"라는 사실뿐,
 * "이 사용자에게 맞는지"는 아니다. 그래서 항상 {@code fitLevel=NEEDS_CHECK}로 반환해
 * 사용자가 직접 대상 여부를 확인하도록 안내한다.
 */
@Service
@RequiredArgsConstructor
public class LocalNoticeBenefitService {

    private static final String SEOUL_SIDO = "서울특별시";

    private final LocalNoticeItemRepository localNoticeItemRepository;
    private final LocalNoticeSourceRepository localNoticeSourceRepository;
    private final LocalNoticeProperties properties;

    public List<PublicBenefitResDTO> findBenefits(LifeReport report) {
        if (!properties.isRecommendationEnabled()) {
            return List.of();
        }

        LifeAssessment assessment = report.getAssessment();
        String sido = assessment.getRegionSido();
        String sigungu = assessment.getRegionSigungu();
        if (!SEOUL_SIDO.equals(sido) || !StringUtils.hasText(sigungu)) {
            return List.of();
        }

        List<LocalNoticeItem> items = localNoticeItemRepository
                .findByAiVerdictTrueAndRegionSidoAndRegionSigunguOrderByPublishedAtDesc(sido, sigungu)
                .stream()
                .limit(Math.max(1, properties.getRecommendationMaxResults()))
                .toList();
        if (items.isEmpty()) {
            return List.of();
        }

        Map<Long, String> orgNamesBySourceId = localNoticeSourceRepository
                .findAllById(items.stream().map(LocalNoticeItem::getSourceId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(LocalNoticeSource::getId, LocalNoticeSource::getOrgName));

        return items.stream()
                .map(item -> toDto(item, orgNamesBySourceId.get(item.getSourceId())))
                .toList();
    }

    private PublicBenefitResDTO toDto(LocalNoticeItem item, String orgName) {
        String provider = StringUtils.hasText(orgName) ? orgName : item.getRegionSigungu();
        String supportContent = StringUtils.hasText(item.getAiSupportContentSummary())
                ? item.getAiSupportContentSummary()
                : item.getSummary();

        return new PublicBenefitResDTO(
                item.getTitle(),
                supportContent,
                provider,
                item.getAiCategory(),
                item.getLink(),
                "local-notice-" + item.getId(),
                item.getMatchedKeyword(),
                item.getAiReason(),
                provider + " 공고 · " + item.getRegionSigungu(),
                PublicBenefitSourceType.LOCAL_NOTICE,
                PublicBenefitFitLevel.NEEDS_CHECK,
                PublicBenefitPriorityGroup.LOCAL,
                item.getAiTargetGroupSummary(),
                null,
                item.getAiSupportContentSummary(),
                null,
                null,
                null,
                List.of(),
                List.of(),
                null,
                50
        );
    }
}
