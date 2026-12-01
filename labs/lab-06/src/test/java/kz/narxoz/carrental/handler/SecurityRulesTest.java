package kz.narxoz.carrental.handler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import kz.narxoz.carrental.config.Application;
import kz.narxoz.carrental.config.RentalQueryService;
import kz.narxoz.carrental.config.RentalRegistrationService;
import kz.narxoz.carrental.config.RentalStatusService;
import kz.narxoz.carrental.config.SecurityConfig;
import kz.narxoz.carrental.domain.Rental;
import kz.narxoz.carrental.domain.RentalStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Locks the rows of the README rules table. The security filters are on: no addFilters = false. */
@WebMvcTest({RentalController.class, MeController.class})
@ContextConfiguration(classes = Application.class)
@Import({SecurityConfig.class, CorrelationFilter.class})
class SecurityRulesTest {

    private static final String BASE = "/api/v1/rental-requests";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private RentalRegistrationService registration;
    @MockitoBean
    private RentalQueryService query;
    @MockitoBean
    private RentalStatusService statusService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor agent() {
        return jwt().jwt(j -> j.subject("agent")).authorities(new SimpleGrantedAuthority("ROLE_AGENT"));
    }

    private static RequestPostProcessor manager() {
        return jwt().jwt(j -> j.subject("manager")).authorities(new SimpleGrantedAuthority("ROLE_MANAGER"));
    }

    @Test
    void readWithoutTokenIs401AndServiceIsNotCalled() throws Exception {
        mvc.perform(get(BASE + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        verifyNoInteractions(query);
    }

    @Test
    void createWithoutTokenIs401() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"RR-1\",\"title\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(registration);
    }

    @Test
    void correlationIdIsEchoedOn401() throws Exception {
        mvc.perform(get(BASE + "/" + UUID.randomUUID()).header("X-Correlation-Id", "abc-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.correlationId").value("abc-401"));
    }

    @Test
    void agentOnLockedVerbIs403AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/approve").with(agent()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        verifyNoInteractions(statusService);
    }

    @Test
    void correlationIdIsEchoedOn403() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/approve").with(agent())
                        .header("X-Correlation-Id", "abc-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.correlationId").value("abc-403"));
    }

    @Test
    void lockedVerbWithoutTokenIs401() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/approve"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(statusService);
    }

    @Test
    void managerOnLockedVerbSucceedsAndTheActorIsTheTokenName() throws Exception {
        UUID id = UUID.randomUUID();
        when(statusService.approve(id, "manager"))
                .thenReturn(new Rental(id, "RR-1", RentalStatus.APPROVED, "Toyota Camry"));
        mvc.perform(post(BASE + "/" + id + "/approve").with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actor\":\"someone-else\",\"role\":\"MANAGER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        verify(statusService).approve(id, "manager");
    }

    @Test
    void agentMayReadWithAToken() throws Exception {
        UUID id = UUID.randomUUID();
        when(query.get(id)).thenReturn(new Rental(id, "RR-1", RentalStatus.REQUESTED, "Toyota Camry"));
        mvc.perform(get(BASE + "/" + id).with(agent()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        verify(query).get(id);
    }

    @Test
    void meReturnsTheNameFromTheToken() throws Exception {
        mvc.perform(get("/api/me").with(agent()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("agent"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_AGENT"));
    }

    @Test
    void meWithoutTokenIs401() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void unknownUrlIsDenied() throws Exception {
        mvc.perform(get("/something-else")).andExpect(status().isUnauthorized());
        mvc.perform(get("/something-else").with(manager())).andExpect(status().isForbidden());
    }

    @Test
    void healthIsNotBlockedByTheChain() throws Exception {
        // the actuator is not part of the web slice, so there is no handler: 404, not 401/403.
        // The real 200 on /actuator/health without a token is locked in ActuatorTest.
        mvc.perform(get("/actuator/health")).andExpect(status().isNotFound());
    }

    @Test
    void springdocIsNotBlockedByTheChain() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isNotFound());
    }

    @Test
    void forgedTokenIsRejectedBeforeTheController() throws Exception {
        when(jwtDecoder.decode(any()))
                .thenThrow(new org.springframework.security.oauth2.jwt.BadJwtException("bad signature"));
        mvc.perform(get(BASE + "/" + UUID.randomUUID()).header("Authorization", "Bearer a.b.c"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));
        verifyNoInteractions(query);
    }
}
