package gravit.code.auth.facade;

import gravit.code.auth.domain.LoginClient;
import gravit.code.auth.service.AuthTokenProvider;
import gravit.code.fcm.service.FcmTokenCommandService;
import gravit.code.support.TCSpringBootTest;
import gravit.code.user.domain.User;
import gravit.code.user.fixture.UserFixture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@TCSpringBootTest
class AuthTokenFacadeIntegrationTest {

    @Autowired
    private AuthTokenFacade authTokenFacade;

    @Autowired
    private AuthTokenProvider authTokenProvider;

    @Autowired
    private UserFixture userFixture;

    @MockitoBean
    private FcmTokenCommandService fcmTokenCommandService;

    @Nested
    @DisplayName("로그아웃할 때")
    class Logout {

        @Test
        void 푸시_토큰_삭제에_실패해도_로그아웃은_성공한다() {
            // given
            User user = userFixture.일반_유저(1);
            String refreshToken = authTokenProvider.generateRefreshToken(user, LoginClient.IOS).token();
            doThrow(new DataAccessResourceFailureException("DB 장애"))
                    .when(fcmTokenCommandService).deleteFcmToken(user.getId(), "device-1");

            // when
            authTokenFacade.logout(refreshToken, "device-1");

            // then
            verify(fcmTokenCommandService).deleteFcmToken(user.getId(), "device-1");
            assertThat(authTokenProvider.isValidRefreshToken(refreshToken)).isFalse();
        }
    }
}
