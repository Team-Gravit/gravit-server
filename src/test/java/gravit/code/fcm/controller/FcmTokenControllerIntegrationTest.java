package gravit.code.fcm.controller;

import gravit.code.auth.service.AuthTokenProvider;
import gravit.code.support.TCSpringBootTest;
import gravit.code.user.domain.User;
import gravit.code.user.fixture.UserFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static gravit.code.global.exception.domain.CustomErrorCode.INVALID_PARAMS;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TCSpringBootTest
@AutoConfigureMockMvc
class FcmTokenControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthTokenProvider authTokenProvider;

    @Autowired
    private UserFixture userFixture;

    @Nested
    @DisplayName("FCM 토큰을 등록할 때")
    class RegisterFcmToken {

        @Test
        void 지원하지_않는_플랫폼이면_400을_돌려준다() throws Exception {
            // given
            User user = userFixture.일반_유저(1);
            String accessToken = authTokenProvider.generateAccessToken(user).token();

            // when & then
            mockMvc.perform(post("/api/v1/fcm-tokens")
                            .header(AUTHORIZATION, "Bearer " + accessToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"deviceId": "device-1", "fcmToken": "token-1", "platform": "WEB"}
                                    """))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value(INVALID_PARAMS.getCode()));
        }
    }
}
