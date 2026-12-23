package gravit.code.interviewFeedback.infrastructure;

import gravit.code.global.exception.domain.RestApiException;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingConceptDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingInputDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingResultDto;
import gravit.code.interviewQuestion.domain.InterviewConceptType;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_GRADING_FAILED;

@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewGradingClient {

    private static final Resource SYSTEM_PROMPT = new ClassPathResource("prompts/interview-grading-system.st");
    private static final Resource USER_PROMPT = new ClassPathResource("prompts/interview-grading-user.st");
    private static final String FORMAT = new BeanOutputConverter<>(InterviewGradingJudgmentDto.class).getFormat();
    private static final int MAX_ATTEMPTS = 2;
    private static final Duration RETRY_BACKOFF = Duration.ofSeconds(2);
    private static final String NO_STATUS = "-";
    private static final String ESSENTIAL_HEADER = "필수 개념";
    private static final String SUPPLEMENTARY_HEADER = "보조 개념";
    private static final String CONCEPT_LINE_FORMAT = "- %s";
    private static final String CONCEPT_LINE_SEPARATOR = "\n";
    private static final String PARAM_QUESTION_CONTENT = "questionContent";
    private static final String PARAM_MODEL_ANSWER = "modelAnswer";
    private static final String PARAM_CONCEPTS = "concepts";
    private static final String PARAM_INPUT_TYPE = "inputType";
    private static final String PARAM_ANSWER_CONTENT = "answerContent";
    private static final String PARAM_FORMAT = "format";

    private final InterviewGradingJudgmentParser interviewGradingJudgmentParser;
    private final InterviewGradingMetrics interviewGradingMetrics;

    private final ChatClient chatClient;
    private final OpenAiChatProperties openAiChatProperties;

    public InterviewGradingResultDto judge(InterviewGradingInputDto input) {
        InterviewGradingFailureType failureType = InterviewGradingFailureType.UNKNOWN;
        int attempt = 0;

        while (attempt < MAX_ATTEMPTS) {
            attempt++;

            Timer.Sample sample = interviewGradingMetrics.startJudgment();
            ChatResponse response;
            try {
                response = requestJudgment(input);
            } catch (RuntimeException e) {
                failureType = InterviewGradingFailureType.from(e);
                interviewGradingMetrics.recordJudgmentFailure(sample, failureType);
                logCallFailure(input, attempt, failureType, e);

                if (!failureType.isRetryable() || attempt == MAX_ATTEMPTS) {
                    break;
                }

                waitBeforeRetry();
                continue;
            }

            String respondedModel = extractModel(response);
            Optional<InterviewGradingJudgmentDto> judgment = interviewGradingJudgmentParser.parse(extractContent(response));
            if (judgment.isPresent()) {
                interviewGradingMetrics.recordJudgmentSuccess(sample, respondedModel);
                logRespondedModel(input, attempt, respondedModel);
                return InterviewGradingResultDto.of(judgment.get(), respondedModel);
            }

            failureType = InterviewGradingFailureType.FORMAT;
            interviewGradingMetrics.recordJudgmentFormatError(sample, respondedModel);
            log.warn("면접 채점 응답 형식 오류 - sessionId: {}, answerId: {}, order: {}, attempt: {}",
                    input.sessionId(), input.answerId(), input.displayOrder(), attempt);
        }

        log.error("면접 채점 판정 실패 - sessionId: {}, answerId: {}, order: {}, attempts: {}, failureType: {}",
                input.sessionId(), input.answerId(), input.displayOrder(), attempt, failureType);
        throw new RestApiException(INTERVIEW_GRADING_FAILED);
    }

    private ChatResponse requestJudgment(InterviewGradingInputDto input) {
        return chatClient.prompt()
                .system(SYSTEM_PROMPT)
                .user(user -> user.text(USER_PROMPT)
                        .param(PARAM_QUESTION_CONTENT, input.questionContent())
                        .param(PARAM_MODEL_ANSWER, input.modelAnswer())
                        .param(PARAM_CONCEPTS, buildConceptLines(input.concepts()))
                        .param(PARAM_INPUT_TYPE, input.inputType().name())
                        .param(PARAM_ANSWER_CONTENT, input.answerContent())
                        .param(PARAM_FORMAT, FORMAT))
                .call()
                .chatResponse();
    }

    private String buildConceptLines(List<InterviewGradingConceptDto> concepts) {
        List<String> lines = new ArrayList<>();

        addConceptGroup(lines, ESSENTIAL_HEADER, concepts, InterviewConceptType.ESSENTIAL);
        addConceptGroup(lines, SUPPLEMENTARY_HEADER, concepts, InterviewConceptType.SUPPLEMENTARY);

        return String.join(CONCEPT_LINE_SEPARATOR, lines);
    }

    private void addConceptGroup(
            List<String> lines,
            String header,
            List<InterviewGradingConceptDto> concepts,
            InterviewConceptType type
    ) {
        List<String> names = concepts.stream()
                .filter(concept -> concept.type() == type)
                .map(concept -> CONCEPT_LINE_FORMAT.formatted(concept.name()))
                .toList();

        if (names.isEmpty()) {
            return;
        }

        lines.add(header);
        lines.addAll(names);
    }

    private void logCallFailure(
            InterviewGradingInputDto input,
            int attempt,
            InterviewGradingFailureType failureType,
            RuntimeException cause
    ) {
        log.warn("면접 채점 판정 호출 실패 - sessionId: {}, answerId: {}, order: {}, attempt: {}, failureType: {}, status: {}, exception: {}",
                input.sessionId(),
                input.answerId(),
                input.displayOrder(),
                attempt,
                failureType,
                InterviewGradingFailureType.statusCode(cause).map(String::valueOf).orElse(NO_STATUS),
                cause.getClass().getSimpleName());
    }

    private void waitBeforeRetry() {
        try {
            Thread.sleep(RETRY_BACKOFF);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RestApiException(INTERVIEW_GRADING_FAILED);
        }
    }

    private String extractModel(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return null;
        }

        return response.getMetadata().getModel();
    }

    private String extractContent(ChatResponse response) {
        if (response == null || response.getResult() == null) {
            return null;
        }

        return response.getResult().getOutput().getText();
    }

    private void logRespondedModel(
            InterviewGradingInputDto input,
            int attempt,
            String respondedModel
    ) {
        String requestedModel = openAiChatProperties.getOptions().getModel();

        if (Objects.equals(requestedModel, respondedModel)) {
            log.info("면접 채점 판정 완료 - sessionId: {}, answerId: {}, order: {}, attempts: {}, model: {}",
                    input.sessionId(), input.answerId(), input.displayOrder(), attempt, respondedModel);
            return;
        }

        log.warn("면접 채점 fallback 모델 응답 - sessionId: {}, answerId: {}, order: {}, attempts: {}, requestedModel: {}, respondedModel: {}",
                input.sessionId(), input.answerId(), input.displayOrder(), attempt, requestedModel, respondedModel);
    }
}
