# [PLAN-676] 면접 채점의 응답 모델 기록과 채점 지표 수집

> 이슈: #676
> 브랜치: feat/676-grading-model-metrics

## 목표
면접 채점은 게이트웨이 뒤에서 codex-lb, Gemini 무료, Groq 무료가 섞여 응답하지만, 어느 모델이 채점했는지는 로그에만 남고 처리 비율, 실패 원인, 대기 시간을 볼 지표가 없다.
문항 피드백에 채점한 응답 모델명을 저장하고, 판정 호출과 세션 채점 시간을 Micrometer 지표로 내보내 무료 한도로 버티는 정도와 모델별 점수 차이(P12)를 운영 데이터로 판단할 수 있게 한다. 무료 우선 채점 개선 계획(노션 9-12절)의 0단계다.

## 배경 확인 (코드)
- `InterviewGradingClient.logRespondedModel`이 `ChatResponse.getMetadata().getModel()`을 요청 별칭(`OpenAiChatProperties.getOptions().getModel()`)과 비교해 로그만 남긴다. 값은 반환되지 않아 Facade까지 오지 않는다
- LiteLLM은 1순위가 답하면 요청 별칭(`interview-grading`)을, fallback이 답하면 실제 모델명(`gemini-3.5-flash-lite` 등)을 `model`로 돌려준다(9-9절 확인). Spring AI `ChatResponse`에는 응답 헤더(`x-litellm-model-group`)가 없다
- `InterviewGradingJudgmentDto`는 `BeanOutputConverter`가 JSON 스키마를 만들어 프롬프트에 붙이는 출력 계약이라 모델명 필드를 넣으면 프롬프트가 바뀐다. 모델명은 별도 DTO로 감싸 전달한다
- 판정 결과는 `InterviewGradingService.judge`/`judgeAsync` → Facade `scoreAnswer` → `InterviewGradedAnswerDto` → `InterviewFeedbackCommandService.saveAll` → `InterviewFeedback.create` 순으로 흐른다
- 제출 시각은 `InterviewSession.endedAt`(`startGrading(LocalDateTime.now(clock))`)이다. 채점 중 취소되면 취소 시각으로 바뀐다
- 지표는 `/actuator/prometheus`(관리 포트 8081)로 노출 중이고, dev, prod yml은 `http.server.requests`에만 percentiles histogram, SLO를 건다. 앱 코드의 Micrometer 사용 예는 `QueryMetricsListener`(`meterRegistry.timer(...)`)뿐이다
- `InterviewGradingClient` 생성자를 쓰는 곳: `StubInterviewGradingClient`(`super(null, null, null)`), `InterviewGradingClientTest.클라이언트(...)`
- `judge` 반환값을 쓰는 곳: `InterviewGradingFacade`, `TestInterviewGradingController`(QA 수동 채점), `StubInterviewGradingClient`, `InterviewGradingClientTest`

## 영향 범위
### 신규 파일
- `src/main/resources/db/migration/V55__add_grading_model_to_interview_feedback.sql` - `interview_feedback.grading_model` 컬럼 추가
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewGradingResultDto.java` - 판정 결과와 응답 모델명 묶음
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingMetrics.java` - 판정 호출, 세션 채점 시간 지표 기록(Micrometer)

