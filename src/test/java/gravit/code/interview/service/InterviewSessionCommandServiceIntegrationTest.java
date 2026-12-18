package gravit.code.interview.service;

import gravit.code.global.exception.domain.RestApiException;
import gravit.code.interview.domain.InterviewAnswer;
import gravit.code.interview.domain.InterviewAnswerStatus;
import gravit.code.interview.domain.InterviewInputType;
import gravit.code.interview.domain.InterviewSession;
import gravit.code.interview.domain.InterviewSessionStatus;
import gravit.code.interview.domain.InterviewTranscriptionStatus;
import gravit.code.interview.dto.event.InterviewCompletedEvent;
import gravit.code.interview.dto.event.InterviewSessionAbandonedEvent;
import gravit.code.interview.dto.internal.InterviewSessionCreateDto;
import gravit.code.interview.dto.request.InterviewAnswerSubmitRequest;
import gravit.code.interview.dto.response.InterviewSessionStatusResponse;
import gravit.code.interview.repository.InterviewAnswerRepository;
import gravit.code.interview.repository.InterviewSessionRepository;
import gravit.code.interviewFeedback.repository.InterviewFeedbackRepository;
import gravit.code.interviewQuestion.domain.InterviewConceptType;
import gravit.code.interviewQuestion.domain.InterviewDifficulty;
import gravit.code.interviewQuestion.domain.InterviewQuestion;
import gravit.code.interviewQuestion.domain.InterviewTopic;
import gravit.code.interviewQuestion.repository.InterviewQuestionConceptRepository;
import gravit.code.interviewQuestion.repository.InterviewQuestionRepository;
import gravit.code.support.StubInterviewGradingClient;
import gravit.code.support.TCSpringBootTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_ANSWER_ALREADY_SUBMITTED;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_ANSWER_NOT_FOUND;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_AUDIO_KEY_INVALID;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_ANSWER_ORDER_INVALID;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_INPUT_TYPE_MISMATCH;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_ABANDONED;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_ACCESS_DENIED;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_ALREADY_SUBMITTED;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_NOT_FOUND;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_NOT_GRADING;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_SESSION_SCORE_INVALID;
import static gravit.code.global.exception.domain.CustomErrorCode.INTERVIEW_TRANSCRIPTION_IN_PROGRESS;
import static gravit.code.interview.fixture.InterviewSessionFixture.답안_요청;
import static gravit.code.interview.fixture.InterviewSessionFixture.미제출_답안;
import static gravit.code.interview.fixture.InterviewSessionFixture.상태_세션;
import static gravit.code.interview.fixture.InterviewSessionFixture.생성_요청_공통CS;
import static gravit.code.interview.fixture.InterviewSessionFixture.음성_답안_요청;
import static gravit.code.interview.fixture.InterviewSessionFixture.제출_요청;
import static gravit.code.interview.fixture.InterviewSessionFixture.진행중_세션;
import static gravit.code.interviewFeedback.fixture.InterviewFeedbackFixture.개념;
import static gravit.code.interviewFeedback.fixture.InterviewFeedbackFixture.문제;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.awaitility.Awaitility.await;

@TCSpringBootTest
class InterviewSessionCommandServiceIntegrationTest {

    private static final long USER_ID = 1L;
    private static final long OTHER_USER_ID = 2L;
    private static final long UNKNOWN_SESSION_ID = 999L;
    private static final long UNIT_ID = 11L;
    private static final int QUESTION_COUNT = 5;
    private static final int ANSWERED_ACCURACY = 14;
    private static final int ANSWERED_DELIVERY = 6;
    private static final int FIRST_GRADING_ATTEMPT = 1;
    private static final String BLANK_CONTENT = "   ";
    private static final String AUDIO_KEY_FORMAT = "interview/%d/%d.m4a";
    private static final String INVALID_AUDIO_KEY = "interview/1/1.m4a";
    private static final Duration GRADING_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration GRADING_SETTLE = Duration.ofMillis(500);
    private static final long LOCK_WAIT_MILLIS = 500L;
    private static final long TIMEOUT_SECONDS = 10L;
    private static final long IN_PROGRESS_ELAPSED_MINUTES = 1L;
    private static final long TRANSCRIPTION_TIMEOUT_MINUTES = 5L;
    private static final String TRANSCRIPT = "변환된 답변";
    private static final List<InterviewTopic> TOPICS = List.of(
            InterviewTopic.DATA_STRUCTURE,
            InterviewTopic.ALGORITHM,
            InterviewTopic.DATABASE,
            InterviewTopic.OPERATING_SYSTEM,
            InterviewTopic.NETWORK
    );

    @Autowired
    private InterviewSessionCommandService interviewSessionCommandService;

    @Autowired
    private InterviewSessionRepository interviewSessionRepository;

    @Autowired
    private InterviewAnswerRepository interviewAnswerRepository;

