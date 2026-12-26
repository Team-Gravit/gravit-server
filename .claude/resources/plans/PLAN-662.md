# [PLAN-662] 면접 채점 대기 시간 단축과 장애 시 장시간 대기 방지

> 이슈: #662
> 브랜치: feat/662-parallel-interview-grading

## 목표
면접 채점은 5문항을 순서대로 판정해 세션 하나에 약 1분이 걸린다(12/16 측정, 문항당 p50 약 10초). 답변한 문항 판정을 동시에 요청해 대기 시간을 줄인다.
게이트웨이 fallback 체인이 모두 막혀 5xx가 오면 Spring AI 기본 재시도(최대 10회, 대기 최대 3분)로 채점이 수십 분 붙잡힌다. 채점 호출은 Spring AI 재시도를 끄고 앱에서 문항당 한 번만 짧게 다시 시도한다. 실패 원인과 fallback 발생은 응답 본문 없이 로그로 남긴다.

## 배경 확인 (코드와 실측)
- `SpringAiRetryAutoConfiguration`(1.1.8): `TransientAiException`(5xx, 4xx 중 설정 코드)과 `ResourceAccessException`(타임아웃, 연결 실패)을 `max-attempts` 10, 대기 2초 x5배, 최대 3분으로 재시도한다. 4xx(429 포함)는 `NonTransientAiException`이라 재시도하지 않는다. 앱은 `spring.ai.retry`를 설정하지 않아 기본값 그대로다
- 같은 자동 설정의 `ResponseErrorHandler`는 예외 메시지를 `HTTP {코드} - {응답 본문}`으로 만든다. 지금 `InterviewGradingClient`는 이 예외를 스택과 함께 `log.error`로 남겨 응답 본문이 로그에 들어간다
- `MetricSummaryClient`가 이미 같은 문제를 전용 `OpenAiChatModel`(읽기 타임아웃, `RetryTemplate` 1회)로 풀었다. 채점도 이 패턴을 따른다
- LiteLLM 응답의 `model`: 1순위 `codex-terra`가 답하면 `codex-terra`, fallback이 답하면 실제 모델명(`gemini-3.5-flash-lite`, `x-litellm-attempted-fallbacks: 1`)이었다(로컬 운영 이미지, codex-lb 끊김 구성에서 확인). 응답 모델명이 요청 별칭과 다르면 fallback으로 본다
- 게이트웨이 per-model 타임아웃은 codex-terra 60초, gemini 30초, groq 30초라 체인 전체 최악이 약 120초다. LiteLLM `request_timeout`은 600초다

## 영향 범위
### 신규 파일
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingFailureType.java` - 판정 호출 실패 원인 분류(enum)와 재시도 여부

### 수정 파일
- `src/main/java/gravit/code/global/config/AiConfig.java` - 채점용 `ChatClient`를 전용 `OpenAiChatModel`(연결 3초, 읽기 150초, 재시도 1회)로 생성
- `src/main/java/gravit/code/global/config/AsyncConfig.java` - 문항 판정 전용 실행기 `interviewJudgeAsync` 추가(서버 전체 동시 판정 상한)
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClient.java` - 호출 실패 분류와 문항 단위 재시도, 판정 대상 식별자와 원인을 담은 로그, 응답 모델명으로 fallback 기록
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingJudgmentParser.java` - 형식 오류 로그에서 Jackson 원문 메시지(응답 조각 포함 가능)를 빼고 예외 종류만 남김
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewGradingInputDto.java` - 로그용 판정 대상 식별자(`sessionId`, `answerId`, `displayOrder`) 추가
- `src/main/java/gravit/code/interviewFeedback/service/InterviewGradingService.java` - `@Async("interviewJudgeAsync")` `judgeAsync` 추가
- `src/main/java/gravit/code/interviewFeedback/facade/InterviewGradingFacade.java` - 답변한 문항 판정을 동시에 요청하고 모두 기다린 뒤 점수 계산, 저장
- `src/main/java/gravit/code/test/interview/dto/request/TestInterviewGradingRequest.java` - 입력 DTO 생성자 변경 반영(식별자 0)
- `src/test/java/gravit/code/support/StubInterviewGradingClient.java` - 부모 생성자 변경 반영
- `src/test/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClientTest.java` - 재시도, 원인 분류, fallback 로그 테스트 추가, 생성자 변경 반영
- `src/test/java/gravit/code/interviewFeedback/facade/InterviewGradingFacadeIntegrationTest.java` - 동시 요청 검증 추가, 순차 전제였던 호출 횟수 검증 수정
- `.claude/spec/service-policy/interview.md` - 판정 호출 방식, 호출 실패 재시도, 채점 중 취소 문구, P12 갱신 (정책 변경)

