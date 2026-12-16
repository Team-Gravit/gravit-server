package gravit.code.interviewFeedback.infrastructure;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Getter
@RequiredArgsConstructor
public enum InterviewGradingFailureType {

    FORMAT(true),
    RATE_LIMIT(true),
    SERVER_ERROR(true),
    TIMEOUT(true),
    CONNECTION(true),
    CLIENT_ERROR(false),
    UNKNOWN(false);

    private static final Pattern HTTP_STATUS = Pattern.compile("^HTTP (\\d{3})");
    private static final int TOO_MANY_REQUESTS = 429;
    private static final int SERVER_ERROR_MIN = 500;
    private static final int CLIENT_ERROR_MIN = 400;

    private final boolean retryable;

    public static InterviewGradingFailureType from(RuntimeException e) {
        if (e instanceof ResourceAccessException) {
            return hasTimeoutCause(e) ? TIMEOUT : CONNECTION;
        }

        return statusCode(e)
                .map(InterviewGradingFailureType::fromStatusCode)
                .orElse(UNKNOWN);
    }

    public static Optional<Integer> statusCode(RuntimeException e) {
        if (!(e instanceof TransientAiException) && !(e instanceof NonTransientAiException)) {
            return Optional.empty();
        }

        if (e.getMessage() == null) {
            return Optional.empty();
        }

        Matcher matcher = HTTP_STATUS.matcher(e.getMessage());

        return matcher.find() ? Optional.of(Integer.parseInt(matcher.group(1))) : Optional.empty();
    }

    private static InterviewGradingFailureType fromStatusCode(int statusCode) {
        if (statusCode == TOO_MANY_REQUESTS) {
            return RATE_LIMIT;
        }

        if (statusCode >= SERVER_ERROR_MIN) {
            return SERVER_ERROR;
        }

        if (statusCode >= CLIENT_ERROR_MIN) {
            return CLIENT_ERROR;
        }

        return UNKNOWN;
    }

    private static boolean hasTimeoutCause(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return true;
            }
        }

        return false;
    }
}
