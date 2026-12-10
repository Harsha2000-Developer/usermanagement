package com.ecommerce.usermanagement.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ecommerce.usermanagement.exception.ConflictException;
import com.ecommerce.usermanagement.exception.NotFoundException;
import com.ecommerce.usermanagement.model.User;
import com.ecommerce.usermanagement.security.SecurityConfig;
import com.ecommerce.usermanagement.security.SecurityErrorHandler;
import com.ecommerce.usermanagement.service.UserService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, SecurityErrorHandler.class})
class UserControllerTest {

    private static final UUID SELF = UUID.fromString("2f1c3e5a-1d2b-4c3d-8e9f-0a1b2c3d4e5f");
    private static final UUID OTHER = UUID.fromString("9a8b7c6d-5e4f-4a3b-9c2d-1e0f9a8b7c6d");
    private static final String BODY = """
            {"name":"Ada","email":"ada@example.test"}""";

    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void rejectsRequestsWithoutToken() throws Exception {
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void registersCallerProfileUsingTokenSubject() throws Exception {
        when(userService.registerUser(SELF, "Ada", "ada@example.test")).thenReturn(user(SELF));

        mvc.perform(json(post("/api/v1/users"), BODY).with(customer(SELF)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/users/" + SELF))
                .andExpect(jsonPath("$.id").value(SELF.toString()))
                .andExpect(jsonPath("$.email").value("ada@example.test"));
    }

    @Test
    void rejectsTokenWhoseSubjectIsNotAUserId() throws Exception {
        mvc.perform(json(post("/api/v1/users"), BODY).with(jwt().jwt(token -> token.subject("service-account"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void reportsEveryInvalidFieldSorted() throws Exception {
        mvc.perform(json(post("/api/v1/users"), """
                        {"name":"","email":"not-an-email"}""").with(customer(SELF)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("email"))
                .andExpect(jsonPath("$.violations[1].field").value("name"))
                .andExpect(jsonPath("$.instance").value("/api/v1/users"));
    }

    @Test
    void rejectsMalformedJsonAndUnknownFields() throws Exception {
        mvc.perform(json(post("/api/v1/users"), "{\"name\":").with(customer(SELF)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_BODY"));
        mvc.perform(json(post("/api/v1/users"), """
                        {"name":"Ada","email":"ada@example.test","role":"admin"}""").with(customer(SELF)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_BODY"));
    }

    @Test
    void mapsDomainConflictTo409() throws Exception {
        when(userService.registerUser(any(), anyString(), anyString()))
                .thenThrow(new ConflictException("USER_EMAIL_TAKEN", "Email already registered"));

        mvc.perform(json(post("/api/v1/users"), BODY).with(customer(SELF)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"))
                .andExpect(jsonPath("$.detail").value("Email already registered"));
    }

    @Test
    void returnsOwnProfile() throws Exception {
        when(userService.getUser(SELF)).thenReturn(user(SELF));

        mvc.perform(get("/api/v1/users/me").with(customer(SELF)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ada"));
        mvc.perform(get("/api/v1/users/" + SELF).with(customer(SELF)))
                .andExpect(status().isOk());
    }

    @Test
    void forbidsReadingSomeoneElsesProfile() throws Exception {
        mvc.perform(get("/api/v1/users/" + OTHER).with(customer(SELF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminCanReadAnyProfileAndMissingOnesAre404() throws Exception {
        when(userService.getUser(OTHER)).thenThrow(new NotFoundException("USER_NOT_FOUND", "User not found"));

        mvc.perform(get("/api/v1/users/" + OTHER).with(admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    @Test
    void rejectsInvalidUuidInPath() throws Exception {
        mvc.perform(get("/api/v1/users/not-a-uuid").with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.parameter").value("id"));
    }

    @Test
    void listingIsAdminOnlyAndPaged() throws Exception {
        mvc.perform(get("/api/v1/users").with(customer(SELF)))
                .andExpect(status().isForbidden());

        when(userService.listUsers(any())).thenReturn(new PageImpl<>(List.of(user(SELF)), PageRequest.of(0, 20), 1));
        mvc.perform(get("/api/v1/users").with(admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(SELF.toString()))
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void validatesPagingParameters() throws Exception {
        mvc.perform(get("/api/v1/users").param("size", "500").with(admin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("size"));
    }

    @Test
    void updatesOwnProfile() throws Exception {
        when(userService.updateUser(eq(SELF), eq("Ada"), eq("ada@example.test"))).thenReturn(user(SELF));

        mvc.perform(json(put("/api/v1/users/" + SELF), BODY).with(customer(SELF)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(SELF.toString()));
        mvc.perform(json(put("/api/v1/users/" + OTHER), BODY).with(customer(SELF)))
                .andExpect(status().isForbidden());
    }

    @Test
    void unexpectedErrorsHideDetailsButReturnErrorId() throws Exception {
        when(userService.getUser(SELF)).thenThrow(new IllegalStateException("secret database value"));

        mvc.perform(get("/api/v1/users/me").with(customer(SELF)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.errorId").isNotEmpty())
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("secret"))));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor customer(UUID id) {
        return jwt().jwt(token -> token.subject(id.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor admin() {
        return jwt().jwt(token -> token.subject(UUID.randomUUID().toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }

    private static User user(UUID id) {
        return new User(id, "Ada", "ada@example.test");
    }
}
