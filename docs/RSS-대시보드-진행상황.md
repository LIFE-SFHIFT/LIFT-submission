# 퇴직·이직 지원 정책 RSS 대시보드 — 진행상황

마지막 업데이트: 2026-07-09

> **브랜치:** `feat/rss` (2026-07-09 생성)  
> **저장소 점검 기준:** `main` (`b117a75`) 대비 기존 LIFT 코드 + `feat/rss` 브랜치 작업 전 상태

## 상태 요약

| 단계 | 우선순위 | 상태 | 저장소 점검 메모 |
|---|---|---|---|
| 1. DB 스키마 설계 | P1 | 진행중 | `gov24_benefit_cache` 테이블·JPA 엔티티 존재. RSS 대시보드용 **공통 정책/지원금 테이블**은 미설계 |
| 2. 공공데이터포털 API 연동 | P1 | 진행중 | Gov24 v3 설정(`application.properties`)·DB 캐시 조회(`Gov24PublicBenefitService`)만 구현. **실시간 수집/갱신 파이프라인 없음** |
| 3. 고용24 Open API 연동 | P1 | 미시작 | UI·문구·데모에 work24.go.kr 링크만 존재, API 클라이언트 없음 |
| 4. RSS 생성 엔드포인트 | P1 | 미시작 | `/feed.xml` 등 RSS 발행 엔드포인트 없음 |
| 5. 정책브리핑 RSS 파서 | P2 | 미시작 | Rome 등 RSS 파서·수집 코드 없음 |
| 6. 크롤러 - 중장년내일센터 | P2 | 미시작 | Playwright/Cheerio 크롤러 없음 |
| 7. 정규화 로직 + 중복 제거 | P2 | 진행중 | 리포트용 혜택 매칭·`external_id` 캐시는 있음. **피드 항목 정규화·중복 제거**는 미구현 |
| 8. 크롤러 - 50+포털/서울일자리포털/노사발전재단 | P3 | 미시작 | — |
| 9. 개인화 추천 로직 | P3 | 진행중 | 진단 기반 공공혜택 매칭·AI 재랭킹(`Gov24PublicBenefitService`) 존재. **RSS 피드용 연령/지역 필터 UI**는 없음 |
| 10. 프론트엔드 UI | P3 | 진행중 | 리포트 상세의 공공혜택 카드 UI만 존재. **피드 리스트·필터·상세 모달** 없음 |
| 11. 스케줄러 자동화 | P4 | 미시작 | `@Scheduled`·수집 배치 없음 |

(상태 표기: 미시작 / 진행중 / 완료 / 보류)

## 현재 저장소에서 확인된 관련 구현

| 영역 | 경로·근거 | RSS 대시보드와의 관계 |
|---|---|---|
| 혜택 DB 캐시 | `gov24_benefit_cache`, `Gov24BenefitCache.java`, `data.sql` | P1 DB의 **부분 선행물** (정부24 혜택 전용) |
| 공공데이터 조회 | `Gov24PublicBenefitService.java`, `Gov24PublicServiceProperties.java` | 런타임은 DB 읽기만, API 직접 호출·수집 없음 |
| 개인화 매칭 | `Gov24PublicBenefitService`, `PublicBenefitRecommendationService` | 리포트 맥락 추천. 피드 대시보드와 별개 |
| 프론트 혜택 UI | `frontend/src/app/report/[id]/page.tsx` | 대시보드 피드 UI 아님 |
| HTTP 클라이언트 | `RestClientConfig.java` | OAuth·Toss·OpenAI용. Gov24/고용24 수집 미연결 |

**미커밋·삭제된 작업:** 이전 `feat/rss-benefit-feed-sync` 브랜치에서 RSS 수집 프로토타입을 작업했으나 커밋 없이 삭제됨. **현재 `main`/`feat/rss`에는 반영되지 않음.**

## 데이터 소스

### API 기반
- [~] 공공데이터포털 (data.go.kr) — Gov24 혜택 캐시·설정만 존재. 워크넷 채용·국민취업지원 **데이터셋 직접 연동 없음**. 인증키 발급 필요
- [ ] 고용24 Open API (work24.go.kr) — 채용/직업/정부일자리정보. XML→JSON 변환 필요
- [ ] 정책브리핑 RSS (korea.kr/etc/rss.do) — 정책뉴스, 채용정보 섹션

### 크롤링 기반
- [ ] 중장년내일센터 (elifeplan.or.kr)
- [ ] 서울시 50플러스포털 (50plus.or.kr)
- [ ] 서울일자리포털 (job.seoul.go.kr)
- [ ] 노사발전재단 중장년일자리희망센터 (nosa.or.kr)

## 우선순위 (P1 → P4)

**P1 — 핵심 파이프라인**
1. DB 스키마 설계 (공통 정책/지원금 테이블)
2. 공공데이터포털 API 연동
3. 고용24 Open API 연동
4. 자체 RSS 2.0 엔드포인트 (`/feed.xml`)

**P2 — 소스 확장 + 데이터 정제**
5. 정책브리핑 RSS 파서
6. 크롤러 샘플 1개 (중장년내일센터)
7. 정규화 로직 + 중복 제거

**P3 — 개인화 및 UI**
8. 나머지 크롤러 3종
9. 개인화 추천 로직 (연령/지역/카테고리 필터링, 스코어링)
10. 프론트엔드 UI (피드 리스트, 필터, 상세 모달)

**P4 — 자동화**
11. 스케줄러로 주기 수집 자동화 (1일 1회)

## 다음 액션

- [x] 작업 브랜치 `feat/rss` 생성
- [x] 진행상황 문서 작성 및 저장소 점검 반영
- [ ] P1 항목(1~4) MVP 코드 생성 시작
- [ ] 공공데이터포털 / 고용24 API 키 발급 신청
- [ ] DB 선택 확정 (SQLite MVP → PostgreSQL 전환 여부)
- [ ] 기술 스택을 LIFT 저장소(Spring Boot + Next.js)에 맞게 조정할지 결정

## 기술 스택

**계획 초안**

Backend: Node.js (TypeScript) + Express/Fastify · Crawling: Playwright/Cheerio · DB: PostgreSQL + Prisma (MVP: SQLite) · Scheduler: node-cron · RSS: `feed` 패키지 · Frontend: Next.js + Tailwind CSS · 배포: Vercel(프론트) + Railway/Render(백엔드)

**현재 LIFT 저장소 (실제)**

Backend: Java 21 + Spring Boot 4 · DB: H2(로컬) / PostgreSQL(운영) + JPA · Frontend: Next.js · 배포: Netlify(프론트) + Render(백엔드) — `render.yaml`, `netlify.toml` 참고

> RSS 대시보드를 LIFT 모노레포에 통합할 경우, Node 스택 대신 **Spring `@Scheduled` + Rome(RSS)** 또는 별도 수집 서비스 분리 여부를 먼저 정하는 것이 좋습니다.
