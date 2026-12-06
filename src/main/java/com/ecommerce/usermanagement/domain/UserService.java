package com.ecommerce.usermanagement.domain;

import com.ecommerce.usermanagement.events.OutboxWriter;
import com.ecommerce.usermanagement.events.Topics;
import com.ecommerce.usermanagement.events.UserEvents;
import com.ecommerce.usermanagement.persistence.UserRepository;
import java.util.Locale;
import java.util.UUID;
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
@Service
public class UserService {

    private final UserRepository users;
    private final OutboxWriter outbox;

    /**
     * Creates the service.
     *
     * @param users profile repository
     * @param outbox writes events in the caller's transaction
     */
    public UserService(UserRepository users, OutboxWriter outbox) {
        this.users = users;
        this.outbox = outbox;
    }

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
    public UserEntity register(UUID id, String name, String email) {
        String normalized = normalizeEmail(email);
        if (users.existsById(id)) {
            throw new ConflictException("USER_ALREADY_REGISTERED", "This login already has a profile");
        }
        requireEmailFree(normalized, id);
        UserEntity user = save(new UserEntity(id, name.strip(), normalized));
        outbox.append(Topics.USERS, id.toString(), UserEvents.REGISTERED,
                new UserEvents.UserRegistered(id, user.getName()));
        return user;
    }

    /**
     * Lists profiles, one page at a time.
     *
     * @param page page request
     * @return the requested page
     */
    @Transactional(readOnly = true)
    public Page<UserEntity> list(Pageable page) {
        return users.findAll(page);
    }

    /**
     * Finds one profile.
     *
     * @param id user ID
     * @return the profile
     * @throws NotFoundException if there is no such profile
     */
    @Transactional(readOnly = true)
    public UserEntity get(UUID id) {
        return users.findById(id)
                .orElseThrow(() -> new NotFoundException("USER_NOT_FOUND", "User not found"));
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
    public UserEntity update(UUID id, String name, String email) {
        String normalized = normalizeEmail(email);
        UserEntity user = get(id);
        requireEmailFree(normalized, id);
        user.rename(name.strip(), normalized);
        UserEntity saved = save(user);
        outbox.append(Topics.USERS, id.toString(), UserEvents.UPDATED,
                new UserEvents.UserUpdated(id, saved.getName()));
        return saved;
    }

    private void requireEmailFree(String email, UUID owner) {
        if (users.existsByEmailAndIdNot(email, owner)) {
            throw emailTaken();
        }
    }

    private UserEntity save(UserEntity user) {
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            // Two requests raced past the existence check; the unique constraint decided.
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
