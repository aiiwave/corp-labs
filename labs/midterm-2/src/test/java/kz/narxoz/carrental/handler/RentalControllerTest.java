package kz.narxoz.carrental.handler;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import kz.narxoz.carrental.config.Application;
import kz.narxoz.carrental.config.RentalQueryService;
import kz.narxoz.carrental.config.RentalRegistrationService;
import kz.narxoz.carrental.config.RentalStatusService;
import kz.narxoz.carrental.config.SecurityConfig;
import kz.narxoz.carrental.domain.DuplicateRental;
import kz.narxoz.carrental.domain.RentalId;
import kz.narxoz.carrental.domain.RentalNotFound;
import kz.narxoz.carrental.domain.RentalStatus;
import kz.narxoz.carrental.domain.RentalView;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@WebMvcTest(RentalController.class)
@ContextConfiguration(classes = Application.class)
@Import({SecurityConfig.class, CorrelationFilter.class})
class RentalControllerTest {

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

    private static RequestPostProcessor manager() {
        return jwt().jwt(j -> j.subject("manager")).authorities(new SimpleGrantedAuthority("ROLE_MANAGER"));
    }

    private static RequestPostProcessor customer() {
        return jwt().jwt(j -> j.subject("user")).authorities(new SimpleGrantedAuthority("ROLE_USER"));
    }

    private static String json(String key, String title) {
        return "{\"businessKey\":\"%s\",\"title\":\"%s\"}".formatted(key, title);
    }

    private static RentalView view(UUID id, String key, RentalStatus status, String customer) {
        return new RentalView(id, key, status, "Toyota Camry", customer, null);
    }

    @Test
    void validBodyIs201WithLocationAndTheCallerAsCustomer() throws Exception {
        when(registration.registerFor(any(RentalId.class), eq("RR-101"), eq("Toyota Camry, 3 days"), eq("manager")))
                .thenReturn("RR-101");
        MvcResult result = mvc.perform(post(BASE).with(manager()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("RR-101", "Toyota Camry, 3 days")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.businessKey").value("RR-101"))
                .andExpect(jsonPath("$.status").value("REQUESTED"))
                .andExpect(jsonPath("$.customer").value("manager"))
                .andReturn();
        String id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        assertTrue(result.getResponse().getHeader("Location").endsWith(BASE + "/" + id));
    }

    @Test
    void aCustomerWithoutABusinessKeyGetsTheGeneratedOne() throws Exception {
        when(registration.registerFor(any(RentalId.class), isNull(), eq("Kia Rio"), eq("user")))
                .thenReturn("RR-1001");
        mvc.perform(post(BASE).with(customer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Kia Rio\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.businessKey").value("RR-1001"))
                .andExpect(jsonPath("$.customer").value("user"));
    }

    @Test
    void title121CharsIs400() throws Exception {
        mvc.perform(post(BASE).with(manager()).contentType(MediaType.APPLICATION_JSON)
                        .content(json("RR-102", "x".repeat(121))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("title size must be between 0 and 120"));
        verifyNoInteractions(registration);
    }

    @Test
    void blankTitleIs400AndServiceIsNotCalled() throws Exception {
        mvc.perform(post(BASE).with(manager()).contentType(MediaType.APPLICATION_JSON).content(json("RR-101", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("title must not be blank"));
        verifyNoInteractions(registration);
    }

    @Test
    void bodyThatIsNotJsonIs400() throws Exception {
        mvc.perform(post(BASE).with(manager()).contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("body must be JSON"));
    }

    @Test
    void wrongContentTypeIs415() throws Exception {
        mvc.perform(post(BASE).with(manager()).contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED"));
    }

    @Test
    void duplicateBusinessKeyIs409() throws Exception {
        doThrow(new DuplicateRental("RR-101")).when(registration)
                .registerFor(any(RentalId.class), eq("RR-101"), any(), any());
        mvc.perform(post(BASE).with(manager()).contentType(MediaType.APPLICATION_JSON).content(json("RR-101", "Again")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));
    }

    @Test
    void aCustomerListsWithStaffFalseAndStaffWithStaffTrue() throws Exception {
        UUID id = UUID.randomUUID();
        when(query.list("user", false)).thenReturn(List.of(view(id, "RR-1", RentalStatus.REQUESTED, "user")));
        when(query.list("manager", true)).thenReturn(List.of(
                view(id, "RR-1", RentalStatus.REQUESTED, "user"),
                view(UUID.randomUUID(), "RR-2", RentalStatus.APPROVED, "someone")));
        mvc.perform(get(BASE).with(customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].customer").value("user"));
        mvc.perform(get(BASE).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void getReturns200() throws Exception {
        UUID id = UUID.randomUUID();
        when(query.getFor(id, "manager", true)).thenReturn(view(id, "RR-101", RentalStatus.APPROVED, "user"));
        mvc.perform(get(BASE + "/" + id).with(manager()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void somebodyElsesRequestIs404ForACustomer() throws Exception {
        UUID id = UUID.randomUUID();
        when(query.getFor(id, "user", false)).thenThrow(new RentalNotFound(id.toString()));
        mvc.perform(get(BASE + "/" + id).with(customer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        verify(query).getFor(id, "user", false);
    }

    @Test
    void businessKeyInPathIs400NotUuid() throws Exception {
        mvc.perform(get(BASE + "/RR-101").with(manager()).header("X-Correlation-Id", "abc-123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("id must be a UUID"))
                .andExpect(jsonPath("$.correlationId").value("abc-123"));
    }

    @Test
    void unmappedBugIs500WithoutDetails() throws Exception {
        UUID id = UUID.randomUUID();
        when(query.getFor(id, "manager", true)).thenThrow(new IllegalStateException("secret internals"));
        mvc.perform(get(BASE + "/" + id).with(manager()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.message").value("unexpected error"));
    }
}