    @Autowired
    private InterviewQuestionRepository interviewQuestionRepository;

    @Autowired
    private InterviewQuestionConceptRepository interviewQuestionConceptRepository;

    @Autowired
    private InterviewFeedbackRepository interviewFeedbackRepository;

    @Autowired
    private StubInterviewGradingClient stubInterviewGradingClient;

    @Autowired
    private Clock clock;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void resetStub() {
        stubInterviewGradingClient.reset();
    }

    private List<Long> 저장된_문제_5개() {
        List<Long> questionIds = new ArrayList<>();
        for (InterviewTopic topic : TOPICS) {
            InterviewQuestion question = interviewQuestionRepository.save(문제(topic, UNIT_ID));
            interviewQuestionConceptRepository.save(
                    개념(question.getId(), topic.getDisplayName() + " 필수 개념", InterviewConceptType.ESSENTIAL, 1)
            );
            questionIds.add(question.getId());
        }
        return questionIds;
    }

    private String 음성_키(
            long sessionId,
            int displayOrder
    ) {
        return String.format(AUDIO_KEY_FORMAT, sessionId, displayOrder);
    }

    private List<InterviewAnswerSubmitRequest> 음성_제출_요청(long sessionId) {
        List<InterviewAnswerSubmitRequest> requests = new ArrayList<>();
        for (int displayOrder = 1; displayOrder <= QUESTION_COUNT; displayOrder++) {
            requests.add(음성_답안_요청(displayOrder, "답변 " + displayOrder, 음성_키(sessionId, displayOrder)));
        }
        return requests;
    }

    private InterviewSession 준비된_세션(InterviewInputType inputType) {
        InterviewSession session = interviewSessionRepository.save(진행중_세션(USER_ID, inputType));
        interviewAnswerRepository.saveAll(미제출_답안(session.getId(), 저장된_문제_5개()));
        return session;
    }

    private InterviewSession 세션(long sessionId) {
        return interviewSessionRepository.findById(sessionId).orElseThrow();
    }

    private List<InterviewAnswer> 답안들(long sessionId) {
        return interviewAnswerRepository.findAllBySessionIdOrderByDisplayOrderAsc(sessionId);
    }

