package gravit.code.interviewFeedback.infrastructure;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
@RequiredArgsConstructor
public class InterviewGradingMetrics {

    public static final String JUDGMENT_METRIC = "interview.grading.judgment";
    public static final String SESSION_METRIC = "interview.grading.session";
    public static final String TAG_MODEL = "model";
    public static final String TAG_OUTCOME = "outcome";
    public static final String TAG_RESULT = "result";
    public static final String NO_MODEL = "none";
    public static final String SUCCESS = "SUCCESS";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
    public static final String ABANDONED = "ABANDONED";
    private static final Duration JUDGMENT_MAX_EXPECTED = Duration.ofMinutes(3);
    private static final Duration SESSION_MAX_EXPECTED = Duration.ofMinutes(10);
    private static final Duration SESSION_SLO = Duration.ofMinutes(2);

    private final MeterRegistry meterRegistry;

    public Timer.Sample startJudgment() {
        return Timer.start(meterRegistry);
    }

    public void recordJudgmentSuccess(
            Timer.Sample sample,
            String respondedModel
    ) {
        sample.stop(judgmentTimer(respondedModel, SUCCESS));
    }

    public void recordJudgmentFormatError(
            Timer.Sample sample,
            String respondedModel
    ) {
        sample.stop(judgmentTimer(respondedModel, InterviewGradingFailureType.FORMAT.name()));
    }

    public void recordJudgmentFailure(
            Timer.Sample sample,
            InterviewGradingFailureType failureType
    ) {
        sample.stop(judgmentTimer(null, failureType.name()));
    }

    private Timer judgmentTimer(
            String model,
            String outcome
    ) {
        return Timer.builder(JUDGMENT_METRIC)
                .tag(TAG_MODEL, model == null ? NO_MODEL : model)
                .tag(TAG_OUTCOME, outcome)
                .publishPercentileHistogram()
                .maximumExpectedValue(JUDGMENT_MAX_EXPECTED)
                .register(meterRegistry);
    }

    public void recordSessionCompleted(Duration elapsed) {
        sessionTimer(COMPLETED).record(elapsed);
    }

    public void recordSessionFailed(Duration elapsed) {
        sessionTimer(FAILED).record(elapsed);
    }

    public void recordSessionAbandoned(Duration elapsed) {
        sessionTimer(ABANDONED).record(elapsed);
    }

    private Timer sessionTimer(String result) {
        return Timer.builder(SESSION_METRIC)
                .tag(TAG_RESULT, result)
                .publishPercentileHistogram()
                .serviceLevelObjectives(SESSION_SLO)
                .maximumExpectedValue(SESSION_MAX_EXPECTED)
                .register(meterRegistry);
    }
}
