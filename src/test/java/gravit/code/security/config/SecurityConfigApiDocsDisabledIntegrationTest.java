package gravit.code.security.config;

import gravit.code.support.TCSpringBootTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static gravit.code.global.exception.domain.CustomErrorCode.TOKEN_EMPTY;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TCSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "springdoc.api-docs.enabled=false",
        "springdoc.swagger-ui.enabled=false"
})
class SecurityConfigApiDocsDisabledIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Nested
    @DisplayName("API 문서를 끈 환경에서 문서 경로를 호출할 때")
    class ApiDocsDisabled {

        @ParameterizedTest
        @ValueSource(strings = {"/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui/index.html", "/swagger-ui.html"})
        void 인증_없이_호출하면_401과_TOKEN_EMPTY를_응답한다(String uri) throws Exception {
            // when & then
            mockMvc.perform(get(uri))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value(TOKEN_EMPTY.getCode()));
        }
    }
}
