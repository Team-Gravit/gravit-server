package gravit.code.auth.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

public record LogoutRequest(

        @Schema(
                description = "리프레시 토큰. refreshToken 쿠키가 있으면 생략 가능",
                example = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.signature"
        )
        String refreshToken,

        @Schema(
                description = "FCM 토큰을 등록할 때 보낸 디바이스 식별자. 보내면 이 기기의 푸시 토큰도 삭제",
                example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
        )
        String deviceId
) {
}
