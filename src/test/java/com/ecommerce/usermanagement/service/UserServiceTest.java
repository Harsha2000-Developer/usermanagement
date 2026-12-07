package com.ecommerce.usermanagement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.usermanagement.event.KafkaTopics;
import com.ecommerce.usermanagement.event.outgoing.EventPublisher;
import com.ecommerce.usermanagement.event.outgoing.UserEvents;
import com.ecommerce.usermanagement.exception.ConflictException;
import com.ecommerce.usermanagement.exception.NotFoundException;
import com.ecommerce.usermanagement.model.User;
import com.ecommerce.usermanagement.repository.UserRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final UUID ID = UUID.fromString("2f1c3e5a-1d2b-4c3d-8e9f-0a1b2c3d4e5f");

    @Mock
    private UserRepository userRepository;
    @Mock
    private EventPublisher eventPublisher;
    @InjectMocks
    private UserService userService;

    @Test
    void registerNormalizesInputSavesAndPublishesEvent() {
        when(userRepository.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

        User user = userService.registerUser(ID, "  Ada  ", " Ada@Example.TEST ");

        assertThat(user.getId()).isEqualTo(ID);
        assertThat(user.getName()).isEqualTo("Ada");
        assertThat(user.getEmail()).isEqualTo("ada@example.test");
        verify(eventPublisher).publish(KafkaTopics.USERS, ID.toString(), UserEvents.REGISTERED,
                new UserEvents.UserRegistered(ID, "Ada"));
    }

    @Test
    void registerRejectsSecondProfileForSameLogin() {
        when(userRepository.existsById(ID)).thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_ALREADY_REGISTERED");
        verify(eventPublisher, never()).publish(anyString(), anyString(), anyString(), any());
    }

    @Test
    void registerRejectsEmailUsedByAnotherProfile() {
        when(userRepository.existsByEmailAndIdNot("ada@example.test", ID)).thenReturn(true);

        assertThatThrownBy(() -> userService.registerUser(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_EMAIL_TAKEN");
    }

    @Test
    void registerTurnsUniqueConstraintRaceIntoConflict() {
        when(userRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_users_email"));

        assertThatThrownBy(() -> userService.registerUser(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_EMAIL_TAKEN");
    }

    @Test
    void getReportsMissingUser() {
        when(userRepository.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUser(ID))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("USER_NOT_FOUND");
    }

    @Test
    void updateChangesProfileAndPublishesEvent() {
        User existing = new User(ID, "Ada", "ada@example.test");
        when(userRepository.findById(ID)).thenReturn(Optional.of(existing));
        when(userRepository.saveAndFlush(existing)).thenReturn(existing);

        User updated = userService.updateUser(ID, "Ada King", "ADA.KING@example.test");

        assertThat(updated.getName()).isEqualTo("Ada King");
        assertThat(updated.getEmail()).isEqualTo("ada.king@example.test");
        verify(eventPublisher).publish(eq(KafkaTopics.USERS), eq(ID.toString()), eq(UserEvents.UPDATED),
                eq(new UserEvents.UserUpdated(ID, "Ada King")));
    }

    @Test
    void listDelegatesToRepository() {
        var page = PageRequest.of(0, 10);
        when(userRepository.findAll(page)).thenReturn(new PageImpl<>(java.util.List.of(), page, 0));

        assertThat(userService.listUsers(page)).isEmpty();
    }
}
