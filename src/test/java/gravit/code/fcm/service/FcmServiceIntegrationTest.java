package gravit.code.fcm.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.SendResponse;
import gravit.code.fcm.dto.internal.PushMessageDto;
import gravit.code.fcm.domain.FcmToken;
import gravit.code.fcm.domain.Platform;
import gravit.code.fcm.repository.FcmTokenRepository;
import gravit.code.support.TCSpringBootTest;
import gravit.code.user.fixture.UserFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@TCSpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class FcmServiceIntegrationTest {

    @Autowired
    private FcmService fcmService;

    @MockitoSpyBean
    private FcmTokenRepository fcmTokenRepository;

    @Autowired
    private UserFixture userFixture;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @MockitoBean
    private FirebaseMessaging firebaseMessaging;

    @Nested
    @DisplayName("푸시를 발송할 때")
    class SendNotifications {

        @Test
        @SuppressWarnings("unchecked")
        void iOS_기본_알림음을_담아_발송한다() throws FirebaseMessagingException {
            // given
            BatchResponse response = mock(BatchResponse.class);
            when(firebaseMessaging.sendEach(anyList())).thenReturn(response);

            // when
            fcmService.sendNotifications(List.of(PushMessageDto.of(List.of("token-1"), "제목", null)));

            // then
            ArgumentCaptor<List<Message>> captor = ArgumentCaptor.forClass(List.class);
            verify(firebaseMessaging).sendEach(captor.capture());
            Object apnsConfig = ReflectionTestUtils.getField(captor.getValue().get(0), "apnsConfig");
            Map<String, Object> payload = (Map<String, Object>) ReflectionTestUtils.getField(apnsConfig, "payload");
            assertThat((Map<String, Object>) payload.get("aps")).containsEntry("sound", "default");
        }

        @Test
        void 일부가_실패하면_실패_사유를_로그로_남긴다(CapturedOutput output) throws FirebaseMessagingException {
            // given
            FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
            when(exception.getMessagingErrorCode()).thenReturn(MessagingErrorCode.SENDER_ID_MISMATCH);
            SendResponse failed = mock(SendResponse.class);
            when(failed.isSuccessful()).thenReturn(false);
            when(failed.getException()).thenReturn(exception);
            BatchResponse response = mock(BatchResponse.class);
            when(response.getFailureCount()).thenReturn(1);
            when(response.getResponses()).thenReturn(List.of(failed));
            when(firebaseMessaging.sendEach(anyList())).thenReturn(response);

            // when
            fcmService.sendNotifications(List.of(PushMessageDto.of(List.of("token-1"), "제목", null)));

            // then
            assertThat(output).contains("SENDER_ID_MISMATCH=1");
        }

        @Test
        void 등록_해제된_토큰만_삭제하고_다른_사유로_실패한_토큰은_남긴다() throws FirebaseMessagingException {
            // given
            long userId = userFixture.일반_유저(1).getId();
            fcmTokenRepository.save(FcmToken.create(userId, "device-1", "success-token", Platform.IOS));
            fcmTokenRepository.save(FcmToken.create(userId, "device-2", "unregistered-token", Platform.IOS));
            fcmTokenRepository.save(FcmToken.create(userId, "device-3", "mismatch-token", Platform.ANDROID));

            SendResponse success = mock(SendResponse.class);
            when(success.isSuccessful()).thenReturn(true);
            SendResponse unregistered = 실패_응답(MessagingErrorCode.UNREGISTERED);
            SendResponse mismatch = 실패_응답(MessagingErrorCode.SENDER_ID_MISMATCH);
            BatchResponse response = mock(BatchResponse.class);
            when(response.getFailureCount()).thenReturn(2);
            when(response.getResponses()).thenReturn(List.of(success, unregistered, mismatch));
            when(firebaseMessaging.sendEach(anyList())).thenReturn(response);

            // when
            fcmService.sendNotifications(List.of(
                    PushMessageDto.of(List.of("success-token", "unregistered-token"), "제목", null),
                    PushMessageDto.of(List.of("mismatch-token"), "제목", null)
            ));

            // then
            assertThat(fcmTokenRepository.findAll()).extracting(FcmToken::getToken)
                    .containsExactlyInAnyOrder("success-token", "mismatch-token");
        }

        @Test
        void 여러_배치로_나눠_보내도_등록_해제된_토큰만_삭제한다() throws FirebaseMessagingException {
            // given
            long userId = userFixture.일반_유저(1).getId();
            fcmTokenRepository.save(FcmToken.create(userId, "device-first", "token-0", Platform.IOS));
            fcmTokenRepository.save(FcmToken.create(userId, "device-last", "token-500", Platform.IOS));
            BatchResponse firstBatch = mock(BatchResponse.class);
            BatchResponse secondBatch = 등록_해제_응답();
            when(firebaseMessaging.sendEach(anyList())).thenReturn(firstBatch, secondBatch);

            // when
            fcmService.sendNotifications(List.of(PushMessageDto.of(토큰_501개(), "제목", null)));

            // then
            assertThat(fcmTokenRepository.findAll()).extracting(FcmToken::getToken).containsExactly("token-0");
        }

        @Test
        void 무효_토큰_삭제에_실패해도_다음_배치를_보내고_호출자의_트랜잭션을_유지한다() throws FirebaseMessagingException {
            // given
            long userId = userFixture.일반_유저(1).getId();
            BatchResponse firstBatch = 등록_해제_응답();
            BatchResponse secondBatch = mock(BatchResponse.class);
            when(firebaseMessaging.sendEach(anyList())).thenReturn(firstBatch, secondBatch);
            doThrow(new DataAccessResourceFailureException("DB 장애"))
                    .when(fcmTokenRepository).deleteByTokenIn(anyList());

            // when
            transactionTemplate.executeWithoutResult(status -> {
                fcmTokenRepository.save(FcmToken.create(userId, "device-1", "caller-token", Platform.IOS));
                fcmService.sendNotifications(List.of(PushMessageDto.of(토큰_501개(), "제목", null)));
            });

            // then
            verify(firebaseMessaging, times(2)).sendEach(anyList());
            assertThat(fcmTokenRepository.findByDeviceId("device-1")).isPresent();
        }

        private List<String> 토큰_501개() {
            return IntStream.rangeClosed(0, 500)
                    .mapToObj(index -> "token-" + index)
                    .toList();
        }

        private BatchResponse 등록_해제_응답() {
            SendResponse unregistered = 실패_응답(MessagingErrorCode.UNREGISTERED);
            BatchResponse response = mock(BatchResponse.class);
            when(response.getFailureCount()).thenReturn(1);
            when(response.getResponses()).thenReturn(List.of(unregistered));
            return response;
        }

        private SendResponse 실패_응답(MessagingErrorCode errorCode) {
            FirebaseMessagingException exception = mock(FirebaseMessagingException.class);
            when(exception.getMessagingErrorCode()).thenReturn(errorCode);
            SendResponse response = mock(SendResponse.class);
            when(response.isSuccessful()).thenReturn(false);
            when(response.getException()).thenReturn(exception);
            return response;
        }
    }
}