### 수정 파일
- `src/main/java/gravit/code/interviewFeedback/domain/InterviewFeedback.java` - `gradingModel` 필드, `create` 파라미터 추가
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewGradedAnswerDto.java` - `gradingModel` 필드 추가, `noResponse(answerId)` 팩토리
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClient.java` - `judge`가 `InterviewGradingResultDto` 반환, 호출마다 지표 기록
- `src/main/java/gravit/code/interviewFeedback/service/InterviewGradingService.java` - `judge`, `judgeAsync` 반환 타입 변경
- `src/main/java/gravit/code/interviewFeedback/service/InterviewFeedbackCommandService.java` - 모델명 저장
- `src/main/java/gravit/code/interviewFeedback/facade/InterviewGradingFacade.java` - 응답 모델명 전달, 세션 채점 시간 기록
- `src/main/java/gravit/code/test/interview/TestInterviewGradingController.java` - 반환 타입 변경 반영(`result.judgment()`)
- `src/test/java/gravit/code/support/StubInterviewGradingClient.java` - 부모 생성자, 반환 타입 변경 반영
- `src/test/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClientTest.java` - 생성자, 반환 타입 변경 반영, 지표 검증 추가
- `src/test/java/gravit/code/interviewFeedback/facade/InterviewGradingFacadeIntegrationTest.java` - 모델명 저장, 세션 지표 검증 추가, `InterviewGradedAnswerDto.of` 호출부 변경
- `src/test/java/gravit/code/interviewFeedback/fixture/InterviewFeedbackFixture.java` - `InterviewFeedback.create` 파라미터 변경 반영
- `.claude/spec/service-policy/interview.md` - 저장 항목에 채점 모델명 추가, 채점 지표 문장 추가, P12 갱신 (정책 변경)

## 구현 계획
1. **Entity / Flyway**
   - `V55__add_grading_model_to_interview_feedback.sql`
     ```sql
     -- V55__add_grading_model_to_interview_feedback.sql
     -- 문항을 채점한 응답 모델명. 1순위가 답하면 요청 별칭, fallback이면 실제 모델명. 무응답 문항과 기존 행은 NULL
     ALTER TABLE interview_feedback ADD COLUMN grading_model VARCHAR(100);
     ```
   - `InterviewFeedback`
     - 필드 `@Column(name = "grading_model", length = 100) private String gradingModel;` (`improvementSuggestion` 아래)
     - private 생성자와 `create(long answerId, int accuracyScore, int structureScore, int clarityScore, BigDecimal accuracyBaseRatio, BigDecimal accuracyMultiplier, Integer irrelevantStatementCount, String improvementSuggestion, String gradingModel)`에 마지막 파라미터로 추가
2. **Repository**: 변경 없음
3. **DTO**
   - `InterviewGradingResultDto` (record, private `@Builder`)
     - 필드: `InterviewGradingJudgmentDto judgment`, `String respondedModel`
     - `static InterviewGradingResultDto of(InterviewGradingJudgmentDto judgment, String respondedModel)`
   - `InterviewGradedAnswerDto`
     - 필드 추가: `String gradingModel`
     - `of(long answerId, InterviewScoreDto score, String gradingModel)`로 변경
     - `static InterviewGradedAnswerDto noResponse(long answerId)` 추가 - `InterviewScoreDto.noResponse()`, `gradingModel` null
