package kz.narxoz.carrental.handler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import kz.narxoz.carrental.config.Application;
import kz.narxoz.carrental.config.IssuedToken;
import kz.narxoz.carrental.config.SecurityConfig;
import kz.narxoz.carrental.config.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@ContextConfiguration(classes = Application.class)
@Import({SecurityConfig.class, CorrelationFilter.class})
class AuthControllerTest {

    private static final String LOGIN = "/api/v1/auth/login";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private AuthenticationManager authenticationManager;
    @MockitoBean
    private TokenService tokens;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static String body(String user, String password) {
        return "{\"username\":\"%s\",\"password\":\"%s\"}".formatted(user, password);
    }

    @Test
    void goodLoginIs200WithABearerToken() throws Exception {
        var checked = UsernamePasswordAuthenticationToken.authenticated(
                "agent", null, AuthorityUtils.createAuthorityList("ROLE_AGENT"));
        when(authenticationManager.authenticate(any())).thenReturn(checked);
        when(tokens.issue(checked)).thenReturn(new IssuedToken("t.o.k", 900));
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body("agent", "agent-dev")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("t.o.k"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void badCredentialsAreOneAnonymous401() throws Exception {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("x"));
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body("agent", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("bad username or password"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void blankUsernameIs400() throws Exception {
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body(" ", "agent-dev")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("username must not be blank"));
        verifyNoInteractions(authenticationManager);
    }

    @Test
    void blankPasswordIs400() throws Exception {
        mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON).content(body("agent", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("password must not be blank"));
        verifyNoInteractions(authenticationManager);
    }
}