## 구현 계획
1. **Entity / Flyway**: 변경 없음
2. **Repository**: 변경 없음
3. **설정**
   - `AiConfig.chatClient(OpenAiConnectionProperties connectionProperties, OpenAiChatProperties chatProperties, ResponseErrorHandler responseErrorHandler, ObservationRegistry observationRegistry)`
     - `MetricSummaryClient.createChatModel`과 같은 방식으로 `JdkClientHttpRequestFactory`(연결 `GRADING_CONNECT_TIMEOUT` 3초, 읽기 `GRADING_READ_TIMEOUT` 150초)를 쓰는 `OpenAiApi`를 만든다
     - `OpenAiChatModel.builder().defaultOptions(chatProperties.getOptions()).retryTemplate(RetryTemplate.builder().maxAttempts(GRADING_SINGLE_ATTEMPT).build()).observationRegistry(observationRegistry)`로 만들고 `ChatClient.create(...)`로 감싼다
     - 읽기 150초는 게이트웨이 체인 최악(약 120초)보다 길게 잡아, 게이트웨이가 fallback을 끝까지 돌 시간을 주되 게이트웨이 자체가 멈추면 600초까지 기다리지 않게 한다
     - 자동 설정된 `OpenAiChatModel` 빈과 `spring.ai.retry` 기본값은 그대로 둔다. 채점 `ChatClient`만 바뀌고 음성 변환(전용 `RetryTemplate`)과 지표 요약(전용 모델)은 영향이 없다
   - `AsyncConfig.interviewJudgeAsyncExecutor()` - `@Bean(name = "interviewJudgeAsync")`, core = max = 5(`결정 1`), 대기열 50, 스레드 이름 `InterviewJudgeAsync - `. core와 max를 같게 둬서 상한을 넘는 판정은 대기열에서 기다린다. 대기열 50은 채점 실행기 최대 4세션 x 5문항 = 20건을 넉넉히 덮는다
4. **Infrastructure**
   - `InterviewGradingFailureType` (enum, 필드 `boolean retryable`)
     - `FORMAT(true)`, `RATE_LIMIT(true)`(429), `SERVER_ERROR(true)`(5xx), `TIMEOUT(true)`, `CONNECTION(true)`, `CLIENT_ERROR(false)`(429 외 4xx: 키, 요청 형식 문제라 다시 보내도 같다), `UNKNOWN(false)`
     - `static InterviewGradingFailureType from(RuntimeException e)`
       - `TransientAiException`, `NonTransientAiException`: 메시지 머리 `^HTTP (\d{3})`에서 상태 코드만 읽는다. 429 → `RATE_LIMIT`, 5xx → `SERVER_ERROR`, 그 밖의 4xx → `CLIENT_ERROR`, 코드 없음 → `UNKNOWN`
       - `ResourceAccessException`: 원인 사슬에 `HttpTimeoutException` 또는 `SocketTimeoutException`이 있으면 `TIMEOUT`, 아니면 `CONNECTION`
       - 그 밖 → `UNKNOWN`
     - `static Optional<Integer> statusCode(RuntimeException e)` - 로그용 상태 코드(위 정규식). 메시지의 나머지(응답 본문)는 어디에도 쓰지 않는다
   - `InterviewGradingClient`
     - 필드 추가: `OpenAiChatProperties openAiChatProperties` (요청 별칭 `getOptions().getModel()`을 fallback 판정 기준으로 쓴다)
     - `MAX_FORMAT_ATTEMPTS`를 `MAX_ATTEMPTS` = 2(`결정 2`)로 바꾼다. 형식 오류와 재시도 가능한 호출 실패가 같은 횟수를 나눠 쓴다
     - `judge(InterviewGradingInputDto input)`
       - `attempt` 1..MAX_ATTEMPTS 반복
       - `requestJudgment`가 `RuntimeException`을 던지면 `InterviewGradingFailureType.from(e)`로 분류하고 `log.warn("면접 채점 판정 호출 실패 - sessionId: {}, answerId: {}, order: {}, attempt: {}, failureType: {}, status: {}", ...)`. 재시도 불가이거나 마지막 시도면 종료, 아니면 `RETRY_BACKOFF` 2초(`결정 2`) 대기 후 다음 시도
       - 응답이 오면 파서로 변환. 비면 `log.warn("면접 채점 응답 형식 오류 - sessionId, answerId, order, attempt")` 후 다음 시도(대기 없음)
       - 성공하면 응답 모델명 기록(아래) 후 반환
       - 모든 시도가 실패하면 `log.error("면접 채점 판정 실패 - sessionId: {}, answerId: {}, order: {}, attempts: {}, failureType: {}", ...)` 후 `RestApiException(INTERVIEW_GRADING_FAILED)`. 예외 객체는 로그에 넘기지 않는다(메시지에 응답 본문이 있다)
       - 대기 중 `InterruptedException`이면 인터럽트 플래그를 되살리고 `RestApiException(INTERVIEW_GRADING_FAILED)`
     - `requestJudgment(InterviewGradingInputDto input)` → `ChatResponse`를 돌려준다(`.call().chatResponse()`). 지금의 `catch`, `log.error(.., e)`는 지우고 예외를 그대로 올린다. 본문은 `chatResponse.getResult().getOutput().getText()`
     - `logRespondedModel(InterviewGradingInputDto input, int attempt, String respondedModel)` - 응답 모델이 요청 별칭과 같으면 `log.info("면접 채점 판정 완료 - sessionId, answerId, order, attempts, model")`, 다르면 `log.warn("면접 채점 fallback 모델 응답 - sessionId, answerId, order, requestedModel, respondedModel")`
   - `InterviewGradingJudgmentParser.parse` - `log.warn("면접 채점 응답 형식 오류 - {}", e.getOriginalMessage())`를 `e.getClass().getSimpleName()`으로 바꾼다. Jackson 원문 메시지에는 응답 조각(토큰)이 들어갈 수 있다