4. **Infrastructure**
   - `InterviewGradingMetrics` (`@Component`, `@RequiredArgsConstructor`, 필드 `MeterRegistry meterRegistry`)
     - 상수
       - `JUDGMENT_METRIC = "interview.grading.judgment"`, `SESSION_METRIC = "interview.grading.session"`
       - 태그 키 `TAG_MODEL = "model"`, `TAG_OUTCOME = "outcome"`, `TAG_RESULT = "result"`
       - 태그 값 `NO_MODEL = "none"`, `SUCCESS = "SUCCESS"`, `COMPLETED = "COMPLETED"`, `FAILED = "FAILED"`, `ABANDONED = "ABANDONED"`
       - `JUDGMENT_MAX_EXPECTED = Duration.ofMinutes(3)` (읽기 타임아웃 150초를 덮음), `SESSION_MAX_EXPECTED = Duration.ofMinutes(10)`, `SESSION_SLO = Duration.ofMinutes(2)` (유료 검토 기준 "제출부터 완료까지 p95 2분")
     - `Timer.Sample startJudgment()` - `Timer.start(meterRegistry)`
     - `void recordJudgmentSuccess(Timer.Sample sample, String respondedModel)` - outcome `SUCCESS`, model 응답 모델명
     - `void recordJudgmentFormatError(Timer.Sample sample, String respondedModel)` - outcome `FORMAT`, model 응답 모델명. 응답은 왔으므로 어느 모델이 형식을 틀렸는지 남긴다
     - `void recordJudgmentFailure(Timer.Sample sample, InterviewGradingFailureType failureType)` - outcome `failureType.name()`, model `none`
     - 위 세 메서드는 `judgmentTimer(String model, String outcome)`로 `Timer.builder(JUDGMENT_METRIC).tags(...).publishPercentileHistogram().maximumExpectedValue(JUDGMENT_MAX_EXPECTED).register(meterRegistry)`를 얻어 `sample.stop(timer)`
     - `void recordSessionCompleted(Duration elapsed)`, `void recordSessionFailed(Duration elapsed)`, `void recordSessionAbandoned(Duration elapsed)` - `sessionTimer(String result)`(`publishPercentileHistogram`, `serviceLevelObjectives(SESSION_SLO)`, `maximumExpectedValue(SESSION_MAX_EXPECTED)`)에 `record(elapsed)`
     - 응답 모델명은 null이면 `none`으로 바꿔 태그에 넣는다. 값의 종류는 게이트웨이 설정의 모델 수로 묶여 태그 카디널리티 문제는 없다
   - `InterviewGradingClient`
     - 필드 추가: `InterviewGradingMetrics interviewGradingMetrics` (프로젝트 컴포넌트 묶음, `InterviewGradingJudgmentParser` 옆)
     - `public InterviewGradingResultDto judge(InterviewGradingInputDto input)`
       - 시도마다 `Timer.Sample sample = interviewGradingMetrics.startJudgment()` 후 `requestJudgment`
       - 호출 실패(`catch RuntimeException`): 분류 직후 `recordJudgmentFailure(sample, failureType)`. 나머지 흐름(로그, 재시도 판단, 2초 대기)은 그대로
       - 응답 수신: `String respondedModel = extractModel(response)`
         - 파싱 성공: `recordJudgmentSuccess(sample, respondedModel)`, `logRespondedModel(input, attempt, respondedModel)`, `return InterviewGradingResultDto.of(judgment.get(), respondedModel)`
         - 파싱 실패: `recordJudgmentFormatError(sample, respondedModel)`, 기존 형식 오류 로그
       - 최종 실패 로그와 예외는 그대로
     - `private String extractModel(ChatResponse response)` - `response == null || response.getMetadata() == null`이면 null, 아니면 `getMetadata().getModel()`
     - `logRespondedModel(InterviewGradingInputDto input, int attempt, String respondedModel)`로 시그니처 변경. 비교 로직과 로그 문구는 그대로
5. **Service**
   - `InterviewGradingService.judge(InterviewGradingInputDto input)` → `InterviewGradingResultDto` 반환
   - `InterviewGradingService.judgeAsync(InterviewGradingInputDto input)` → `CompletableFuture<InterviewGradingResultDto>` 반환
   - `InterviewFeedbackCommandService.toFeedback` - `InterviewFeedback.create(..., score.improvementSuggestion(), gradedAnswer.gradingModel())`
