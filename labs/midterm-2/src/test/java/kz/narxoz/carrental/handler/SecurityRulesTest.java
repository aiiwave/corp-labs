package kz.narxoz.carrental.handler;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import kz.narxoz.carrental.config.Application;
import kz.narxoz.carrental.config.RentalQueryService;
import kz.narxoz.carrental.config.RentalRegistrationService;
import kz.narxoz.carrental.config.RentalStatusService;
import kz.narxoz.carrental.config.SecurityConfig;
import kz.narxoz.carrental.config.UserService;
import kz.narxoz.carrental.domain.AccountStatus;
import kz.narxoz.carrental.domain.AppUser;
import kz.narxoz.carrental.domain.Rental;
import kz.narxoz.carrental.domain.RentalStatus;
import kz.narxoz.carrental.domain.Role;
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

/** One test per row of the README rules table. The security filters are on. */
@WebMvcTest({RentalController.class, MeController.class, UserController.class})
@ContextConfiguration(classes = Application.class)
@Import({SecurityConfig.class, CorrelationFilter.class})
class SecurityRulesTest {

    private static final String BASE = "/api/v1/rental-requests";
    private static final String USERS = "/api/v1/users";
    private static final String CREATE = "{\"title\":\"Toyota Camry\"}";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private RentalRegistrationService registration;
    @MockitoBean
    private RentalQueryService query;
    @MockitoBean
    private RentalStatusService statusService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor as(String name, String role) {
        return jwt().jwt(j -> j.subject(name)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static RequestPostProcessor customer() {
        return as("user", "USER");
    }

    private static RequestPostProcessor manager() {
        return as("manager", "MANAGER");
    }

    private static RequestPostProcessor admin() {
        return as("admin", "ADMIN");
    }

    private static AppUser someone(Role role) {
        return new AppUser(UUID.randomUUID(), "someone", "s@x.kz", "Some One", null, role,
                AccountStatus.ACTIVE, null);
    }

    // ---- no token: 401 everywhere that is not open

    @Test
    void noTokenIs401OnApiAndServicesAreNotCalled() throws Exception {
        mvc.perform(get(BASE)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(USERS)).andExpect(status().isUnauthorized());
        mvc.perform(get(USERS + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(registration, query, userService);
    }

    @Test
    void correlationIdIsEchoedOn401() throws Exception {
        mvc.perform(get(BASE).header("X-Correlation-Id", "abc-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.correlationId").value("abc-401"));
    }

    // ---- the locked action: approve

    @Test
    void onlyAManagerMayApprove() throws Exception {
        String url = BASE + "/" + UUID.randomUUID() + "/approve";
        for (RequestPostProcessor who : List.of(customer(), admin())) {
            mvc.perform(post(url).with(who))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                    .andExpect(jsonPath("$.message").value("not allowed for your role"));
        }
        mvc.perform(post(url)).andExpect(status().isUnauthorized());
        verifyNoInteractions(statusService);
    }

    @Test
    void managerApprovesAndTheActorIsTheTokenName() throws Exception {
        UUID id = UUID.randomUUID();
        when(statusService.approve(id, "manager"))
                .thenReturn(new Rental(id, "RR-1", RentalStatus.APPROVED, "Toyota Camry"));
        mvc.perform(post(BASE + "/" + id + "/approve").with(manager())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actor\":\"someone-else\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        verify(statusService).approve(id, "manager");
    }

    // ---- rental requests

    @Test
    void adminOnlyReadsRentalRequests() throws Exception {
        mvc.perform(get(BASE).with(admin())).andExpect(status().isOk());
        mvc.perform(post(BASE).with(admin()).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                .andExpect(status().isForbidden());
        verifyNoInteractions(registration);
    }

    @Test
    void customerAndManagerMayCreate() throws Exception {
        for (RequestPostProcessor who : List.of(customer(), manager())) {
            mvc.perform(post(BASE).with(who).contentType(MediaType.APPLICATION_JSON).content(CREATE))
                    .andExpect(status().isCreated());
        }
    }

    // ---- users and access

    @Test
    void userListIsForManagerAndAdminOnly() throws Exception {
        when(userService.list()).thenReturn(List.of(someone(Role.USER)));
        mvc.perform(get(USERS).with(manager())).andExpect(status().isOk());
        mvc.perform(get(USERS).with(admin())).andExpect(status().isOk());
        mvc.perform(get(USERS).with(customer())).andExpect(status().isForbidden());
    }

    @Test
    void everyRoleReadsItsOwnProfile() throws Exception {
        when(userService.profile("user")).thenReturn(someone(Role.USER));
        mvc.perform(get(USERS + "/me").with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void onlyAManagerGrantsRolesAndBlocks() throws Exception {
        UUID id = UUID.randomUUID();
        String role = "{\"role\":\"MANAGER\"}";
        String block = "{\"status\":\"BLOCKED\"}";
        for (RequestPostProcessor who : List.of(customer(), admin())) {
            mvc.perform(patch(USERS + "/" + id + "/role").with(who).contentType(MediaType.APPLICATION_JSON)
                            .content(role))
                    .andExpect(status().isForbidden());
            mvc.perform(patch(USERS + "/" + id + "/status").with(who).contentType(MediaType.APPLICATION_JSON)
                            .content(block))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(userService);
        when(userService.changeRole("manager", id, Role.MANAGER)).thenReturn(someone(Role.MANAGER));
        mvc.perform(patch(USERS + "/" + id + "/role").with(manager()).contentType(MediaType.APPLICATION_JSON)
                        .content(role))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    // ---- everything else

    @Test
    void me() throws Exception {
        mvc.perform(get("/api/me").with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("user"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_USER"));
    }

    @Test
    void unknownUrlIsDenied() throws Exception {
        mvc.perform(get("/something-else")).andExpect(status().isUnauthorized());
        mvc.perform(get("/something-else").with(manager())).andExpect(status().isForbidden());
    }

    @Test
    void forgedTokenIsRejectedBeforeTheController() throws Exception {
        when(jwtDecoder.decode(org.mockito.ArgumentMatchers.any()))
                .thenThrow(new org.springframework.security.oauth2.jwt.BadJwtException("bad signature"));
        mvc.perform(get(BASE).header("Authorization", "Bearer a.b.c"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(query);
    }
}
