package com.example.booking.controller;

import com.example.booking.domain.Role;
import com.example.booking.domain.User;
import com.example.booking.support.IntegrationTestBase;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerIT extends IntegrationTestBase {

    private static final String REGISTER = """
            { "email": "Ada@Example.com", "password": "s3cret-pass", "displayName": "Ada" }
            """;

    @Test
    void register_returns201_withAWorkingToken() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(REGISTER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("ada@example.com"))
                .andExpect(jsonPath("$.user.role").value("CUSTOMER"))
                .andReturn().getResponse().getContentAsString();

        String token = JsonPath.read(body, "$.accessToken");
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@example.com"));
    }

    @Test
    void register_neverStoresThePlainPassword() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER))
                .andExpect(status().isCreated());
        User stored = userRepository.findByEmailIgnoreCase("ada@example.com").orElseThrow();
        assertThat(stored.getPassword()).isNotEqualTo("s3cret-pass").startsWith("$2");
    }

    @Test
    void register_returns409_forADuplicateEmail_ignoringCase() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"ADA@example.com\", \"password\": \"another-pass\", \"displayName\": \"Other\" }"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("email already registered"));
    }

    @Test
    void register_returns400_withOneDetailPerInvalidField() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"not-an-email\", \"password\": \"short\", \"displayName\": \"\" }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("validation failed"))
                .andExpect(jsonPath("$.details.length()").value(3));
    }

    @Test
    void register_returns400_forMalformedJson() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("{ not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void register_cannotCreateAnAdmin_evenIfTheBodyAsksForIt() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{ \"email\": \"evil@example.com\", \"password\": \"s3cret-pass\", \"displayName\": \"Evil\", \"role\": \"ADMIN\" }"));
        assertThat(userRepository.findAll()).noneMatch(u -> u.getRole() == Role.ADMIN);
    }

    @Test
    void login_returnsAToken_forCorrectCredentials_ignoringEmailCase() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"ADA@example.com\", \"password\": \"s3cret-pass\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.expiresIn").value(3600));
    }

    @Test
    void login_returns401_forWrongPasswordAndUnknownEmail_withTheSameMessage() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(REGISTER))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"ada@example.com\", \"password\": \"wrong-password\" }"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("invalid email or password"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"email\": \"nobody@example.com\", \"password\": \"whatever-1\" }"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("invalid email or password"));
    }

    @Test
    void protectedEndpoints_return401_withoutATokenOrWithABadOne() throws Exception {
        mvc.perform(get("/api/v1/bookings/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/bookings/me").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/bookings/me").header("Authorization", "Basic abc"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void aValidTokenOfADeletedUserIsRejected() throws Exception {
        User ghost = saveUser("ghost@example.com", Role.CUSTOMER);
        String header = bearer(ghost);
        userRepository.deleteAll();
        mvc.perform(get("/api/v1/users/me").header("Authorization", header))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownPath_returns404_notA500() throws Exception {
        User user = saveUser("u@example.com", Role.CUSTOMER);
        mvc.perform(get("/api/v1/does-not-exist").header("Authorization", bearer(user)))
                .andExpect(status().isNotFound());
    }

    @Test
    void changeRole_isAdminOnly() throws Exception {
        User customer = saveUser("c@example.com", Role.CUSTOMER);
        User staff = saveUser("s@example.com", Role.STAFF);
        User admin = saveUser("a@example.com", Role.ADMIN);

        mvc.perform(patch("/api/v1/users/" + customer.getId() + "/role")
                        .header("Authorization", bearer(staff))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"STAFF\" }"))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/v1/users/" + customer.getId() + "/role")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"STAFF\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF"));
        assertThat(userRepository.findById(customer.getId()).orElseThrow().getRole()).isEqualTo(Role.STAFF);
    }

    @Test
    void changeRole_adminCannotChangeOwnRole_andUnknownUserIs404() throws Exception {
        User admin = saveUser("a@example.com", Role.ADMIN);
        mvc.perform(patch("/api/v1/users/" + admin.getId() + "/role")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"CUSTOMER\" }"))
                .andExpect(status().isConflict());
        mvc.perform(patch("/api/v1/users/999999/role")
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"STAFF\" }"))
                .andExpect(status().isNotFound());
    }
}