6. **Facade**: `InterviewGradingFacade` (기존 Facade, 여러 도메인 Service 조합)
   - 주입 추가: `InterviewGradingMetrics interviewGradingMetrics`(프로젝트 컴포넌트, `InterviewScoringPolicy` 옆), `Clock clock`(프레임워크, `TransactionTemplate` 옆)
   - `grade(long sessionId)`
     - `try` 앞에 `LocalDateTime submittedAt = null;` 을 두고, `getGradingSession` 직후 `submittedAt = session.getEndedAt();`
     - `save(...)` 다음 줄에서 `interviewGradingMetrics.recordSessionCompleted(elapsedSince(submittedAt))`
     - `catch`에서 `handleGradingFailure(sessionId, submittedAt, e)`로 넘긴다
   - `requestJudgments` 반환 타입 `Map<Long, CompletableFuture<InterviewGradingResultDto>>`
   - `scoreAnswer(...)`
     - 무응답: `InterviewGradedAnswerDto.noResponse(answer.getId())`
     - 답변: `InterviewGradingResultDto result = awaitJudgment(judgment);` → `InterviewGradedAnswerDto.of(answer.getId(), interviewScoringPolicy.score(result.judgment(), concepts), result.respondedModel())`
   - `awaitJudgment(CompletableFuture<InterviewGradingResultDto> judgment)`로 타입만 변경
   - `handleGradingFailure(long sessionId, LocalDateTime submittedAt, RuntimeException cause)`
     - 실패 전이 성공(`failGradingUnlessAbandoned` true): 기존 로그 뒤 `recordSessionFailed`
     - 취소로 끝남(false): 기존 로그 뒤 `recordSessionAbandoned`
     - `submittedAt`이 null(세션 조회 전 실패)이거나 상태 전이 자체가 실패한 경우는 기록하지 않는다
   - `private Duration elapsedSince(LocalDateTime submittedAt)` - `Duration.between(submittedAt, LocalDateTime.now(clock))`
   - 지표 기록 실패가 채점 결과를 바꾸지 않도록, 완료 기록은 `save` 트랜잭션 밖(커밋 뒤)에서 한다
7. **Controller**: 변경 없음 (QA `TestInterviewGradingController.gradeAnswer`만 `interviewGradingService.judge(request.toInput()).judgment()`로 바꾼다)
8. **정책 문서** `interview.md`
   - 채점 결과 저장 문장에 "채점한 응답 모델명(1순위가 답하면 요청 별칭, fallback이면 실제 모델명, 무응답 문항은 없음)" 추가. 외부 응답에는 노출하지 않는다
   - 채점 절 로그 문장 뒤에 "판정 호출마다 응답 모델과 결과(성공, 형식 오류, 한도, 서버 오류, 타임아웃, 연결 실패, 그 밖의 4xx, 미분류)별 호출 수와 지연을, 세션마다 제출부터 완료, 실패, 취소까지 걸린 시간을 지표로 남긴다" 추가
   - P12 현재 상태에 "문항별 채점 모델을 저장해 모델별 점수를 운영 데이터로 비교한다(#676)" 추가

## Grafana 패널 구성 안 (대시보드는 앱센터 중앙 모니터링 레포, 이 PR 범위 밖)
| 패널 | PromQL 요지 |
| --- | --- |
| 모델별 처리 비율 | `sum by (model) (rate(interview_grading_judgment_seconds_count{outcome="SUCCESS"}[1h]))` |
| 실패 원인 | `sum by (outcome) (rate(interview_grading_judgment_seconds_count{outcome!="SUCCESS"}[1h]))` |
| 모델별 형식 오류율 | `FORMAT` 수 / 응답 수(`SUCCESS` + `FORMAT`), model별 |
| 판정 호출 p95 | `histogram_quantile(0.95, sum by (le, model) (rate(interview_grading_judgment_seconds_bucket[1h])))` |
| 세션 채점 p95 | `histogram_quantile(0.95, sum by (le) (rate(interview_grading_session_seconds_bucket{result="COMPLETED"}[1d])))` |
| 2분 안 완료 비율 | `interview_grading_session_seconds_bucket{result="COMPLETED", le="120.0"}` / `_count` |
| 세션 실패율 | `FAILED` 수 / (`COMPLETED` + `FAILED`) |
| 모델별 토큰 사용량 | `sum by (gen_ai_response_model, gen_ai_token_type) (rate(gen_ai_client_token_usage_total{gen_ai_request_model="interview-grading"}[1h]))` (Spring AI 자동 지표) |

