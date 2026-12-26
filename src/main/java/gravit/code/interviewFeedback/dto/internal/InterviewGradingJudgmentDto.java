package gravit.code.interviewFeedback.dto.internal;

import com.fasterxml.jackson.annotation.JsonClassDescription;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import gravit.code.interviewFeedback.domain.InterviewStructureLevel;

import java.util.List;

@JsonClassDescription("면접 답변 하나에 대한 판정 결과")
@JsonPropertyOrder({
        "conceptJudgments",
        "wrongConcepts",
        "structureLevel",
        "offTopic",
        "irrelevantStatementCount",
        "improvementSuggestion"
})
public record InterviewGradingJudgmentDto(

        @JsonProperty(required = true)
        @JsonPropertyDescription("핵심 개념 목록의 개념마다 하나씩, 목록 순서대로. 하나도 빠뜨리지 않는다")
        List<InterviewConceptJudgmentDto> conceptJudgments,

        @JsonProperty(required = true)
        @JsonPropertyDescription("사실과 명백히 다르게 말한 답변 원문 구간을 수정 없이 인용한 목록. 없으면 빈 배열")
        List<String> wrongConcepts,

        @JsonProperty(required = true)
        @JsonPropertyDescription("답변 구성. CONCLUSION_FIRST: 결론을 먼저 말한 뒤 부연 / CONCLUSION_REACHED: 부연이 앞서지만 결론 도달 / UNCLEAR: 결론이 없거나 나열식")
        InterviewStructureLevel structureLevel,

        @JsonProperty(required = true)
        @JsonPropertyDescription("답변 전체가 질문과 다른 주제를 다루면 true. 일부 군더더기는 이탈이 아니다")
        boolean offTopic,

        @JsonProperty(required = true)
        @JsonPropertyDescription("질문과 무관하거나 불필요하게 반복한 문장 수. 없으면 0")
        int irrelevantStatementCount,

        @JsonProperty(required = true)
        @JsonPropertyDescription("개선 제안 Markdown 문자열. 형식은 시스템 지시 6번을 따르고 줄바꿈은 \\n으로 쓴다")
        String improvementSuggestion
) {
}
