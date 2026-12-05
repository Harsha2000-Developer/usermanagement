package com.ecommerce.usermanagement;

import com.ecommerce.usermanagement.UserModels.User;
import com.ecommerce.usermanagement.UserModels.UserInput;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
class UserController {
    private final UserService service;

    UserController(UserService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    User create(@Valid @RequestBody UserInput input) {
        return service.create(input);
    }

    @GetMapping
    List<User> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    User get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    User update(@PathVariable UUID id, @Valid @RequestBody UserInput input) {
        return service.update(id, input);
    }
}
