package gravit.code.interview.dto.event;

import lombok.AccessLevel;
import lombok.Builder;

import java.time.LocalDateTime;

@Builder(access = AccessLevel.PRIVATE)
public record InterviewSubmittedEvent(
        long sessionId,
        LocalDateTime submittedAt
) {

    public static InterviewSubmittedEvent of(
            long sessionId,
            LocalDateTime submittedAt
    ) {
        return InterviewSubmittedEvent.builder()
                .sessionId(sessionId)
                .submittedAt(submittedAt)
                .build();
    }
}
