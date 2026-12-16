# [PLAN-658] 면접 채점 응답 형식 오류와 점수 누락 방지

> 이슈: #658
> 브랜치: fix/658-interview-grading-response

## 목표
채점 LLM이 HTTP 200으로 답해도 JSON 형식이 어긋나면(키 중복, 문자열 속 실제 줄바꿈) 세션 전체가 GRADING_FAILED가 되는 문제와, 개념명에 `[ESSENTIAL]` 태그가 복사돼 전달한 개념이 0점 처리되는 문제를 막는다.
응답은 관대하게 읽고 실패하면 1회 다시 요청하며, 실패를 부르는 프롬프트 표기(태그 붙은 개념 목록, 실제 줄바꿈으로 보여 준 개선 제안 틀, 음성 답변 안내 없음, 상충하고 중복된 형식 지시)를 고친다.

## 영향 범위
### 신규 파일
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingJudgmentParser.java` - LLM 응답 원문을 판정 DTO로 관대하게 변환하고 개념명을 정규화
- `src/test/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingJudgmentParserTest.java` - 파서 순수 JUnit 테스트
- `src/test/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClientTest.java` - 가짜 `ChatModel`로 재요청과 프롬프트 구성을 검증하는 순수 JUnit 테스트

### 수정 파일
- `src/main/java/gravit/code/interviewFeedback/infrastructure/InterviewGradingClient.java` - `.entity()` 대신 원문(`content()`)을 받아 파서로 변환, 형식 오류면 1회 재요청, 개념 목록을 종류별 묶음으로 표기, 입력 방식 전달
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewGradingInputDto.java` - `InterviewInputType inputType` 필드 추가
- `src/main/java/gravit/code/interviewFeedback/facade/InterviewGradingFacade.java` - 세션의 입력 방식을 판정 입력에 넘김
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewGradingJudgmentDto.java` - `improvementSuggestion` 설명에서 형식 규칙을 빼고 system 지시를 가리키게 함
- `src/main/java/gravit/code/interviewFeedback/dto/internal/InterviewConceptJudgmentDto.java` - `name`, `evidence` 설명 수정
- `src/main/resources/prompts/interview-grading-system.st` - 입력 방식 안내, 개념명 규칙, 음성 인식 오류 규칙, 개선 제안 틀을 JSON 문자열 표기로, [출력] 상충 문구 정리
- `src/main/resources/prompts/interview-grading-user.st` - `<answer input="{inputType}">`, 끝에 `{format}` 자리 추가
- `src/test/java/gravit/code/support/StubInterviewGradingClient.java` - 생성자 시그니처 변경 반영(`super(null, null)`)
- `src/test/java/gravit/code/interviewFeedback/facade/InterviewGradingFacadeIntegrationTest.java` - 입력 방식 전달 검증 추가
- `.claude/spec/service-policy/interview.md` - 채점 절에 형식 오류 재요청, 입력 방식 전달, 개념명 정규화 추가 (정책 변경)

## 구현 계획
1. **Entity / Flyway**: 변경 없음

2. **Repository**: 변경 없음

3. **Infrastructure**
   - `InterviewGradingJudgmentParser` (`@Component`)
     - 상수
       - `ObjectMapper LENIENT_MAPPER = JsonMapper.builder().enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS).disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).build()`
       - `Pattern CODE_FENCE` - 앞뒤 ```` ```json ```` / ```` ``` ```` 제거용
       - `Pattern CONCEPT_NAME_PREFIX = ^\s*(?:-\s*)?(?:\[(?:ESSENTIAL|SUPPLEMENTARY)\]\s*)?` - 목록 기호와 옛 태그 제거
     - `public Optional<InterviewGradingJudgmentDto> parse(String content)`
       1. null, 공백이면 `Optional.empty()`
       2. 코드 블록 표시를 벗긴다
       3. `LENIENT_MAPPER.readTree(...)` → `treeToValue(node, InterviewGradingJudgmentDto.class)`. 트리 단계에서 중복 키는 마지막 값이 남고(12/15 재현 확인), 필수 필드 누락은 `@JsonProperty(required = true)`로 변환 단계에서 실패한다
       4. `JacksonException`이면 `log.warn("면접 채점 응답 형식 오류 - {}", e.getOriginalMessage())` 후 `Optional.empty()`. 답변 원문이 섞일 수 있어 응답 본문은 로그에 남기지 않는다
       5. `normalizeConceptNames(judgment)`를 적용해 반환
     - `private InterviewGradingJudgmentDto normalizeConceptNames(InterviewGradingJudgmentDto judgment)` - 각 `name`에서 `CONCEPT_NAME_PREFIX`를 지우고 `strip()`한 새 `InterviewConceptJudgmentDto` 목록으로 다시 만든다. `conceptJudgments`가 null이면 그대로 둔다
   - `InterviewGradingClient`
     - 생성자 주입: `ChatClient chatClient`, `InterviewGradingJudgmentParser interviewGradingJudgmentParser`
     - 상수 추가: `MAX_FORMAT_ATTEMPTS = 2`, `PARAM_INPUT_TYPE = "inputType"`, `PARAM_FORMAT = "format"`, `FORMAT = new BeanOutputConverter<>(InterviewGradingJudgmentDto.class).getFormat()`, 개념 묶음 제목 `ESSENTIAL_HEADER = "필수 개념"`, `SUPPLEMENTARY_HEADER = "보조 개념"`, `CONCEPT_LINE_FORMAT = "- %s"`. 기존 `"- [%s] %s"`는 지운다
     - `public InterviewGradingJudgmentDto judge(InterviewGradingInputDto input)`
       ```
       for attempt in 1..MAX_FORMAT_ATTEMPTS:
           String content = requestJudgment(input)       // 호출 실패는 바로 INTERVIEW_GRADING_FAILED
           Optional<Dto> judgment = parser.parse(content)
           if present: return
           log.warn("면접 채점 응답 형식 오류로 재요청 - attempt: {}", attempt)
       throw new RestApiException(INTERVIEW_GRADING_FAILED)
       ```
       - 재요청은 형식 오류에만 한다. 429, 5xx, 타임아웃은 지금처럼 Spring AI 재시도와 LiteLLM fallback이 맡는다
     - `private String requestJudgment(InterviewGradingInputDto input)` - 기존 호출부를 옮기고 `.entity(...)`를 `.content()`로 바꾼다. 파라미터에 `inputType`(`input.inputType().name()`), `format`(`FORMAT`)을 더한다. `RuntimeException`이면 지금처럼 `log.error` 후 `INTERVIEW_GRADING_FAILED`
     - `private String buildConceptLines(List<InterviewGradingConceptDto> concepts)` - 종류별로 묶어 아래처럼 만든다. 해당 종류가 없으면 그 묶음을 생략한다
       ```
       필수 개념
       - 이름
       - 이름
       보조 개념
       - 이름
       ```

4. **Facade**: `InterviewGradingFacade`
   - `grade()`: 첫 줄의 `interviewSessionQueryService.getGradingSession(sessionId)` 반환값을 `InterviewSession session`으로 받고 `session.getInputType()`을 `gradeAnswers(...)`에 넘긴다
   - `gradeAnswers(..., InterviewInputType inputType)`, `gradeAnswer(..., InterviewInputType inputType)` - 파라미터 추가
   - `gradeAnswer()`: `InterviewGradingInputDto.of(question, concepts, answer.getContent(), inputType)`
   - 여러 도메인 조합이라 기존 Facade를 그대로 쓴다

5. **DTO**
   - `InterviewGradingInputDto`: 마지막 필드 `InterviewInputType inputType` 추가, `of(question, concepts, answerContent, inputType)`
   - `InterviewConceptJudgmentDto`
     - `name`: "핵심 개념 목록의 개념명만 그대로 쓴다. 목록 기호(-)와 묶음 제목은 붙이지 않는다"
     - `evidence`: "전달했을 때 근거가 되는 답변 원문 구간을 수정 없이 인용. 전달하지 않았으면 빈 문자열". 스키마 타입(string)과 설명을 맞춘다. evidence는 점수 계산과 저장에 쓰지 않는다
   - `InterviewGradingJudgmentDto.improvementSuggestion`: "개선 제안 Markdown 문자열. 형식은 시스템 지시 6번을 따르고 줄바꿈은 \\n으로 쓴다"

6. **Controller**: 변경 없음

7. **Prompt**
   - `interview-grading-system.st`
     - [입력] `<concepts>`: "핵심 개념 목록. '필수 개념' 묶음과 '보조 개념' 묶음으로 나뉜다"
     - [입력] `<answer>`: 기존 문장 + "input 속성이 VOICE면 음성 인식 결과를 지원자가 확인, 수정한 텍스트이고 TEXT면 직접 입력한 텍스트다"
     - 1번: "개념명(name)은 목록의 개념명만 그대로 쓴다. 목록 기호와 묶음 제목은 쓰지 않는다. 필수, 보조 구분 없이 목록의 모든 개념을 하나씩 판정한다"
     - 2번에 추가: "VOICE 답변에서 발음이 비슷한 단어로 잘못 인식된 표기나 기호를 소리 나는 대로 적은 표기는 잘못이 아니다"
     - 6번: 33~42줄의 실제 줄바꿈 틀을 JSON 문자열 표기 예시로 바꾼다
       ```
       - JSON 문자열 안의 줄바꿈은 \n으로 쓴다. 예:
         "**첫 번째 개선 사항 제목**\n\n첫 번째 개선 내용\n\n<br>\n\n**두 번째 개선 사항 제목**\n\n두 번째 개선 내용"
       ```
     - [출력]: "JSON 객체 하나만 출력한다. 앞뒤 설명과 코드 블록을 붙이지 않는다. 같은 필드를 두 번 쓰지 않는다". "마크다운을 넣지 않는다"는 지운다(6번과 상충)
   - `interview-grading-user.st`: `<answer>` → `<answer input="{inputType}">`, 파일 끝에 빈 줄 하나 뒤 `{format}`

8. **정책** `.claude/spec/service-policy/interview.md` 채점 절
   - 190줄 채점 입력에 입력 방식 추가: "채점 입력은 문제, 모범답안, 핵심 개념 목록, 제출된 텍스트, 입력 방식이다. 음성 답변이면 인식 오류를 틀린 개념으로 보지 않게 알린다"
   - 추가: "판정 응답의 JSON 형식이 어긋나면 같은 문항을 한 번 다시 요청한다. 다시 실패하면 세션은 채점 실패다. 호출 자체의 실패(한도, 서버 오류, 타임아웃)는 게이트웨이의 다음 순위 모델이 맡는다"
   - 추가: "개념명은 목록 기호와 분류 표기를 지운 뒤 이름이 같을 때 전달로 센다"

## 결정 필요 (Decisions needed)
- [x] 개념 목록 표기 - **A 채택**. A. 종류별 묶음 제목 + 이름만(DTO 유지, 서버에서 옛 태그도 정규화) / B. 번호를 붙여 판정도 번호로 받기(DTO, 점수 계산 변경)
- [x] 형식 규칙을 둘 곳 - **A 채택**. A. system 6번 한 곳, DTO 설명은 필드 의미만(dto.md의 "판정 기준은 `@JsonPropertyDescription`"은 판정 기준에만 적용하고 형식 규칙은 예외) / B. 두 곳 모두 유지하되 문구만 일치
- [x] 재요청 범위 - **A 채택**. A. 형식 오류에만 1회 / B. 모든 실패에 1회

## 검증
- 대상 테스트
  - `InterviewGradingJudgmentParserTest` (순수 JUnit)
    - 키가 중복된 응답을 마지막 값으로 읽는다
    - 문자열 속 실제 줄바꿈이 있는 응답을 읽는다
    - 코드 블록으로 감싼 응답을 읽는다
    - 개념명의 `[ESSENTIAL] `, `- ` 접두를 지운다
    - 필수 필드가 빠졌거나 잘린 응답은 빈 값을 돌려준다
  - `InterviewGradingClientTest` (순수 JUnit, 응답을 차례로 돌려주는 가짜 `ChatModel` + `ChatClient.create`)
    - 첫 응답이 형식 오류면 한 번 다시 요청해 두 번째 응답을 쓴다
    - 두 번 모두 형식 오류면 `INTERVIEW_GRADING_FAILED`를 던지고 호출은 2회다
    - 호출 자체가 실패하면 다시 요청하지 않고 `INTERVIEW_GRADING_FAILED`를 던진다
    - 보낸 프롬프트에 `[ESSENTIAL]`이 없고 묶음 제목과 `input="VOICE"`가 들어간다
  - `InterviewGradingFacadeIntegrationTest`: 음성 세션 채점 시 스텁이 받은 입력의 `inputType`이 VOICE다
  - 기존 `InterviewScoringPolicyIntegrationTest`, `InterviewGradingFacadeIntegrationTest` 전체 통과
- 로컬 재측정: 로컬 LiteLLM(codex-lb terra, Gemini flash-lite, Groq gpt-oss)으로 같은 2개 사례를 모델당 10회, 변경 전후 형식 준수율과 태그 복사율 비교. 결과는 노션 "2026-12-14/ 면접 질문, stt-tts llm 활용 대안"에 기록

## Deviation Log
- `src/main/java/gravit/code/test/interview/dto/request/TestInterviewGradingRequest.java`: 선택 필드 `inputType` 추가(비우면 TEXT) - 이유: `InterviewGradingInputDto` 필드 추가로 QA 채점 API가 컴파일되지 않음. 계획서 영향 범위에서 빠진 호출부
- `InterviewGradingClient`: 주입 필드 순서를 파서(프로젝트 컴포넌트) → `ChatClient`(프레임워크 객체)로 둠 - 이유: common.md 주입 필드 순서. 스텁은 `super(null, null)`
- 테스트 파일(`InterviewGradingJudgmentParserTest`, `InterviewGradingClientTest`, `InterviewGradingFacadeIntegrationTest` 보강): 이 단계에서 작성하지 않음 - 이유: implement 스킬 범위 밖(테스트 작성은 write-test)
