package kz.narxoz.carrental.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import kz.narxoz.carrental.config.Application;
import kz.narxoz.carrental.config.TokenService;
import kz.narxoz.carrental.persistence.RentalJpa;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(classes = Application.class)
@AutoConfigureMockMvc
class RentalApiIntegrationTest {

    private static final String BASE = "/api/v1/rental-requests";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private RentalJpa rentals;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TokenService tokens;

    private String customer() {
        return "Bearer " + tokens.issue("user", List.of("USER")).value();
    }

    private String manager() {
        return "Bearer " + tokens.issue("manager", List.of("MANAGER")).value();
    }

    @BeforeEach
    void cleanDatabase() {
        jdbc.execute("DELETE FROM rental_request");
    }

    private static String json(String key, String title) {
        return "{\"businessKey\":\"%s\",\"title\":\"%s\"}".formatted(key, title);
    }

    @Test
    void createThenReadByLocation() throws Exception {
        MvcResult created = mvc.perform(post(BASE).header("Authorization", manager()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("RR-301", "Toyota Camry, 3 days")))
                .andExpect(status().isCreated())
                .andReturn();
        String location = created.getResponse().getHeader("Location");
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.businessKey").value("RR-301"))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
        assertEquals(1, rentals.count("RR-301"));
    }

    @Test
    void secondPostOfSameKeyIs409AndCountStaysOne() throws Exception {
        mvc.perform(post(BASE).header("Authorization", manager()).contentType(MediaType.APPLICATION_JSON).content(json("RR-302", "First")))
                .andExpect(status().isCreated());
        mvc.perform(post(BASE).header("Authorization", manager()).contentType(MediaType.APPLICATION_JSON).content(json("RR-302", "Second")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
        assertEquals(1, rentals.count("RR-302"));
    }

    @Test
    void unknownUuidIs404() throws Exception {
        mvc.perform(get(BASE + "/" + UUID.randomUUID()).header("Authorization", manager()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void blankTitleLeavesNoRow() throws Exception {
        mvc.perform(post(BASE).header("Authorization", manager()).contentType(MediaType.APPLICATION_JSON).content(json("RR-303", " ")))
                .andExpect(status().isBadRequest());
        assertEquals(0, rentals.count("RR-303"));
    }

    @Test
    void anonymousCreateIs401AndLeavesNoRow() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON).content(json("RR-304", "No token")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));
        assertEquals(0, rentals.count("RR-304"));
    }

    private String createRequest(String key) throws Exception {
        MvcResult created = mvc.perform(post(BASE).header("Authorization", manager())
                        .contentType(MediaType.APPLICATION_JSON).content(json(key, "Toyota Camry")))
                .andExpect(status().isCreated())
                .andReturn();
        return created.getResponse().getHeader("Location");
    }

    @Test
    void customerCannotApproveAndTheRowStaysRequested() throws Exception {
        String location = createRequest("RR-305");
        mvc.perform(post(location + "/approve").header("Authorization", customer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
    }

    @Test
    void managerApprovesOnceThenPolicySaysNo() throws Exception {
        String location = createRequest("RR-306");
        mvc.perform(post(location + "/approve").header("Authorization", manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(post(location + "/approve").header("Authorization", manager()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void successResponseCarriesTheCorrelationId() throws Exception {
        mvc.perform(post(BASE).header("Authorization", manager()).header("X-Correlation-Id", "car-201")
                        .contentType(MediaType.APPLICATION_JSON).content(json("RR-308", "Toyota Camry")))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Correlation-Id", "car-201"));
    }

    @Test
    void approveStaysSuccessWhenTheDownstreamIsDown() throws Exception {
        // nothing listens on the dev downstream port in this test: the notifier fails after commit,
        // the row keeps APPROVED and the caller still gets 200 (README, "Downstream")
        String location = createRequest("RR-309");
        mvc.perform(post(location + "/approve").header("Authorization", manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void approveWithoutTokenIs401() throws Exception {
        String location = createRequest("RR-307");
        mvc.perform(post(location + "/approve"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get(location).header("Authorization", manager()))
                .andExpect(jsonPath("$.status").value("REQUESTED"));
    }

    @Test
    void approveUnknownIdIs404ForManager() throws Exception {
        mvc.perform(post(BASE + "/" + UUID.randomUUID() + "/approve").header("Authorization", manager()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void openApiListsStatuses() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests/{id}'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests/{id}/approve'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests/{id}/approve'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/rental-requests/{id}/approve'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['401']").exists());
    }
}
