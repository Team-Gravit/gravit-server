package gravit.code.interviewFeedback.infrastructure;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import gravit.code.interviewFeedback.dto.internal.InterviewConceptJudgmentDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
public class InterviewGradingJudgmentParser {

    private static final ObjectMapper LENIENT_MAPPER = JsonMapper.builder()
            .enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS)
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();
    private static final Pattern CODE_FENCE = Pattern.compile("^```(?:json)?\\s*(.*?)\\s*```$", Pattern.DOTALL);
    private static final Pattern CONCEPT_NAME_PREFIX = Pattern.compile("^\\s*(?:-\\s+|-(?=\\[))?(?:\\[(?:ESSENTIAL|SUPPLEMENTARY)]\\s*)?");

    public Optional<InterviewGradingJudgmentDto> parse(String content) {
        if (content == null || content.isBlank()) {
            return Optional.empty();
        }

        String json = stripCodeFence(content.strip());

        try {
            JsonNode node = LENIENT_MAPPER.readTree(json);
            InterviewGradingJudgmentDto judgment = LENIENT_MAPPER.treeToValue(node, InterviewGradingJudgmentDto.class);

            if (!hasRequiredValues(judgment)) {
                log.warn("면접 채점 응답 형식 오류 - 필수 값이 null");
                return Optional.empty();
            }

            return Optional.of(normalizeConceptNames(judgment));
        } catch (JacksonException e) {
            log.warn("면접 채점 응답 형식 오류 - {}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private String stripCodeFence(String content) {
        Matcher matcher = CODE_FENCE.matcher(content);

        return matcher.matches() ? matcher.group(1) : content;
    }

    private boolean hasRequiredValues(InterviewGradingJudgmentDto judgment) {
        return judgment != null
                && judgment.conceptJudgments() != null
                && judgment.conceptJudgments().stream().allMatch(Objects::nonNull)
                && judgment.wrongConcepts() != null
                && judgment.structureLevel() != null;
    }

    private InterviewGradingJudgmentDto normalizeConceptNames(InterviewGradingJudgmentDto judgment) {
        List<InterviewConceptJudgmentDto> conceptJudgments = judgment.conceptJudgments().stream()
                .map(this::normalizeConceptName)
                .toList();

        return new InterviewGradingJudgmentDto(
                conceptJudgments,
                judgment.wrongConcepts(),
                judgment.structureLevel(),
                judgment.offTopic(),
                judgment.irrelevantStatementCount(),
                judgment.improvementSuggestion()
        );
    }

    private InterviewConceptJudgmentDto normalizeConceptName(InterviewConceptJudgmentDto conceptJudgment) {
        if (conceptJudgment.name() == null) {
            return conceptJudgment;
        }

        String name = CONCEPT_NAME_PREFIX.matcher(conceptJudgment.name())
                .replaceFirst("")
                .strip();

        return new InterviewConceptJudgmentDto(name, conceptJudgment.evidence(), conceptJudgment.covered());
    }
}