- Spring AI가 `gen_ai_client_operation_seconds`(요청, 응답 모델별 호출 수, 지연)와 `gen_ai_client_token_usage_total`(입력, 출력, 전체 토큰)을 자동으로 남긴다(12/23 로컬 실측). 호출 수와 지연은 `interview.grading.judgment`와 겹치지만, 형식 오류와 실패 원인 분류, 지연 히스토그램이 없어 판정 지표는 유지한다. 토큰 사용량은 자동 지표로만 본다. 지표 리포트 요약 호출도 같은 지표에 쌓이므로 `gen_ai_request_model`로 거른다

## 결정 필요 (Decisions needed)
- [x] 저장하는 모델명 값 - **옵션 A 확정(12/19)**: 응답 `model` 원문 그대로 저장(1순위가 답하면 별칭 `interview-grading`. 추가 구현 없음, 1순위 모델을 바꾸면 그 시점 이후 별칭의 의미가 바뀌므로 바꾼 날짜로 구분) / 옵션 B: 실제 모델을 알아내 저장(LiteLLM 응답 헤더를 읽으려면 채점 `OpenAiApi`에 응답 가로채기 구현 필요, 범위가 커짐)

## 검증
- `InterviewGradingClientTest` (가짜 ChatModel, `SimpleMeterRegistry`)
  - 성공 시 결과에 응답 모델명이 담기고 `interview.grading.judgment{model=응답모델, outcome=SUCCESS}` 1건
  - 형식 오류 후 성공: `outcome=FORMAT` 1건 + `SUCCESS` 1건
  - 429 두 번: `outcome=RATE_LIMIT`, `model=none` 2건
  - 기존 재시도, 분류, 로그 테스트는 반환 타입만 맞춰 유지
- `InterviewGradingFacadeIntegrationTest`
  - 답변 문항 피드백에 스텁 응답 모델명이 저장되고 무응답 문항은 null
  - 채점 완료 시 `interview.grading.session{result=COMPLETED}` 1건, 실패 시 `FAILED` 1건, 채점 중 취소 시 `ABANDONED` 1건
- 전체 테스트(`./gradlew test`)와 `flywayValidate` 통과

## Deviation Log
> implement 스킬이 구현 중 계획을 벗어난 지점을 여기에 기록한다. (작성 시점엔 비워둔다)
- `InterviewGradingMetrics`: 지표 이름, 태그 키와 값 상수를 `private`이 아니라 `public static final`로 둠 — 이유: 클라이언트, Facade 테스트가 같은 상수로 지표를 조회해 이름이 어긋나는 회귀를 막기 위해
- `InterviewGradingFacade`: 완료 경로도 `recordSessionEnd(submittedAt, recorder)`(제출 시각 null이면 기록 생략)를 거치게 함. 계획은 실패, 취소 경로에만 null 생략을 두었음 — 이유: 제출 시각이 없는 세션에서 저장 성공 뒤 `Duration.between`이 NPE를 내면 catch로 넘어가 완료된 세션에 채점 실패 전이를 시도하고 오류 로그를 남긴다. 지표 기록이 채점 결과 처리에 끼어들지 않게 세 경로를 같은 방식으로 맞춤
- `InterviewSubmittedEvent`, `InterviewGradingFacade.grade(sessionId, submittedAt)`: 제출 시각을 세션 `endedAt`이 아니라 제출 이벤트에 실어 넘기고, 취소 지표는 세션에 저장된 실제 취소 시각(`InterviewSessionQueryService.getEndedAt`)까지 잼. 위 `recordSessionEnd` null 가드는 제거 — 이유: PR #677 리뷰. 취소가 `endedAt`을 덮어써 채점 시작 전 취소가 지표에서 빠지고, 판정 중 취소는 작업이 취소를 알아챈 시각까지 재던 문제
