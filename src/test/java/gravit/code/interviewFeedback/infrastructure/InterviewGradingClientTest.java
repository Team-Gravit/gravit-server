package gravit.code.interviewFeedback.infrastructure;

import gravit.code.global.exception.domain.RestApiException;
import gravit.code.interview.domain.InterviewInputType;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingConceptDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingInputDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingResultDto;
import gravit.code.interviewQuestion.domain.InterviewConceptType;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.client.ResourceAccessException;

import java.net.http.HttpTimeoutException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_GRADING_FAILED;
import static gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics.JUDGMENT_METRIC;
import static gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics.NO_MODEL;
import static gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics.SUCCESS;
import static gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics.TAG_MODEL;
import static gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics.TAG_OUTCOME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@DisplayName("InterviewGradingClient")
@ExtendWith(OutputCaptureExtension.class)
class InterviewGradingClientTest {

    private static final String REQUESTED_MODEL = "interview-grading";
    private static final String FALLBACK_MODEL = "gemini-3.5-flash-lite";
    private static final String ERROR_BODY = "upstream-secret-body";

    private static final String ESSENTIAL_NAME = "피벗을 기준으로 분할";
    private static final String SUPPLEMENTARY_NAME = "평균 시간복잡도 O(n log n)";
    private static final String VALID_RESPONSE = """
            {"conceptJudgments":[{"name":"%s","evidence":"근거","covered":true}],\
            "wrongConcepts":[],"structureLevel":"CONCLUSION_FIRST","offTopic":false,\
            "irrelevantStatementCount":0,"improvementSuggestion":"제안"}""".formatted(ESSENTIAL_NAME);
    private static final String INVALID_RESPONSE = "{\"conceptJudgments\":[";

    private static InterviewGradingInputDto 입력(InterviewInputType inputType) {
        return new InterviewGradingInputDto(
                1L,
                10L,
                1,
                "퀵 정렬을 설명해 주세요.",
                "피벗을 기준으로 분할하고 재귀적으로 정렬한다.",
                List.of(
                        new InterviewGradingConceptDto(ESSENTIAL_NAME, InterviewConceptType.ESSENTIAL),
                        new InterviewGradingConceptDto(SUPPLEMENTARY_NAME, InterviewConceptType.SUPPLEMENTARY)
                ),
                "피벗을 기준으로 나눠서 정렬합니다.",
                inputType
        );
    }

    private static Supplier<ChatResponse> 응답(String content) {
        return 모델_응답(content, REQUESTED_MODEL);
    }

    private static Supplier<ChatResponse> 모델_응답(
            String content,
            String model
    ) {
        return () -> new ChatResponse(
                List.of(new Generation(new AssistantMessage(content))),
                ChatResponseMetadata.builder().model(model).build()
        );
    }

    private static Supplier<ChatResponse> 호출_실패(RuntimeException exception) {
        return () -> {
            throw exception;
        };
    }

    private static class ScriptedChatModel implements ChatModel {

        private final Deque<Supplier<ChatResponse>> responses;
        private final List<Prompt> prompts = new ArrayList<>();

        @SafeVarargs
        private ScriptedChatModel(Supplier<ChatResponse>... responses) {
            this.responses = new ArrayDeque<>(List.of(responses));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            return responses.removeFirst().get();
        }

        private int callCount() {
            return prompts.size();
        }

        private Prompt firstPrompt() {
            return prompts.get(0);
        }
    }

    private static InterviewGradingClient 클라이언트(ChatModel chatModel) {
        return 클라이언트(chatModel, new SimpleMeterRegistry());
    }

    private static InterviewGradingClient 클라이언트(
            ChatModel chatModel,
            MeterRegistry meterRegistry
    ) {
        OpenAiChatProperties chatProperties = new OpenAiChatProperties();
        chatProperties.getOptions().setModel(REQUESTED_MODEL);

        return new InterviewGradingClient(
                new InterviewGradingJudgmentParser(),
                new InterviewGradingMetrics(meterRegistry),
                ChatClient.create(chatModel),
                chatProperties
        );
    }

    private static long 판정_호출_수(
            MeterRegistry meterRegistry,
            String model,
            String outcome
    ) {
        Timer timer = meterRegistry.find(JUDGMENT_METRIC)
                .tag(TAG_MODEL, model)
                .tag(TAG_OUTCOME, outcome)
                .timer();

        return timer == null ? 0 : timer.count();
    }

    private static void 채점_실패를_던진다(
            InterviewGradingClient client,
            InterviewGradingInputDto input
    ) {
        assertThatThrownBy(() -> client.judge(input))
                .isInstanceOf(RestApiException.class)
                .extracting(e -> ((RestApiException) e).getErrorCode())
                .isEqualTo(INTERVIEW_GRADING_FAILED);
    }

