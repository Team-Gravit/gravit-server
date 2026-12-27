package gravit.code.fcm.service;

import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.SendResponse;
import gravit.code.fcm.dto.internal.PushMessageDto;
import gravit.code.support.TCSpringBootTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@TCSpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class FcmServiceIntegrationTest {

    @Autowired
    private FcmService fcmService;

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
    }
}