    private void 대기(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("래치 대기 시간 초과");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private boolean 끝나지_않고_대기_중인지(Future<?> future) throws Exception {
        try {
            future.get(LOCK_WAIT_MILLIS, TimeUnit.MILLISECONDS);
            return false;
        } catch (TimeoutException e) {
            return true;
        }
    }

    private void 변환을_요청해_둔다(InterviewAnswer answer) {
        answer.requestTranscription(
                음성_키(answer.getSessionId(), answer.getDisplayOrder()),
                LocalDateTime.now(clock).minusMinutes(IN_PROGRESS_ELAPSED_MINUTES)
        );
    }

    private void 음성과_변환_결과가_비어_있다(long sessionId) {
        assertThat(답안들(sessionId)).allSatisfy(answer -> {
            assertThat(answer.getAudioKey()).isNull();
            assertThat(answer.getTranscript()).isNull();
            assertThat(answer.getTranscriptionStatus()).isNull();
            assertThat(answer.getTranscriptionRequestedAt()).isNull();
        });
    }

    private void 채점_완료를_기다린다(long sessionId) {
        await().atMost(GRADING_TIMEOUT).untilAsserted(() ->
                assertThat(세션(sessionId).getStatus()).isNotEqualTo(InterviewSessionStatus.GRADING)
        );
    }

    @Nested
    @DisplayName("답안을 제출할 때")
    class Submit {

        @Test
        void 답안을_저장하고_채점_중으로_전이한_뒤_백그라운드_채점이_완료된다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("답변 1", "답변 2", "답변 3", "답변 4", BLANK_CONTENT);
            LocalDateTime now = LocalDateTime.now(clock);

            // when
            InterviewSessionStatusResponse response = interviewSessionCommandService.submit(USER_ID, session.getId(), requests);

            // then
            assertSoftly(softly -> {
                softly.assertThat(response.sessionId()).isEqualTo(session.getId());
                softly.assertThat(response.status()).isEqualTo(InterviewSessionStatus.GRADING);
            });

            채점_완료를_기다린다(session.getId());

            List<InterviewAnswer> answers = 답안들(session.getId());
            InterviewSession graded = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(answers).hasSize(QUESTION_COUNT);
                softly.assertThat(answers.subList(0, 4))
                        .allSatisfy(answer -> {
                            assertThat(answer.getStatus()).isEqualTo(InterviewAnswerStatus.ANSWERED);
                            assertThat(answer.getContent()).isEqualTo("답변 " + answer.getDisplayOrder());
                        });
                softly.assertThat(answers.get(4).getStatus()).isEqualTo(InterviewAnswerStatus.NO_RESPONSE);
                softly.assertThat(answers.get(4).getContent()).isNull();
                softly.assertThat(answers).allSatisfy(answer -> {
                    assertThat(answer.getAnsweredAt()).isEqualTo(now);
                    assertThat(answer.getAudioKey()).isNull();
                });

                softly.assertThat(graded.getStatus()).isEqualTo(InterviewSessionStatus.COMPLETED);
                softly.assertThat(graded.getEndedAt()).isEqualTo(now);
                softly.assertThat(graded.getGradingAttemptCount()).isEqualTo(FIRST_GRADING_ATTEMPT);
                softly.assertThat(graded.getAccuracyScore()).isEqualTo(ANSWERED_ACCURACY * 4);
                softly.assertThat(graded.getDeliveryScore()).isEqualTo(ANSWERED_DELIVERY * 4);

                softly.assertThat(interviewFeedbackRepository.count()).isEqualTo(QUESTION_COUNT);
                softly.assertThat(stubInterviewGradingClient.callCount()).isEqualTo(4);
            });
        }

        @Test
        void 없는_세션이면_예외를_던진다() {
            // given
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, UNKNOWN_SESSION_ID, requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_FOUND);
        }

        @Test
        void 남의_세션이면_예외를_던진다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(OTHER_USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ACCESS_DENIED);
        }

        @ParameterizedTest
        @EnumSource(value = InterviewSessionStatus.class, names = {"GRADING", "GRADING_FAILED", "COMPLETED"})
        void 제출_이후_세션이면_예외를_던진다(InterviewSessionStatus status) {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, status));
            interviewAnswerRepository.saveAll(미제출_답안(session.getId(), 저장된_문제_5개()));
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ALREADY_SUBMITTED);
        }

        @Test
        void 취소된_세션이면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.ABANDONED));
            interviewAnswerRepository.saveAll(미제출_답안(session.getId(), 저장된_문제_5개()));
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ABANDONED);
        }

        @Test
        void 이미_제출된_답안이_있으면_예외를_던지고_아무것도_바뀌지_않는다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            InterviewAnswer submitted = 답안들(session.getId()).get(2);
            ReflectionTestUtils.setField(submitted, "status", InterviewAnswerStatus.ANSWERED);
            interviewAnswerRepository.save(submitted);
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_ANSWER_ALREADY_SUBMITTED);

            InterviewAnswer first = 답안들(session.getId()).get(0);
            assertSoftly(softly -> {
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.IN_PROGRESS);
                softly.assertThat(first.getStatus()).isEqualTo(InterviewAnswerStatus.PENDING);
                softly.assertThat(first.getAnsweredAt()).isNull();
                softly.assertThat(interviewFeedbackRepository.count()).isZero();
                softly.assertThat(stubInterviewGradingClient.callCount()).isZero();
            });
        }

        @Test
        void 문항_번호가_중복되면_예외를_던진다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            List<InterviewAnswerSubmitRequest> requests = List.of(
                    답안_요청(1, "1"), 답안_요청(1, "중복"), 답안_요청(3, "3"), 답안_요청(4, "4"), 답안_요청(5, "5")
            );

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_ANSWER_ORDER_INVALID);
        }

        @Test
        void 텍스트_세션에_음성_키가_있으면_예외를_던진다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            List<InterviewAnswerSubmitRequest> requests = List.of(
                    음성_답안_요청(1, "1", INVALID_AUDIO_KEY), 답안_요청(2, "2"), 답안_요청(3, "3"), 답안_요청(4, "4"), 답안_요청(5, "5")
            );

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_INPUT_TYPE_MISMATCH);
        }

        @Test
        void 세션의_답안이_5건이_아니면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));
            List<Long> questionIds = 저장된_문제_5개().subList(0, 4);
            interviewAnswerRepository.saveAll(미제출_답안(session.getId(), questionIds));
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_ANSWER_NOT_FOUND);
        }

        @Test
        void 음성_세션은_발급_형식의_음성_키를_저장한다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswerSubmitRequest> requests = List.of(
                    음성_답안_요청(1, "1", 음성_키(session.getId(), 1)),
                    음성_답안_요청(2, "2", 음성_키(session.getId(), 2)),
                    음성_답안_요청(3, "3", 음성_키(session.getId(), 3)),
                    음성_답안_요청(4, "4", 음성_키(session.getId(), 4)),
                    음성_답안_요청(5, BLANK_CONTENT, null)
            );

            // when
            interviewSessionCommandService.submit(USER_ID, session.getId(), requests);
            채점_완료를_기다린다(session.getId());

            // then
            List<InterviewAnswer> answers = 답안들(session.getId());
            assertSoftly(softly -> {
                for (int index = 0; index < 4; index++) {
                    softly.assertThat(answers.get(index).getAudioKey())
                            .isEqualTo(음성_키(session.getId(), index + 1));
                }
                softly.assertThat(answers.get(4).getAudioKey()).isNull();
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.COMPLETED);
            });
        }

        @Test
        void 음성_세션에_다른_문항의_음성_키가_오면_예외를_던진다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswerSubmitRequest> requests = List.of(
                    음성_답안_요청(1, "1", 음성_키(session.getId(), 2)),
                    음성_답안_요청(2, "2", 음성_키(session.getId(), 2)),
                    음성_답안_요청(3, "3", 음성_키(session.getId(), 3)),
                    음성_답안_요청(4, "4", 음성_키(session.getId(), 4)),
                    음성_답안_요청(5, BLANK_CONTENT, null)
            );

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_AUDIO_KEY_INVALID);
        }

        @Test
        void 음성_세션에_서버가_발급하지_않은_음성_키가_오면_예외를_던진다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswerSubmitRequest> requests = List.of(
                    음성_답안_요청(1, "1", "not-a-server-issued-key"),
                    음성_답안_요청(2, "2", 음성_키(session.getId(), 2)),
                    음성_답안_요청(3, "3", 음성_키(session.getId(), 3)),
                    음성_답안_요청(4, "4", 음성_키(session.getId(), 4)),
                    음성_답안_요청(5, BLANK_CONTENT, null)
            );

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), requests))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_AUDIO_KEY_INVALID);
        }

        @Test
        void 음성_세션에_변환_중인_답안이_있으면_예외를_던지고_아무것도_바뀌지_않는다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            InterviewAnswer pending = 답안들(session.getId()).get(1);
            pending.requestTranscription(음성_키(session.getId(), pending.getDisplayOrder()), LocalDateTime.now(clock).minusMinutes(IN_PROGRESS_ELAPSED_MINUTES));
            interviewAnswerRepository.save(pending);

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.submit(USER_ID, session.getId(), 음성_제출_요청(session.getId())))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_TRANSCRIPTION_IN_PROGRESS);

            assertSoftly(softly -> {
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.IN_PROGRESS);
                softly.assertThat(답안들(session.getId()))
                        .allSatisfy(answer -> {
                            assertThat(answer.getStatus()).isEqualTo(InterviewAnswerStatus.PENDING);
                            assertThat(answer.getContent()).isNull();
                        });
                softly.assertThat(답안들(session.getId()))
                        .extracting(InterviewAnswer::getAudioKey)
                        .containsExactly(null, 음성_키(session.getId(), pending.getDisplayOrder()), null, null, null);
                softly.assertThat(stubInterviewGradingClient.callCount()).isZero();
            });
        }

        @Test
        void 변환이_끝났거나_요청_후_5분이_지난_답안만_있으면_제출하고_변환_결과는_따로_남긴다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            LocalDateTime now = LocalDateTime.now(clock);
            List<InterviewAnswer> answers = 답안들(session.getId());

            answers.get(0).requestTranscription(음성_키(session.getId(), answers.get(0).getDisplayOrder()), now.minusMinutes(IN_PROGRESS_ELAPSED_MINUTES));
            answers.get(0).completeTranscription(TRANSCRIPT);
            answers.get(1).requestTranscription(음성_키(session.getId(), answers.get(1).getDisplayOrder()), now.minusMinutes(IN_PROGRESS_ELAPSED_MINUTES));
            answers.get(1).failTranscription();
            answers.get(2).requestTranscription(음성_키(session.getId(), answers.get(2).getDisplayOrder()), now.minusMinutes(TRANSCRIPTION_TIMEOUT_MINUTES));
            answers.get(3).requestTranscription(음성_키(session.getId(), answers.get(3).getDisplayOrder()), now.minusMinutes(TRANSCRIPTION_TIMEOUT_MINUTES + 1));
            interviewAnswerRepository.saveAll(answers);

            // when
            InterviewSessionStatusResponse response = interviewSessionCommandService.submit(
                    USER_ID, session.getId(), 음성_제출_요청(session.getId()));
            채점_완료를_기다린다(session.getId());

            // then
            List<InterviewAnswer> submitted = 답안들(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(response.status()).isEqualTo(InterviewSessionStatus.GRADING);
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.COMPLETED);
                softly.assertThat(submitted).allSatisfy(answer -> {
                    assertThat(answer.getStatus()).isEqualTo(InterviewAnswerStatus.ANSWERED);
                    assertThat(answer.getContent()).isEqualTo("답변 " + answer.getDisplayOrder());
                });
                softly.assertThat(submitted)
                        .extracting(InterviewAnswer::getTranscriptionStatus)
                        .containsExactly(
                                InterviewTranscriptionStatus.COMPLETED,
                                InterviewTranscriptionStatus.FAILED,
                                InterviewTranscriptionStatus.PENDING,
                                InterviewTranscriptionStatus.PENDING,
                                null
                        );
                softly.assertThat(submitted.get(0).getTranscript()).isEqualTo(TRANSCRIPT);
            });
        }

        @Test
        void 판정이_실패하면_채점_실패로_전이하고_피드백을_저장하지_않는다() {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            stubInterviewGradingClient.failAlways();
            List<InterviewAnswerSubmitRequest> requests = 제출_요청("1", "2", "3", "4", "5");
            LocalDateTime now = LocalDateTime.now(clock);

            // when
            interviewSessionCommandService.submit(USER_ID, session.getId(), requests);
            채점_완료를_기다린다(session.getId());

            // then
            InterviewSession failed = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(failed.getStatus()).isEqualTo(InterviewSessionStatus.GRADING_FAILED);
                softly.assertThat(failed.getEndedAt()).isEqualTo(now);
                softly.assertThat(failed.getGradingAttemptCount()).isEqualTo(FIRST_GRADING_ATTEMPT);
                softly.assertThat(failed.getAccuracyScore()).isZero();
                softly.assertThat(failed.getDeliveryScore()).isZero();
                softly.assertThat(interviewFeedbackRepository.count()).isZero();
            });
        }
    }

    @Nested
    @DisplayName("채점 완료로 전이할 때")
    class CompleteGrading {

        @Test
        void 점수를_반영하고_완료가_된다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.GRADING));

            // when
            interviewSessionCommandService.completeGrading(session.getId(), 56, 24);

            // then
            InterviewSession completed = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(completed.getStatus()).isEqualTo(InterviewSessionStatus.COMPLETED);
                softly.assertThat(completed.getAccuracyScore()).isEqualTo(56);
                softly.assertThat(completed.getDeliveryScore()).isEqualTo(24);
            });
        }

        @Test
        void 만점을_넘으면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.GRADING));
            int overAccuracy = session.getAccuracyMaxScore() + 1;
            int overDelivery = session.getDeliveryMaxScore() + 1;

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(session.getId(), overAccuracy, 0))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_SCORE_INVALID);
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(session.getId(), 0, overDelivery))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_SCORE_INVALID);
        }

        @Test
        void 채점_중이_아니면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(session.getId(), 0, 0))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_GRADING);
        }

        @Test
        void 없는_세션이면_예외를_던진다() {
            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(UNKNOWN_SESSION_ID, 0, 0))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_FOUND);
        }
    }

    @Nested
    @RecordApplicationEvents
    @DisplayName("채점을 완료하면 보상 이벤트를")
    class PublishReward {

        private InterviewSession 채점중_세션() {
            return interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.GRADING));
        }

        @Test
        void 세션_점수_비율만큼의_보상으로_발행한다(ApplicationEvents events) {
            // given
            InterviewSession session = 채점중_세션();

            // when - round(30 × 80 ÷ 100) = 24
            interviewSessionCommandService.completeGrading(session.getId(), 56, 24);

            // then
            assertThat(events.stream(InterviewCompletedEvent.class))
                    .containsExactly(InterviewCompletedEvent.of(USER_ID, session.getId(), 24));
        }

        @Test
        void 보상이_0이면_발행하지_않는다(ApplicationEvents events) {
            // given
            InterviewSession session = 채점중_세션();

            // when
            interviewSessionCommandService.completeGrading(session.getId(), 0, 0);

            // then
            assertThat(events.stream(InterviewCompletedEvent.class)).isEmpty();
        }

        @Test
        void 반올림해_0이_되는_점수여도_발행하지_않는다(ApplicationEvents events) {
            // given
            InterviewSession session = 채점중_세션();

            // when - round(30 × 1 ÷ 100) = 0
            interviewSessionCommandService.completeGrading(session.getId(), 1, 0);

            // then
            assertThat(events.stream(InterviewCompletedEvent.class)).isEmpty();
        }

        @Test
        void 같은_사용자가_세션을_여러_번_완료하면_세션마다_발행한다(ApplicationEvents events) {
            // given
            InterviewSession first = 채점중_세션();
            InterviewSession second = 채점중_세션();

            // when
            interviewSessionCommandService.completeGrading(first.getId(), 70, 30);
            interviewSessionCommandService.completeGrading(second.getId(), 70, 30);

            // then
            assertThat(events.stream(InterviewCompletedEvent.class))
                    .containsExactly(
                            InterviewCompletedEvent.of(USER_ID, first.getId(), 30),
                            InterviewCompletedEvent.of(USER_ID, second.getId(), 30)
                    );
        }

        @Test
        void 점수가_만점을_넘어_실패하면_발행하지_않는다(ApplicationEvents events) {
            // given
            InterviewSession session = 채점중_세션();
            int overAccuracy = session.getAccuracyMaxScore() + 1;

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(session.getId(), overAccuracy, 0))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_SCORE_INVALID);
            assertThat(events.stream(InterviewCompletedEvent.class)).isEmpty();
        }

        @Test
        void 채점_중이_아니면_발행하지_않는다(ApplicationEvents events) {
            // given
            InterviewSession session = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.completeGrading(session.getId(), 56, 24))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_GRADING);
            assertThat(events.stream(InterviewCompletedEvent.class)).isEmpty();
        }
    }

    @Nested
    @DisplayName("채점 실패로 전이할 때")
    class FailGrading {

        @Test
        void 채점_실패가_된다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.GRADING));

            // when
            boolean failed = interviewSessionCommandService.failGradingUnlessAbandoned(session.getId());

            // then
            assertSoftly(softly -> {
                softly.assertThat(failed).isTrue();
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.GRADING_FAILED);
            });
        }

        @Test
        void 취소된_세션이면_상태를_바꾸지_않고_false를_반환한다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.ABANDONED));

            // when
            boolean failed = interviewSessionCommandService.failGradingUnlessAbandoned(session.getId());

            // then
            assertSoftly(softly -> {
                softly.assertThat(failed).isFalse();
                softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
            });
        }

        @Test
        void 채점_중이_아니면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.COMPLETED));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.failGradingUnlessAbandoned(session.getId()))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_GRADING);
        }
    }

    @Nested
    @RecordApplicationEvents
    @DisplayName("세션을 중단할 때")
    class Abandon {

        @Test
        void 음성_세션이면_답안의_음성_키와_변환_결과를_비우고_정리_이벤트를_발행한다(ApplicationEvents events) {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswer> answers = 답안들(session.getId());
            변환을_요청해_둔다(answers.get(0));
            answers.get(0).completeTranscription(TRANSCRIPT);
            변환을_요청해_둔다(answers.get(1));
            interviewAnswerRepository.saveAll(answers);

            // when
            interviewSessionCommandService.abandon(USER_ID, session.getId());

            // then
            음성과_변환_결과가_비어_있다(session.getId());
            assertThat(events.stream(InterviewSessionAbandonedEvent.class))
                    .containsExactly(InterviewSessionAbandonedEvent.from(List.of(session.getId())));
        }

        @Test
        void 채점_중인_음성_세션이면_제출한_답안의_음성_키와_변환_결과를_비우고_정리_이벤트를_발행한다(ApplicationEvents events) {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswer> answers = 답안들(session.getId());
            answers.forEach(answer -> {
                변환을_요청해_둔다(answer);
                answer.completeTranscription(TRANSCRIPT);
                answer.submit(TRANSCRIPT, 음성_키(session.getId(), answer.getDisplayOrder()), LocalDateTime.now(clock));
            });
            interviewAnswerRepository.saveAll(answers);
            ReflectionTestUtils.setField(session, "status", InterviewSessionStatus.GRADING);
            interviewSessionRepository.save(session);

            // when
            InterviewSessionStatusResponse response = interviewSessionCommandService.abandon(USER_ID, session.getId());

            // then
            assertThat(response.status()).isEqualTo(InterviewSessionStatus.ABANDONED);
            음성과_변환_결과가_비어_있다(session.getId());
            assertThat(events.stream(InterviewSessionAbandonedEvent.class))
                    .containsExactly(InterviewSessionAbandonedEvent.from(List.of(session.getId())));
        }

        @Test
        void 텍스트_세션이면_정리_이벤트를_발행하지_않는다(ApplicationEvents events) {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);

            // when
            interviewSessionCommandService.abandon(USER_ID, session.getId());

            // then
            assertThat(events.stream(InterviewSessionAbandonedEvent.class)).isEmpty();
        }

        @Test
        void 진행_중인_세션을_취소로_바꾸고_종료_시각을_남긴다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.IN_PROGRESS));

            // when
            InterviewSessionStatusResponse response = interviewSessionCommandService.abandon(USER_ID, session.getId());

            // then
            InterviewSession abandoned = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(response.sessionId()).isEqualTo(session.getId());
                softly.assertThat(response.status()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(abandoned.getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(abandoned.getEndedAt()).isEqualTo(LocalDateTime.now(clock));
                softly.assertThat(abandoned.getGradingAttemptCount()).isZero();
            });
        }

        @Test
        void 없는_세션이면_예외를_던진다() {
            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.abandon(USER_ID, UNKNOWN_SESSION_ID))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_NOT_FOUND);
        }

        @Test
        void 남의_세션이면_예외를_던진다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.IN_PROGRESS));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.abandon(OTHER_USER_ID, session.getId()))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ACCESS_DENIED);
        }

        @Test
        void 채점_중인_세션을_취소로_바꾸고_종료_시각을_남긴다() {
            // given
            InterviewSession grading = 상태_세션(USER_ID, InterviewSessionStatus.GRADING);
            ReflectionTestUtils.setField(grading, "gradingAttemptCount", FIRST_GRADING_ATTEMPT);
            ReflectionTestUtils.setField(grading, "endedAt", LocalDateTime.now(clock).minusMinutes(IN_PROGRESS_ELAPSED_MINUTES));
            InterviewSession session = interviewSessionRepository.save(grading);

            // when
            InterviewSessionStatusResponse response = interviewSessionCommandService.abandon(USER_ID, session.getId());

            // then
            InterviewSession abandoned = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(response.sessionId()).isEqualTo(session.getId());
                softly.assertThat(response.status()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(abandoned.getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(abandoned.getEndedAt()).isEqualTo(LocalDateTime.now(clock));
                softly.assertThat(abandoned.getGradingAttemptCount()).isEqualTo(FIRST_GRADING_ATTEMPT);
            });
        }

        @ParameterizedTest
        @EnumSource(value = InterviewSessionStatus.class, names = {"COMPLETED", "GRADING_FAILED"})
        void 채점이_끝난_세션이면_예외를_던지고_상태와_종료_시각이_그대로다(InterviewSessionStatus status) {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, status));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.abandon(USER_ID, session.getId()))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ALREADY_SUBMITTED);

            InterviewSession unchanged = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(unchanged.getStatus()).isEqualTo(status);
                softly.assertThat(unchanged.getEndedAt()).isNull();
            });
        }

        @Test
        void 이미_취소된_세션이면_예외를_던지고_종료_시각이_그대로다() {
            // given
            InterviewSession session = interviewSessionRepository.save(상태_세션(USER_ID, InterviewSessionStatus.ABANDONED));

            // when & then
            assertThatThrownBy(() -> interviewSessionCommandService.abandon(USER_ID, session.getId()))
                    .isInstanceOf(RestApiException.class)
                    .extracting(e -> ((RestApiException) e).getErrorCode())
                    .isEqualTo(INTERVIEW_SESSION_ABANDONED);

            InterviewSession unchanged = 세션(session.getId());
            assertSoftly(softly -> {
                softly.assertThat(unchanged.getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(unchanged.getEndedAt()).isNull();
            });
        }
    }

    @Nested
    @DisplayName("취소와 제출이 겹칠 때")
    class AbandonSubmitRace {

        @Test
        void 취소가_먼저_잠그면_제출이_중단된_세션_예외로_거부된다() throws Exception {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            CountDownLatch abandonLocked = new CountDownLatch(1);
            CountDownLatch abandonReleased = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(2);

            try {
                Future<?> abandon = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                    interviewSessionCommandService.abandon(USER_ID, session.getId());
                    abandonLocked.countDown();
                    대기(abandonReleased);
                }));
                대기(abandonLocked);

                // when
                Future<?> submit = executor.submit(() -> interviewSessionCommandService.submit(
                        USER_ID,
                        session.getId(),
                        제출_요청("답변 1", "답변 2", "답변 3", "답변 4", "답변 5")
                ));
                boolean waitedForAbandon = 끝나지_않고_대기_중인지(submit);

                abandonReleased.countDown();
                abandon.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

                // then
                assertThat(waitedForAbandon).isTrue();
                assertThatThrownBy(() -> submit.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                        .hasCauseInstanceOf(RestApiException.class)
                        .extracting(e -> ((RestApiException) e.getCause()).getErrorCode())
                        .isEqualTo(INTERVIEW_SESSION_ABANDONED);
                assertSoftly(softly -> {
                    softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                    softly.assertThat(답안들(session.getId()))
                            .allSatisfy(answer -> assertThat(answer.getStatus()).isEqualTo(InterviewAnswerStatus.PENDING));
                    softly.assertThat(stubInterviewGradingClient.callCount()).isZero();
                });
            } finally {
                abandonReleased.countDown();
                executor.shutdownNow();
            }
        }

        @Test
        void 제출이_먼저_잠그면_취소는_채점_중_세션을_취소한다() throws Exception {
            // given
            InterviewSession session = 준비된_세션(InterviewInputType.TEXT);
            CountDownLatch submitLocked = new CountDownLatch(1);
            CountDownLatch submitReleased = new CountDownLatch(1);
            CountDownLatch gradingReleased = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(2);
            stubInterviewGradingClient.respondWith(input -> {
                대기(gradingReleased);
                return StubInterviewGradingClient.perfectJudgment(input);
            });

            try {
                Future<?> submit = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                    interviewSessionCommandService.submit(
                            USER_ID,
                            session.getId(),
                            제출_요청("답변 1", "답변 2", "답변 3", "답변 4", "답변 5")
                    );
                    submitLocked.countDown();
                    대기(submitReleased);
                }));
                대기(submitLocked);

                // when
                Future<InterviewSessionStatusResponse> abandon = executor.submit(
                        () -> interviewSessionCommandService.abandon(USER_ID, session.getId())
                );
                boolean waitedForSubmit = 끝나지_않고_대기_중인지(abandon);

                submitReleased.countDown();
                submit.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                InterviewSessionStatusResponse response = abandon.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                gradingReleased.countDown();

                // then
                assertSoftly(softly -> {
                    softly.assertThat(waitedForSubmit).isTrue();
                    softly.assertThat(response.status()).isEqualTo(InterviewSessionStatus.ABANDONED);
                });
                await().during(GRADING_SETTLE).atMost(GRADING_TIMEOUT).untilAsserted(() -> assertSoftly(softly -> {
                    softly.assertThat(세션(session.getId()).getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                    softly.assertThat(interviewFeedbackRepository.count()).isZero();
                    softly.assertThat(stubInterviewGradingClient.callCount()).isLessThanOrEqualTo(QUESTION_COUNT);
                }));
            } finally {
                submitReleased.countDown();
                gradingReleased.countDown();
                executor.shutdownNow();
            }
        }
    }

    @Nested
    @RecordApplicationEvents
    @DisplayName("세션을 생성할 때")
    class Create {

        private InterviewSessionCreateDto 생성_명령() {
            return InterviewSessionCreateDto.of(
                    생성_요청_공통CS(InterviewDifficulty.NORMAL, TOPICS.toArray(InterviewTopic[]::new)),
                    Set.copyOf(TOPICS),
                    저장된_문제_5개()
            );
        }

        private long 진행_중_세션_수(long userId) {
            return interviewSessionRepository.countByUserIdAndStatus(userId, InterviewSessionStatus.IN_PROGRESS);
        }

        @Test
        void 같은_사용자의_진행_중_세션을_취소하고_새_세션을_만든다() {
            // given
            InterviewSession previous = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));

            // when
            long sessionId = interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            InterviewSession abandoned = 세션(previous.getId());
            assertSoftly(softly -> {
                softly.assertThat(abandoned.getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(abandoned.getEndedAt()).isEqualTo(LocalDateTime.now(clock));
                softly.assertThat(세션(sessionId).getStatus()).isEqualTo(InterviewSessionStatus.IN_PROGRESS);
                softly.assertThat(진행_중_세션_수(USER_ID)).isEqualTo(1L);
            });
        }

        @Test
        void 진행_중_세션이_여러_개면_모두_취소한다() {
            // given
            InterviewSession first = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));
            InterviewSession second = interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.VOICE));

            // when
            interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            assertSoftly(softly -> {
                softly.assertThat(세션(first.getId()).getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(세션(second.getId()).getStatus()).isEqualTo(InterviewSessionStatus.ABANDONED);
                softly.assertThat(진행_중_세션_수(USER_ID)).isEqualTo(1L);
            });
        }

        @Test
        void 취소한_음성_세션만_답안의_음성과_변환_결과를_비우고_정리_이벤트를_발행한다(ApplicationEvents events) {
            // given
            interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));
            InterviewSession voiceSession = 준비된_세션(InterviewInputType.VOICE);
            List<InterviewAnswer> answers = 답안들(voiceSession.getId());
            변환을_요청해_둔다(answers.get(0));
            answers.get(0).completeTranscription(TRANSCRIPT);
            interviewAnswerRepository.saveAll(answers);

            // when
            interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            음성과_변환_결과가_비어_있다(voiceSession.getId());
            assertThat(events.stream(InterviewSessionAbandonedEvent.class))
                    .containsExactly(InterviewSessionAbandonedEvent.from(List.of(voiceSession.getId())));
        }

        @Test
        void 취소할_음성_세션이_없으면_정리_이벤트를_발행하지_않는다(ApplicationEvents events) {
            // given
            interviewSessionRepository.save(진행중_세션(USER_ID, InterviewInputType.TEXT));

            // when
            interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            assertThat(events.stream(InterviewSessionAbandonedEvent.class)).isEmpty();
        }

        @Test
        void 다른_사용자의_진행_중_세션은_그대로다() {
            // given
            InterviewSession others = interviewSessionRepository.save(진행중_세션(OTHER_USER_ID, InterviewInputType.TEXT));

            // when
            interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            InterviewSession unchanged = 세션(others.getId());
            assertSoftly(softly -> {
                softly.assertThat(unchanged.getStatus()).isEqualTo(InterviewSessionStatus.IN_PROGRESS);
                softly.assertThat(unchanged.getEndedAt()).isNull();
            });
        }

        @ParameterizedTest
        @EnumSource(value = InterviewSessionStatus.class, names = {"GRADING", "GRADING_FAILED", "COMPLETED", "ABANDONED"})
        void 진행_중이_아닌_세션은_바뀌지_않는다(InterviewSessionStatus status) {
            // given
            InterviewSession previous = interviewSessionRepository.save(상태_세션(USER_ID, status));

            // when
            interviewSessionCommandService.create(USER_ID, 생성_명령());

            // then
            InterviewSession unchanged = 세션(previous.getId());
            assertSoftly(softly -> {
                softly.assertThat(unchanged.getStatus()).isEqualTo(status);
                softly.assertThat(unchanged.getEndedAt()).isNull();
            });
        }
    }

}
