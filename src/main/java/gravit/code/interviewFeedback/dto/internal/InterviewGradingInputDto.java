package gravit.code.interviewFeedback.dto.internal;

import gravit.code.interview.domain.InterviewAnswer;
import gravit.code.interview.domain.InterviewInputType;
import gravit.code.interviewQuestion.domain.InterviewQuestion;
import gravit.code.interviewQuestion.domain.InterviewQuestionConcept;

import java.util.List;

public record InterviewGradingInputDto(

        long sessionId,

        long answerId,

        int displayOrder,

        String questionContent,

        String modelAnswer,

        List<InterviewGradingConceptDto> concepts,

        String answerContent,

        InterviewInputType inputType
) {
    public static InterviewGradingInputDto of(
            long sessionId,
            InterviewAnswer answer,
            InterviewQuestion question,
            List<InterviewQuestionConcept> concepts,
            InterviewInputType inputType
    ) {
        List<InterviewGradingConceptDto> inputConcepts = concepts.stream()
                .map(concept -> new InterviewGradingConceptDto(concept.getName(), concept.getType()))
                .toList();

        return new InterviewGradingInputDto(
                sessionId,
                answer.getId(),
                answer.getDisplayOrder(),
                question.getContent(),
                question.getModelAnswer(),
                inputConcepts,
                answer.getContent(),
                inputType
        );
    }
}
