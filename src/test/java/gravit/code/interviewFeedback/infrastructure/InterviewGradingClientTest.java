package gravit.code.interviewFeedback.infrastructure;

import gravit.code.global.exception.domain.RestApiException;
import gravit.code.interview.domain.InterviewInputType;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingConceptDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingInputDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import gravit.code.interviewQuestion.domain.InterviewConceptType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Supplier;

import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_GRADING_FAILED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@DisplayName("InterviewGradingClient")
class InterviewGradingClientTest {

    private static final String ESSENTIAL_NAME = "피벗을 기준으로 분할";
    private static final String SUPPLEMENTARY_NAME = "평균 시간복잡도 O(n log n)";
    private static final String VALID_RESPONSE = """
            {"conceptJudgments":[{"name":"%s","evidence":"근거","covered":true}],\
            "wrongConcepts":[],"structureLevel":"CONCLUSION_FIRST","offTopic":false,\
            "irrelevantStatementCount":0,"improvementSuggestion":"제안"}""".formatted(ESSENTIAL_NAME);
    private static final String INVALID_RESPONSE = "{\"conceptJudgments\":[";

    private static InterviewGradingInputDto 입력(InterviewInputType inputType) {
        return new InterviewGradingInputDto(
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

    private static Supplier<String> 응답(String content) {
        return () -> content;
    }

    private static Supplier<String> 호출_실패() {
        return () -> {
            throw new IllegalStateException("gateway down");
        };
    }

    private static class ScriptedChatModel implements ChatModel {

        private final Deque<Supplier<String>> responses;
        private final List<Prompt> prompts = new ArrayList<>();

        @SafeVarargs
        private ScriptedChatModel(Supplier<String>... responses) {
            this.responses = new ArrayDeque<>(List.of(responses));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            String content = responses.removeFirst().get();
            return new ChatResponse(List.of(new Generation(new AssistantMessage(content))));
        }

        private int callCount() {
            return prompts.size();
        }

        private Prompt firstPrompt() {
            return prompts.get(0);
        }
    }

    private static InterviewGradingClient 클라이언트(ChatModel chatModel) {
        return new InterviewGradingClient(new InterviewGradingJudgmentParser(), ChatClient.create(chatModel));
    }

    @Nested
    @DisplayName("판정을 요청할 때")
    class Judge {

        @Test
        void 형식이_맞으면_한_번만_요청한다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(응답(VALID_RESPONSE));

            // when
            InterviewGradingJudgmentDto result = 클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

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
            InterviewGradingJudgmentDto result = 클라이언트(chatModel).judge(입력(InterviewInputType.TEXT));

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
            InterviewGradingClient client = 클라이언트(chatModel);

            // when & then
            assertThatThrownBy(() -> client.judge(입력(InterviewInputType.TEXT)))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_GRADING_FAILED);
            assertThat(chatModel.callCount()).isEqualTo(2);
        }

        @Test
        void 호출_자체가_실패하면_다시_요청하지_않고_채점_실패를_던진다() {
            // given
            ScriptedChatModel chatModel = new ScriptedChatModel(호출_실패(), 응답(VALID_RESPONSE));
            InterviewGradingClient client = 클라이언트(chatModel);

            // when & then
            assertThatThrownBy(() -> client.judge(입력(InterviewInputType.TEXT)))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_GRADING_FAILED);
            assertThat(chatModel.callCount()).isEqualTo(1);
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
