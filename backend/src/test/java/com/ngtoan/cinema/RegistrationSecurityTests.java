package com.ngtoan.cinema;

import com.ngtoan.cinema.application.registration.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import java.time.Instant;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE) @ActiveProfiles("local")
class RegistrationSecurityTests {
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry) { SqlServerIntegrationSupport.isolatedDatabase(registry); }
    @Autowired MockMvc mvc;
    @MockitoBean RegistrationService service;
    @Test void onlyRequiredPublicPostsBypassCsrfAndOtherApisStayProtected() throws Exception {
        when(service.send(any(),any(),any(),any(),any(),any(),anyString())).thenReturn(new RegistrationService.Sent(UUID.randomUUID(),Instant.now(),Instant.now(),Instant.now()));
        mvc.perform(post("/api/auth/registration/otp").contentType("application/json").content("{\"email\":\"a@example.test\"}"))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/private")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/private").contentType("application/json").content("{}" )).andExpect(status().isForbidden());
        mvc.perform(get("/api/auth/registration/otp")).andExpect(status().isUnauthorized());
    }
    @Test void corsAllowsConfiguredOriginOnlyAndExposesRetryAfter() throws Exception {
        mvc.perform(options("/api/auth/registration/otp").header("Origin","http://localhost:5173").header("Access-Control-Request-Method","POST").header("Access-Control-Request-Headers","Content-Type"))
            .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin","http://localhost:5173"))
            .andExpect(header().string("Access-Control-Allow-Credentials","true"));
        mvc.perform(options("/api/auth/registration/otp").header("Origin","https://hostile.example").header("Access-Control-Request-Method","POST"))
            .andExpect(status().isForbidden());
    }
    @Test void forwardingHeadersAreNotTrustedAndErrorsAreSafe() throws Exception {
        when(service.send(any(),any(),any(),any(),any(),any(),anyString())).thenThrow(new RegistrationException("RATE_LIMIT","Chờ",429,60,java.util.Map.of()));
        mvc.perform(post("/api/auth/registration/otp").header("X-Forwarded-For","203.0.113.22").contentType("application/json").content("{\"email\":\"a@example.test\"}"))
            .andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","60")).andExpect(jsonPath("$.code").value("RATE_LIMIT"));
        verify(service).send(null,"a@example.test",null,null,null,null,"127.0.0.1");
        mvc.perform(post("/api/auth/register").contentType("application/json").content("{\"dateOfBirth\":\"2026-02-31\",\"password\":\"private\"}"))
            .andExpect(status().isBadRequest()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private"))));
    }
    @Test void clientAdminFieldsCannotReachUseCaseAndNoJwtIsReturned() throws Exception {
        when(service.register(any(),any(),any(),any(),any(),any(),any())).thenReturn(new RegistrationService.Registered(1L,"An","a@example.test"));
        mvc.perform(post("/api/auth/register").contentType("application/json").content("{\"fullName\":\"An\",\"email\":\"a@example.test\",\"dateOfBirth\":\"2000-01-01\",\"password\":\"private1password\",\"confirmPassword\":\"private1password\",\"verificationToken\":\"proof\",\"role\":\"ADMIN\",\"status\":\"LOCKED\",\"emailVerified\":false}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.accountId").value(1))
            .andExpect(jsonPath("$.role").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist()).andExpect(jsonPath("$.accessToken").doesNotExist());
        verify(service).register("An","a@example.test",null,java.time.LocalDate.of(2000,1,1),"private1password","private1password","proof");
    }
}
