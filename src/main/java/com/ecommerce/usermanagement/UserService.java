package com.ecommerce.usermanagement;

import com.ecommerce.usermanagement.UserModels.User;
import com.ecommerce.usermanagement.UserModels.UserInput;
import java.util.List;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.exception.ConstraintViolationException.ConstraintKind;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class UserService {
    private final UserRepository repository;

    UserService(UserRepository repository) {
        this.repository = repository;
    }

    @Transactional
    User create(UserInput input) {
        return save(new UserEntity(input.name(), input.email()));
    }

    @Transactional(readOnly = true)
    List<User> list() {
        return repository.findAll(Sort.by("id")).stream().map(UserService::view).toList();
    }

    @Transactional(readOnly = true)
    User get(UUID id) {
        return view(require(id));
    }

    @Transactional
    User update(UUID id, UserInput input) {
        UserEntity entity = require(id);
        entity.update(input.name(), input.email());
        return save(entity);
    }

    private UserEntity require(UUID id) {
        return repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private User save(UserEntity entity) {
        try {
            return view(repository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException exception) {
            if (exception.getCause() instanceof ConstraintViolationException violation
                    && violation.getKind() == ConstraintKind.UNIQUE) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered", exception);
            }
            throw exception;
        }
    }

    private static User view(UserEntity entity) {
        return new User(entity.id(), entity.name(), entity.email());
    }
}
