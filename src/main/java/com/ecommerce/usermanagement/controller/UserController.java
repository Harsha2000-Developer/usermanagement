package com.ecommerce.usermanagement.controller;

import com.ecommerce.usermanagement.dto.PageResponse;
import com.ecommerce.usermanagement.dto.UserRequest;
import com.ecommerce.usermanagement.dto.UserResponse;
import com.ecommerce.usermanagement.security.CurrentUser;
import com.ecommerce.usermanagement.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Customer profile endpoints.
 *
 * <p>A signed-in user creates their own profile (its ID is their token subject) and can read and
 * update only that profile. Users with the {@code admin} role can list and manage every profile.
 */
@RestController
@RequestMapping(ApiPaths.USERS)
@Validated
@Tag(name = "Users", description = "Customer profiles")
@RequiredArgsConstructor
public class UserController {

    private static final String SELF_OR_ADMIN = "hasRole('ADMIN') or #id.toString() == authentication.name";

    private final UserService userService;

    /**
     * Creates the caller's profile.
     *
     * @param request name and email
     * @param caller the authenticated caller
     * @return 201 with the profile and its location
     */
    @PostMapping
    @Operation(summary = "Create the caller's profile")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody UserRequest request, Authentication caller) {
        UUID id = CurrentUser.id(caller);
        UserResponse body = UserResponse.from(userService.registerUser(id, request.name(), request.email()));
        return ResponseEntity.created(URI.create(ApiPaths.USERS + "/" + id)).body(body);
    }

    /**
     * Returns the caller's own profile.
     *
     * @param caller the authenticated caller
     * @return the profile
     */
    @GetMapping("/me")
    @Operation(summary = "Get the caller's profile")
    public UserResponse me(Authentication caller) {
        return UserResponse.from(userService.getUser(CurrentUser.id(caller)));
    }

    /**
     * Lists profiles. Admin only.
     *
     * @param page zero-based page number
     * @param size page size, 1 to 100
     * @return one page of profiles, oldest first
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List profiles (admin)")
    public PageResponse<UserResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        var request = PageRequest.of(page, size, Sort.by("createdAt", "id"));
        return PageResponse.of(userService.listUsers(request), UserResponse::from);
    }

    /**
     * Returns one profile.
     *
     * @param id user ID
     * @return the profile
     */
    @GetMapping("/{id}")
    @PreAuthorize(SELF_OR_ADMIN)
    @Operation(summary = "Get a profile (own, or any as admin)")
    public UserResponse get(@PathVariable UUID id) {
        return UserResponse.from(userService.getUser(id));
    }

    /**
     * Updates a profile.
     *
     * @param id user ID
     * @param request new name and email
     * @return the updated profile
     */
    @PutMapping("/{id}")
    @PreAuthorize(SELF_OR_ADMIN)
    @Operation(summary = "Update a profile (own, or any as admin)")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UserRequest request) {
        return UserResponse.from(userService.updateUser(id, request.name(), request.email()));
    }
}
