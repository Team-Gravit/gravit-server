package gravit.code.auth.facade;

import gravit.code.auth.service.AuthTokenService;
import gravit.code.fcm.service.FcmTokenCommandService;
import gravit.code.global.annotation.Facade;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Facade
@RequiredArgsConstructor
public class AuthTokenFacade {

    private final AuthTokenService authTokenService;
    private final FcmTokenCommandService fcmTokenCommandService;

    public void logout(
            String refreshToken,
            String deviceId
    ) {
        authTokenService.logout(refreshToken);

        if (deviceId == null || deviceId.isBlank()) {
            return;
        }

        authTokenService.findUserId(refreshToken)
                .ifPresent(userId -> deleteFcmToken(userId, deviceId));
    }

    private void deleteFcmToken(
            long userId,
            String deviceId
    ) {
        try {
            fcmTokenCommandService.deleteFcmToken(userId, deviceId);
        } catch (RuntimeException e) {
            log.warn("로그아웃한 기기의 FCM 토큰 삭제 실패 - userId: {}", userId, e);
        }
    }
}
