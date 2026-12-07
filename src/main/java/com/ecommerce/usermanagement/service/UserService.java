package com.ecommerce.usermanagement.service;

import com.ecommerce.usermanagement.event.KafkaTopics;
import com.ecommerce.usermanagement.event.outgoing.EventPublisher;
import com.ecommerce.usermanagement.event.outgoing.UserEvents;
import com.ecommerce.usermanagement.exception.ConflictException;
import com.ecommerce.usermanagement.exception.NotFoundException;
import com.ecommerce.usermanagement.model.User;
import com.ecommerce.usermanagement.repository.UserRepository;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business rules for customer profiles.
 *
 * <p>Every change is saved together with its event in one transaction (transactional outbox), so
 * {@code users.v1} subscribers never miss a change and never see one that was rolled back.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final EventPublisher eventPublisher;

    /**
     * Creates the profile for a newly signed-up login.
     *
     * @param id the login's subject ID
     * @param name display name
     * @param email email address, normalized here
     * @return the saved profile
     * @throws ConflictException if the login already has a profile or the email is taken
     */
    @Transactional
    public User registerUser(UUID id, String name, String email) {
        String normalized = normalizeEmail(email);
        if (userRepository.existsById(id)) {
            log.warn("User {} tried to register a second profile", id);
            throw new ConflictException("USER_ALREADY_REGISTERED", "This login already has a profile");
        }
        requireEmailFree(normalized, id);
        User user = save(new User(id, name.strip(), normalized));
        eventPublisher.publish(KafkaTopics.USERS, id.toString(), UserEvents.REGISTERED,
                new UserEvents.UserRegistered(id, user.getName()));
        log.info("Registered user {}", id);
        return user;
    }

    /**
     * Lists profiles, one page at a time.
     *
     * @param page page request
     * @return the requested page
     */
    @Transactional(readOnly = true)
    public Page<User> listUsers(Pageable page) {
        return userRepository.findAll(page);
    }

    /**
     * Finds one profile.
     *
     * @param id user ID
     * @return the profile
     * @throws NotFoundException if there is no such profile
     */
    @Transactional(readOnly = true)
    public User getUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> {
                    log.debug("User {} not found", id);
                    return new NotFoundException("USER_NOT_FOUND", "User not found");
                });
    }

    /**
     * Updates a profile's name and email.
     *
     * @param id user ID
     * @param name new display name
     * @param email new email address, normalized here
     * @return the updated profile
     * @throws NotFoundException if there is no such profile
     * @throws ConflictException if another profile uses the email
     */
    @Transactional
    public User updateUser(UUID id, String name, String email) {
        String normalized = normalizeEmail(email);
        User user = getUser(id);
        requireEmailFree(normalized, id);
        user.rename(name.strip(), normalized);
        User saved = save(user);
        eventPublisher.publish(KafkaTopics.USERS, id.toString(), UserEvents.UPDATED,
                new UserEvents.UserUpdated(id, saved.getName()));
        log.info("Updated profile of user {}", id);
        return saved;
    }

    private void requireEmailFree(String email, UUID owner) {
        if (userRepository.existsByEmailAndIdNot(email, owner)) {
            log.info("Email address already used by another user (requested by {})", owner);
            throw emailTaken();
        }
    }

    private User save(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            // Two requests raced past the existence check; the unique constraint decided.
            log.info("Email address taken by a parallel request for user {}", user.getId());
            throw emailTaken();
        }
    }

    private static ConflictException emailTaken() {
        return new ConflictException("USER_EMAIL_TAKEN", "Email already registered");
    }

    private static String normalizeEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
