package com.ecommerce.usermanagement.persistence;

import com.ecommerce.usermanagement.domain.UserEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Stores customer profiles. */
public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    /**
     * Checks whether an email address is already used by another profile.
     *
     * @param email normalized email address
     * @param id the profile to ignore (the one being updated)
     * @return true if another profile uses the email
     */
    boolean existsByEmailAndIdNot(String email, UUID id);
}