5. **Service**: `InterviewGradingService`
   - `@Async("interviewJudgeAsync") public CompletableFuture<InterviewGradingJudgmentDto> judgeAsync(InterviewGradingInputDto input)` → `CompletableFuture.completedFuture(interviewGradingClient.judge(input))`
   - 판정 예외는 Spring이 future를 예외 완료로 바꾼다. 실행기 대기열이 차서 거부되면 `TaskRejectedException`이 호출 시점에 바로 던져진다(세션 채점 실패로 이어짐)
   - 동기 `judge`는 테스트 엔드포인트(`TestInterviewGradingController`)용으로 남긴다
6. **Facade**: `InterviewGradingFacade` (기존 Facade, 여러 도메인 Service 조합 유지)
   - `gradeAnswers(...)`
     - 1단계: 답안 순서대로 돌며 답변한 답안은 `interviewGradingService.judgeAsync(InterviewGradingInputDto.of(sessionId, answer, question, concepts, inputType))`로 요청을 모두 먼저 보낸다. 무응답 답안은 요청하지 않는다
     - 2단계: 답안 순서대로 future를 `join()`해 `interviewScoringPolicy.score(judgment, concepts)`로 점수를 만들고, 무응답은 `InterviewScoreDto.noResponse()`. 결과 순서는 답안 순서 그대로다
     - `join()`의 `CompletionException`은 원인(`RestApiException`)으로 풀어 다시 던진다. 첫 실패에서 기다림을 멈추고 `grade`의 기존 `catch`가 `handleGradingFailure`로 처리한다. 이미 보낸 나머지 판정은 끝까지 돌지만 결과는 버린다
   - `gradeAnswer`의 문항별 `getGradingSession` 재확인은 지운다. 판정을 한꺼번에 보내므로 문항 사이에 확인할 지점이 없다. 취소는 지금처럼 저장 시 `completeGrading`의 상태 검증이 막고, `failGradingUnlessAbandoned`가 취소 세션을 실패로 바꾸지 않는다
   - `grade` 시작 시 `getGradingSession` 확인은 유지한다
7. **DTO**: `InterviewGradingInputDto`
   - 필드 앞에 `long sessionId`, `long answerId`, `int displayOrder` 추가(로그 식별용, 프롬프트에는 쓰지 않음)
   - `of(long sessionId, InterviewAnswer answer, InterviewQuestion question, List<InterviewQuestionConcept> concepts, InterviewInputType inputType)` - `answer.getId()`, `answer.getDisplayOrder()`, `answer.getContent()`를 쓴다
   - `TestInterviewGradingRequest.toInput()`은 세 식별자를 0으로 넘긴다
