package gravit.code.fcm.service;

import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.BatchResponse;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.SendResponse;
import gravit.code.fcm.dto.internal.PushMessageDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Log4j2
@Service
@RequiredArgsConstructor
public class FcmService {

    private static final int BATCH_SIZE = 500;
    private static final String APNS_DEFAULT_SOUND = "default";

    private final FcmTokenCommandService fcmTokenCommandService;

    private final FirebaseMessaging firebaseMessaging;

    public void sendNotifications(List<PushMessageDto> messages) {
        List<String> tokens = messages.stream()
                .flatMap(message -> message.tokens().stream())
                .toList();

        List<Message> fcmMessages = messages.stream()
                .flatMap(message -> message.tokens().stream()
                        .map(token -> toMessage(token, message.title(), message.body(), message.data())))
                .toList();

        if (fcmMessages.isEmpty()) {
            return;
        }

        for (int start = 0; start < fcmMessages.size(); start += BATCH_SIZE) {
            int end = Math.min(start + BATCH_SIZE, fcmMessages.size());
            sendBatch(tokens.subList(start, end), fcmMessages.subList(start, end));
        }
    }

    private Message toMessage(
            String token,
            String title,
            String body,
            Map<String, String> data
    ) {
        Notification.Builder notification = Notification.builder();

        if (title != null && !title.isBlank()) {
            notification.setTitle(title);
        }

        if (body != null && !body.isBlank()) {
            notification.setBody(body);
        }

        Message.Builder message = Message.builder()
                .setToken(token)
                .setNotification(notification.build())
                .setApnsConfig(ApnsConfig.builder()
                        .setAps(Aps.builder().setSound(APNS_DEFAULT_SOUND).build())
                        .build());

        if (data != null && !data.isEmpty()) {
            message.putAllData(data);
        }

        return message.build();
    }

    private void sendBatch(
            List<String> tokens,
            List<Message> batch
    ) {
        try {
            BatchResponse response = firebaseMessaging.sendEach(batch);
            if (response.getFailureCount() > 0) {
                log.warn("FCM 부분 실패 (성공 {}건 / 실패 {}건, 사유 {})",
                        response.getSuccessCount(), response.getFailureCount(), countFailureReasons(response));
                deleteUnregisteredTokens(tokens, response.getResponses());
            }
        } catch (FirebaseMessagingException e) {
            log.error("FCM 푸시 발송 실패 (배치 {}건)", batch.size(), e);
        }
    }

    private Map<String, Long> countFailureReasons(BatchResponse response) {
        return response.getResponses().stream()
                .filter(sendResponse -> !sendResponse.isSuccessful())
                .map(SendResponse::getException)
                .collect(Collectors.groupingBy(this::toFailureReason, Collectors.counting()));
    }

    private String toFailureReason(FirebaseMessagingException exception) {
        return exception.getMessagingErrorCode() != null
                ? exception.getMessagingErrorCode().name()
                : String.valueOf(exception.getErrorCode());
    }

    private void deleteUnregisteredTokens(
            List<String> tokens,
            List<SendResponse> responses
    ) {
        List<String> unregisteredTokens = IntStream.range(0, responses.size())
                .filter(index -> isUnregistered(responses.get(index)))
                .mapToObj(tokens::get)
                .toList();

        if (unregisteredTokens.isEmpty()) {
            return;
        }

        try {
            int deletedCount = fcmTokenCommandService.deleteUnregisteredTokens(unregisteredTokens);
            log.info("무효 FCM 토큰 {}건 삭제", deletedCount);
        } catch (RuntimeException e) {
            log.warn("무효 FCM 토큰 삭제 실패 ({}건)", unregisteredTokens.size(), e);
        }
    }

    private boolean isUnregistered(SendResponse response) {
        return !response.isSuccessful()
                && response.getException().getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED;
    }
}
