package gravit.code.interviewFeedback.dto.internal;

import lombok.AccessLevel;
import lombok.Builder;

@Builder(access = AccessLevel.PRIVATE)
public record InterviewGradedAnswerDto(

        long answerId,

        InterviewScoreDto score,

        String gradingModel
) {
    public static InterviewGradedAnswerDto of(
            long answerId,
            InterviewScoreDto score,
            String gradingModel
    ) {
        return InterviewGradedAnswerDto.builder()
                .answerId(answerId)
                .score(score)
                .gradingModel(gradingModel)
                .build();
    }

    public static InterviewGradedAnswerDto noResponse(long answerId) {
        return InterviewGradedAnswerDto.builder()
                .answerId(answerId)
                .score(InterviewScoreDto.noResponse())
                .gradingModel(null)
                .build();
    }
}