    @Nested
    @DisplayName("판정을 요청할 때")
    class Judge {

        @Test
        void 형식이_맞으면_한_번만_요청한다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));

            // when
            InterviewGradingJudgmentDto result = 클라이언트(chatModel).judge(입력(InterviewInputType.TEXT)).judgment();

            // then
            assertSoftly(softly -> {
                softly.assertThat(result.conceptJudgments().get(0).name()).isEqualTo(ESSENTIAL_NAME);
                softly.assertThat(chatModel.callCount()).isEqualTo(1);
            });
        }

        @Test
        void 첫_응답이_형식_오류면_한_번_다시_요청해_두_번째_응답을_쓴다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(INVALID_RESPONSE), 응답(VALID_RESPONSE));

            // when
            InterviewGradingJudgmentDto result = 클라이언트(chatModel).judge(입력(InterviewInputType.TEXT)).judgment();

            // then
            assertSoftly(softly -> {
                softly.assertThat(result.conceptJudgments().get(0).name()).isEqualTo(ESSENTIAL_NAME);
                softly.assertThat(chatModel.callCount()).isEqualTo(2);
            });
        }

        @Test
        void 두_번_모두_형식_오류면_채점_실패를_던진다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(INVALID_RESPONSE), 응답(INVALID_RESPONSE));

            // when & then
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));
            assertThat(chatModel.callCount()).isEqualTo(2);
        }

        @Test
        void 형식_오류_다음_호출_실패면_합계_두_번으로_끝난다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    응답(INVALID_RESPONSE),
                    호출_실패(new TransientAiException("HTTP 503 - " + ERROR_BODY)),
                    응답(VALID_RESPONSE)
            );

            // when & then
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));
            assertThat(chatModel.callCount()).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("호출이 실패할 때")
    class CallFailure {

        @Test
        void 서버_오류_다음_정상_응답이면_다시_요청해_판정을_돌려준다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new TransientAiException("HTTP 503 - " + ERROR_BODY)),
                    응답(VALID_RESPONSE)
            );

            // when
            InterviewGradingJudgmentDto result = 클라이언트(chatModel).judge(입력(InterviewInputType.TEXT)).judgment();

            // then
            assertSoftly(softly -> {
                softly.assertThat(result.conceptJudgments().get(0).name()).isEqualTo(ESSENTIAL_NAME);
                softly.assertThat(chatModel.callCount()).isEqualTo(2);
            });
        }

        @Test
        void 한도_초과가_계속되면_두_번_요청하고_채점_실패를_던진다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new NonTransientAiException("HTTP 429 - " + ERROR_BODY)),
                    호출_실패(new NonTransientAiException("HTTP 429 - " + ERROR_BODY))
            );

            // when & then
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));
            assertThat(chatModel.callCount()).isEqualTo(2);
        }

        @Test
        void 타임아웃이면_다시_요청한다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new ResourceAccessException("I/O error", new HttpTimeoutException("request timed out"))),
                    응답(VALID_RESPONSE)
            );

            // when
            클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

            // then
            assertThat(chatModel.callCount()).isEqualTo(2);
        }

        @Test
        void 한도_초과_외_4xx면_다시_요청하지_않는다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new NonTransientAiException("HTTP 401 - " + ERROR_BODY)),
                    응답(VALID_RESPONSE)
            );

            // when & then
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));
            assertThat(chatModel.callCount()).isEqualTo(1);
        }

        @Test
        void 분류할_수_없는_실패면_다시_요청하지_않는다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new IllegalStateException(ERROR_BODY)),
                    응답(VALID_RESPONSE)
            );

            // when & then
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));
            assertThat(chatModel.callCount()).isEqualTo(1);
        }

        @Test
        void 실패_로그에_원인과_상태_코드를_남기고_응답_본문은_남기지_않는다(CapturedOutput output) {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new NonTransientAiException("HTTP 429 - " + ERROR_BODY)),
                    호출_실패(new TransientAiException("HTTP 503 - " + ERROR_BODY))
            );

            // when
            채점_실패를_던진다(클라이언트(chatModel), 입력(InterviewInputType.TEXT));

            // then
            assertSoftly(softly -> {
                softly.assertThat(output.getOut()).contains("failureType: RATE_LIMIT, status: 429");
                softly.assertThat(output.getOut()).contains("failureType: SERVER_ERROR, status: 503");
                softly.assertThat(output.getOut()).contains("면접 채점 판정 실패 - sessionId: 1, answerId: 10, order: 1, attempts: 2, failureType: SERVER_ERROR");
                softly.assertThat(output.getAll()).doesNotContain(ERROR_BODY);
            });
        }
    }

    @Nested
    @DisplayName("응답 모델을 기록할 때")
    class RespondedModel {

        @Test
        void 요청_별칭과_다른_모델이_답하면_fallback_경고를_남긴다(CapturedOutput output) {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(모델_응답(VALID_RESPONSE, FALLBACK_MODEL));

            // when
            클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

            // then
            assertThat(output.getOut()).contains("면접 채점 fallback 모델 응답", "requestedModel: " + REQUESTED_MODEL, "respondedModel: " + FALLBACK_MODEL);
        }

        @Test
        void 요청_별칭이_답하면_fallback_경고를_남기지_않는다(CapturedOutput output) {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));

            // when
            클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

            // then
            assertThat(output.getOut()).doesNotContain("면접 채점 fallback 모델 응답");
        }
    }

    @Nested
    @DisplayName("지표를 남길 때")
    class Metrics {

        @Test
        void 판정에_성공하면_응답_모델과_성공으로_한_건_남기고_결과에_응답_모델을_담는다() {
            // given
            MeterRegistry meterRegistry = new SimpleMeterRegistry();
            ScriptedChatModel chatModel = new ScriptedChatModel(모델_응답(VALID_RESPONSE, FALLBACK_MODEL));

            // when
            InterviewGradingResultDto result = 클라이언트(chatModel, meterRegistry).judge(입력(InterviewInputType.TEXT));

            // then
            assertSoftly(softly -> {
                softly.assertThat(result.respondedModel()).isEqualTo(FALLBACK_MODEL);
                softly.assertThat(판정_호출_수(meterRegistry, FALLBACK_MODEL, SUCCESS)).isEqualTo(1);
            });
        }

        @Test
        void 형식_오류_다음_성공이면_형식_오류와_성공을_한_건씩_남긴다() {
            // given
            MeterRegistry meterRegistry = new SimpleMeterRegistry();
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(INVALID_RESPONSE), 응답(VALID_RESPONSE));

            // when
            클라이언트(chatModel, meterRegistry).judge(입력(InterviewInputType.TEXT));

            // then
            assertSoftly(softly -> {
                softly.assertThat(판정_호출_수(meterRegistry, REQUESTED_MODEL, InterviewGradingFailureType.FORMAT.name())).isEqualTo(1);
                softly.assertThat(판정_호출_수(meterRegistry, REQUESTED_MODEL, SUCCESS)).isEqualTo(1);
            });
        }

        @Test
        void 한도_초과로_실패하면_모델_없이_한도로_호출마다_남긴다() {
            // given
            MeterRegistry meterRegistry = new SimpleMeterRegistry();
            ScriptedChatModel chatModel = new ScriptedChatModel(
                    호출_실패(new NonTransientAiException("HTTP 429 - " + ERROR_BODY)),
                    호출_실패(new NonTransientAiException("HTTP 429 - " + ERROR_BODY))
            );

            // when
            채점_실패를_던진다(클라이언트(chatModel, meterRegistry), 입력(InterviewInputType.TEXT));

            // then
            assertThat(판정_호출_수(meterRegistry, NO_MODEL, InterviewGradingFailureType.RATE_LIMIT.name())).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("프롬프트를 만들 때")
    class BuildPrompt {

        @Test
        void 개념을_종류별로_묶고_태그를_붙이지_않는다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));

            // when
            클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

            // then
            String userText = chatModel.firstPrompt().getUserMessage().getText();
            assertSoftly(softly -> {
                softly.assertThat(userText).contains("필수 개념\n- " + ESSENTIAL_NAME + "\n보조 개념\n- " + SUPPLEMENTARY_NAME);
                softly.assertThat(userText).doesNotContain("[ESSENTIAL]", "[SUPPLEMENTARY]");
            });
        }

        @Test
        void 답변에_입력_방식을_싣고_출력_형식을_붙인다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));

            // when
            클라이언트(chatModel).judge(입력(InterviewInputType.VOICE));

            // then
            String userText = chatModel.firstPrompt().getUserMessage().getText();
            assertSoftly(softly -> {
                softly.assertThat(userText).contains("<answer input=\"VOICE\">");
                softly.assertThat(userText).contains("\"improvementSuggestion\"");
            });
        }

        @Test
        void 보조_개념이_없으면_보조_묶음을_넣지_않는다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));
            InterviewGradingInputDto input = new InterviewGradingInputDto(
                    1L,
                    10L,
                    1,
                    "질문",
                    "모범답안",
                    List.of(new InterviewGradingConceptDto(ESSENTIAL_NAME, InterviewConceptType.ESSENTIAL)),
                    "답변",
                    InterviewInputType.TEXT
            );

            // when
            클라이언트(chatModel).judge(input);

            // then
            String userText = chatModel.firstPrompt().getUserMessage().getText();
            assertSoftly(softly -> {
                softly.assertThat(userText).contains("필수 개념\n- " + ESSENTIAL_NAME);
                softly.assertThat(userText).doesNotContain("보조 개념");
            });
        }
    }
}