8. **Controller**: 변경 없음
9. **정책 문서** `interview.md`
   - 채점 188행: "문항 판정은 문항 순서대로 한 번에 하나씩 요청한다" → "답변한 문항의 판정을 동시에 요청한다. 서버 전체의 동시 판정 호출은 5건으로 제한하고, 넘는 판정은 대기했다가 보낸다"
   - 채점 193행: 형식 오류 재요청에 호출 실패 규칙을 더한다. "호출 실패는 먼저 게이트웨이가 다음 순위 모델로 넘긴다. 체인이 모두 실패해 한도(429), 서버 오류(5xx), 타임아웃, 연결 실패가 오면 2초 뒤 같은 문항을 한 번 다시 요청한다. 그 밖의 4xx는 다시 요청하지 않는다. 형식 오류 재요청과 합쳐 문항당 호출은 최대 2번이다. 응답은 150초까지 기다린다"
   - 채점 실패 259행: "채점 도중 세션이 취소되면 남은 문항을 판정하지 않고" → "채점 도중 세션이 취소되면 이미 보낸 판정 결과는 버리고"
   - 미결 과제 P12: "호출 방식 확정(문항 동시 요청, 서버 상한 5건, 문항당 최대 2번 호출). 모델 일관성은 미측정"
   - P2(세션 단위 자동 재시도, 재채점)는 그대로 미결

## 결정 필요 (Decisions needed)
- [x] 결정 1: 서버 전체 동시 판정 상한 - **5건으로 확정**. 5건(권장: 측정한 codex-lb 동시 5건 10/10 성공 범위, fallback Gemini 분당 15요청을 덜 누름. 두 세션이 겹치면 뒤 세션은 앞 판정이 빠질 때까지 대기) / 10건(두 세션을 동시에 처리하지만 동시 10건은 미측정이고 fallback 시 Gemini 분당 한도에 빨리 닿음)
- [x] 결정 2: 문항당 재시도 예산 - **총 2회 호출, 호출 실패 뒤 2초 대기로 확정** (`MAX_ATTEMPTS = 2`, `RETRY_BACKOFF = 2초`). 총 2회 호출, 호출 실패 뒤 2초 대기(권장: 최악 약 150초 + 2초 + 150초. 지금 형식 오류 재요청 1회와 같은 상한) / 총 3회 호출, 2초, 10초 대기(회복 기회가 늘지만 최악 약 8분)

## 검증
- 대상 테스트
  - `InterviewGradingClientTest`(순수 JUnit, 가짜 `ChatModel`)
    - 5xx(`TransientAiException("HTTP 503 - ...")`) 다음 정상 응답이면 2번 요청하고 판정을 돌려준다
    - 429(`NonTransientAiException("HTTP 429 - ...")`)가 계속되면 2번 요청하고 `INTERVIEW_GRADING_FAILED`
    - 401이면 1번만 요청하고 `INTERVIEW_GRADING_FAILED`
    - `ResourceAccessException`(원인 `HttpTimeoutException`)이면 다시 요청한다
    - 형식 오류 다음 5xx면 합계 2번으로 끝나고 `INTERVIEW_GRADING_FAILED`
    - 실패 로그에 원인 분류와 상태 코드가 남고 응답 본문 문자열은 남지 않는다(`OutputCaptureExtension`)
    - 응답 모델명이 요청 별칭과 다르면 fallback WARN 로그가 남는다
  - `InterviewGradingFacadeIntegrationTest`
    - 신규: 답변한 5문항 판정이 동시에 진행된다(스텁 응답기가 `CountDownLatch(5)`를 내리고 전원 도착을 5초 기다림. 순차면 시간 초과로 실패)
    - 수정: `일부_문항만_실패해도_부분_저장_없이_채점_실패가_된다`의 호출 횟수 3 → 답변한 문항 수 5
    - 수정: `판정_도중_취소되면_남은_문항을_판정하지_않고_...` → 판정 도중 취소되면 피드백 없이 취소로 남는다(호출 횟수 1 검증 제거)
    - 기존 입력 방식, 무응답, 보상, 취소 경합 테스트는 그대로 통과해야 한다
- 실측(가능하면): 로컬 게이트웨이로 세션 채점 시간 순차 vs 동시 비교

## Deviation Log
- `InterviewGradingClient.java`: 호출 실패 WARN 로그에 예외 클래스 이름(`exception`)을 더하고, 상태 코드가 없으면 `-`(`NO_STATUS`)로 찍음 — 이유: 같은 `UNKNOWN`이라도 어떤 예외였는지 알아야 원인을 좁힐 수 있다. 클래스 이름에는 응답 본문이 없다
- `interview.md`: 채점 절에 로그 정책 한 줄(남기는 항목, 응답 본문과 답변 미기록, fallback 경고)을 더함 — 이유: 응답 본문을 로그에 남기지 않는 것은 운영 규칙이라 코드 주석 대신 정책 문서에 남긴다
