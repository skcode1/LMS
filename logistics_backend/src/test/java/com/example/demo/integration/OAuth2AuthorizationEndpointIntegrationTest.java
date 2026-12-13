package com.example.demo.integration;

import com.example.demo.security.RedisOAuth2AuthorizationRequestRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OAuth2AuthorizationEndpointIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RedisOAuth2AuthorizationRequestRepository authorizationRequestRepository;

    @Test
    void googleOAuthAuthorizationRedirectsToAccountsGoogleCom() throws Exception {
        MvcResult result = mockMvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().isFound())
                .andReturn();

        String location = result.getResponse().getHeader("Location");
        assertThat(location)
                .isNotBlank()
                .startsWith("https://accounts.google.com/o/oauth2/v2/auth")
                .contains("response_type=code")
                .contains("state=");
    }

    @Test
    void serializationRoundTripWorksWithoutJacksonNoArgConstructorFailure() {
        OAuth2AuthorizationRequest original = OAuth2AuthorizationRequest.authorizationCode()
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .clientId("test-client")
                .redirectUri("http://localhost:8080/login/oauth2/code/google")
                .state("state-token-abc")
                .scope("openid", "profile", "email")
                .build();

        MockHttpServletRequest saveReq = new MockHttpServletRequest();
        MockHttpServletResponse saveRes = new MockHttpServletResponse();
        authorizationRequestRepository.saveAuthorizationRequest(original, saveReq, saveRes);

        MockHttpServletRequest callbackReq = new MockHttpServletRequest();
        callbackReq.setParameter("state", "state-token-abc");
        MockHttpServletResponse callbackRes = new MockHttpServletResponse();

        OAuth2AuthorizationRequest loaded =
                authorizationRequestRepository.loadAuthorizationRequest(callbackReq);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getState()).isEqualTo("state-token-abc");
        assertThat(loaded.getClientId()).isEqualTo("test-client");

        OAuth2AuthorizationRequest removed =
                authorizationRequestRepository.removeAuthorizationRequest(callbackReq, callbackRes);
        assertThat(removed).isNotNull();
        assertThat(removed.getState()).isEqualTo("state-token-abc");

        assertThat(authorizationRequestRepository.loadAuthorizationRequest(callbackReq)).isNull();
    }

    @Test
    void oauthAuthorizationEndpointEnforcesSlidingWindowRateLimit() throws Exception {
        int lastStatus = 0;
        for (int i = 0; i < 25; i++) {
            MvcResult res = mockMvc.perform(get("/oauth2/authorization/google")
                            .with(req -> {
                                req.setRemoteAddr("203.0.113.88");
                                return req;
                            }))
                    .andReturn();
            lastStatus = res.getResponse().getStatus();
            if (lastStatus == 429) {
                break;
            }
        }
        assertThat(lastStatus).isEqualTo(429);
    }
}
