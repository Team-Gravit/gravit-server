package gravit.code.interviewFeedback.infrastructure;

import gravit.code.global.exception.domain.RestApiException;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingConceptDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingInputDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import gravit.code.interviewQuestion.domain.InterviewConceptType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_GRADING_FAILED;

@Slf4j
@Component
@RequiredArgsConstructor
public class InterviewGradingClient {

    private static final Resource SYSTEM_PROMPT = new ClassPathResource("prompts/interview-grading-system.st");
    private static final Resource USER_PROMPT = new ClassPathResource("prompts/interview-grading-user.st");
    private static final String FORMAT = new BeanOutputConverter<>(InterviewGradingJudgmentDto.class).getFormat();
    private static final int MAX_FORMAT_ATTEMPTS = 2;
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

    private final ChatClient chatClient;

    public InterviewGradingJudgmentDto judge(InterviewGradingInputDto input) {
        for (int attempt = 1; attempt <= MAX_FORMAT_ATTEMPTS; attempt++) {
            String content = requestJudgment(input);

            Optional<InterviewGradingJudgmentDto> judgment = interviewGradingJudgmentParser.parse(content);
            if (judgment.isPresent()) {
                return judgment.get();
            }

            log.warn("면접 채점 응답 형식 오류 - attempt: {}", attempt);
        }

        throw new RestApiException(INTERVIEW_GRADING_FAILED);
    }

    private String requestJudgment(InterviewGradingInputDto input) {
        try {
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
                    .content();
        } catch (RuntimeException e) {
            log.error("면접 답변 채점 판정 호출 실패", e);
            throw new RestApiException(INTERVIEW_GRADING_FAILED);
        }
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
}
