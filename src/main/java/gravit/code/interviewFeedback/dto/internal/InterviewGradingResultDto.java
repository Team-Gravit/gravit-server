package gravit.code.interviewFeedback.dto.internal;

import lombok.AccessLevel;
import lombok.Builder;

@Builder(access = AccessLevel.PRIVATE)
public record InterviewGradingResultDto(

        InterviewGradingJudgmentDto judgment,

        String respondedModel
) {
    public static InterviewGradingResultDto of(
            InterviewGradingJudgmentDto judgment,
            String respondedModel
    ) {
        return InterviewGradingResultDto.builder()
                .judgment(judgment)
                .respondedModel(respondedModel)
                .build();
    }
}
