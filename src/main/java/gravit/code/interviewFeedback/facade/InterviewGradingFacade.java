package gravit.code.interviewFeedback.facade;

import gravit.code.global.annotation.Facade;
import gravit.code.interview.domain.InterviewAnswer;
import gravit.code.interview.domain.InterviewInputType;
import gravit.code.interview.domain.InterviewSession;
import gravit.code.interview.service.InterviewAnswerQueryService;
import gravit.code.interview.service.InterviewSessionCommandService;
import gravit.code.interview.service.InterviewSessionQueryService;
import gravit.code.interviewFeedback.dto.internal.InterviewGradedAnswerDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingInputDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingResultDto;
import gravit.code.interviewFeedback.dto.internal.InterviewScoreDto;
import gravit.code.interviewFeedback.dto.internal.InterviewSessionScoreDto;
import gravit.code.interviewFeedback.infrastructure.InterviewGradingMetrics;
import gravit.code.interviewFeedback.policy.InterviewScoringPolicy;
import gravit.code.interviewFeedback.service.InterviewFeedbackCommandService;
import gravit.code.interviewFeedback.service.InterviewGradingService;
import gravit.code.interviewQuestion.domain.InterviewQuestion;
import gravit.code.interviewQuestion.domain.InterviewQuestionConcept;
import gravit.code.interviewQuestion.service.InterviewQuestionQueryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Slf4j
@Facade
@RequiredArgsConstructor
public class InterviewGradingFacade {

    private final InterviewSessionCommandService interviewSessionCommandService;
    private final InterviewSessionQueryService interviewSessionQueryService;
    private final InterviewAnswerQueryService interviewAnswerQueryService;
    private final InterviewQuestionQueryService interviewQuestionQueryService;
    private final InterviewGradingService interviewGradingService;
    private final InterviewFeedbackCommandService interviewFeedbackCommandService;

    private final InterviewScoringPolicy interviewScoringPolicy;
    private final InterviewGradingMetrics interviewGradingMetrics;

    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public void grade(long sessionId) {
        LocalDateTime submittedAt = null;
        try {
            InterviewSession session = interviewSessionQueryService.getGradingSession(sessionId);
            submittedAt = session.getEndedAt();

            List<InterviewAnswer> answers = interviewAnswerQueryService.getAllBySessionId(sessionId);

            Set<Long> questionIds = answers.stream()
                    .map(InterviewAnswer::getQuestionId)
                    .collect(Collectors.toSet());

            Map<Long, InterviewQuestion> questionIdToQuestion = interviewQuestionQueryService.getQuestionIdToQuestion(questionIds);

            Map<Long, List<InterviewQuestionConcept>> questionIdToConcepts = interviewQuestionQueryService.getQuestionIdToConcepts(questionIds);

            List<InterviewGradedAnswerDto> gradedAnswers = gradeAnswers(sessionId, session.getInputType(), answers, questionIdToQuestion, questionIdToConcepts);

            List<InterviewScoreDto> scores = gradedAnswers.stream()
                    .map(InterviewGradedAnswerDto::score)
                    .toList();

            InterviewSessionScoreDto sessionScore = interviewScoringPolicy.aggregate(scores);

            save(sessionId, gradedAnswers, sessionScore);

            recordSessionEnd(submittedAt, interviewGradingMetrics::recordSessionCompleted);
        } catch (RuntimeException e) {
            handleGradingFailure(sessionId, submittedAt, e);
        }
    }

    private List<InterviewGradedAnswerDto> gradeAnswers(
            long sessionId,
            InterviewInputType inputType,
            List<InterviewAnswer> answers,
            Map<Long, InterviewQuestion> questionIdToQuestion,
            Map<Long, List<InterviewQuestionConcept>> questionIdToConcepts
    ) {
        Map<Long, CompletableFuture<InterviewGradingResultDto>> answerIdToJudgment = requestJudgments(sessionId, inputType, answers, questionIdToQuestion, questionIdToConcepts);

        return answers.stream()
                .map(answer -> scoreAnswer(
                        answer,
                        answerIdToJudgment.get(answer.getId()),
                        questionIdToConcepts.getOrDefault(answer.getQuestionId(), List.of())
                ))
                .toList();
    }

    private Map<Long, CompletableFuture<InterviewGradingResultDto>> requestJudgments(
            long sessionId,
            InterviewInputType inputType,
            List<InterviewAnswer> answers,
            Map<Long, InterviewQuestion> questionIdToQuestion,
            Map<Long, List<InterviewQuestionConcept>> questionIdToConcepts
    ) {
        Map<Long, CompletableFuture<InterviewGradingResultDto>> answerIdToJudgment = new HashMap<>();

        for (InterviewAnswer answer : answers) {
            if (!answer.isAnswered()) {
                continue;
            }

            InterviewQuestion question = questionIdToQuestion.get(answer.getQuestionId());
            List<InterviewQuestionConcept> concepts = questionIdToConcepts.getOrDefault(answer.getQuestionId(), List.of());

            answerIdToJudgment.put(
                    answer.getId(),
                    interviewGradingService.judgeAsync(InterviewGradingInputDto.of(sessionId, answer, question, concepts, inputType))
            );
        }

        return answerIdToJudgment;
    }

    private InterviewGradedAnswerDto scoreAnswer(
            InterviewAnswer answer,
            CompletableFuture<InterviewGradingResultDto> judgment,
            List<InterviewQuestionConcept> concepts
    ) {
        if (!answer.isAnswered()) {
            return InterviewGradedAnswerDto.noResponse(answer.getId());
        }

        InterviewGradingResultDto result = awaitJudgment(judgment);

        return InterviewGradedAnswerDto.of(
                answer.getId(),
                interviewScoringPolicy.score(result.judgment(), concepts),
                result.respondedModel()
        );
    }

    private InterviewGradingResultDto awaitJudgment(CompletableFuture<InterviewGradingResultDto> judgment) {
        try {
            return judgment.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }

            throw e;
        }
    }

    private void save(
            long sessionId,
            List<InterviewGradedAnswerDto> gradedAnswers,
            InterviewSessionScoreDto sessionScore
    ) {
        transactionTemplate.executeWithoutResult(status -> {
            interviewFeedbackCommandService.saveAll(gradedAnswers);
            interviewSessionCommandService.completeGrading(
                    sessionId,
                    sessionScore.accuracyScore(),
                    sessionScore.deliveryScore()
            );
        });
    }

    private void recordSessionEnd(
            LocalDateTime submittedAt,
            Consumer<Duration> recorder
    ) {
        if (submittedAt == null) {
            return;
        }

        recorder.accept(elapsedSince(submittedAt));
    }

    private Duration elapsedSince(LocalDateTime submittedAt) {
        return Duration.between(submittedAt, LocalDateTime.now(clock));
    }

    private void handleGradingFailure(
            long sessionId,
            LocalDateTime submittedAt,
            RuntimeException cause
    ) {
        try {
            if (interviewSessionCommandService.failGradingUnlessAbandoned(sessionId)) {
                log.error("면접 채점 실패 - sessionId: {}", sessionId, cause);
                recordSessionEnd(submittedAt, interviewGradingMetrics::recordSessionFailed);
                return;
            }

            log.info("취소된 면접 세션의 채점 종료 - sessionId: {}", sessionId);
            recordSessionEnd(submittedAt, interviewGradingMetrics::recordSessionAbandoned);
        } catch (RuntimeException e) {
            log.error("면접 채점 실패 - sessionId: {}", sessionId, cause);
            log.error("면접 채점 실패 상태 전이 실패 - sessionId: {}", sessionId, e);
        }
    }
}
