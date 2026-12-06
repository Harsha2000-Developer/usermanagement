package com.ecommerce.usermanagement.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ecommerce.usermanagement.events.OutboxWriter;
import com.ecommerce.usermanagement.events.Topics;
import com.ecommerce.usermanagement.events.UserEvents;
import com.ecommerce.usermanagement.persistence.UserRepository;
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
    private UserRepository users;
    @Mock
    private OutboxWriter outbox;
    @InjectMocks
    private UserService service;

    @Test
    void registerNormalizesInputSavesAndPublishesEvent() {
        when(users.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));

        UserEntity user = service.register(ID, "  Ada  ", " Ada@Example.TEST ");

        assertThat(user.getId()).isEqualTo(ID);
        assertThat(user.getName()).isEqualTo("Ada");
        assertThat(user.getEmail()).isEqualTo("ada@example.test");
        verify(outbox).append(Topics.USERS, ID.toString(), UserEvents.REGISTERED,
                new UserEvents.UserRegistered(ID, "Ada"));
    }

    @Test
    void registerRejectsSecondProfileForSameLogin() {
        when(users.existsById(ID)).thenReturn(true);

        assertThatThrownBy(() -> service.register(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_ALREADY_REGISTERED");
        verify(outbox, never()).append(anyString(), anyString(), anyString(), any());
    }

    @Test
    void registerRejectsEmailUsedByAnotherProfile() {
        when(users.existsByEmailAndIdNot("ada@example.test", ID)).thenReturn(true);

        assertThatThrownBy(() -> service.register(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_EMAIL_TAKEN");
    }

    @Test
    void registerTurnsUniqueConstraintRaceIntoConflict() {
        when(users.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_users_email"));

        assertThatThrownBy(() -> service.register(ID, "Ada", "ada@example.test"))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("USER_EMAIL_TAKEN");
    }

    @Test
    void getReportsMissingUser() {
        when(users.findById(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(ID))
                .isInstanceOf(NotFoundException.class)
                .extracting("code").isEqualTo("USER_NOT_FOUND");
    }

    @Test
    void updateChangesProfileAndPublishesEvent() {
        UserEntity existing = new UserEntity(ID, "Ada", "ada@example.test");
        when(users.findById(ID)).thenReturn(Optional.of(existing));
        when(users.saveAndFlush(existing)).thenReturn(existing);

        UserEntity updated = service.update(ID, "Ada King", "ADA.KING@example.test");

        assertThat(updated.getName()).isEqualTo("Ada King");
        assertThat(updated.getEmail()).isEqualTo("ada.king@example.test");
        verify(outbox).append(eq(Topics.USERS), eq(ID.toString()), eq(UserEvents.UPDATED),
                eq(new UserEvents.UserUpdated(ID, "Ada King")));
    }

    @Test
    void listDelegatesToRepository() {
        var page = PageRequest.of(0, 10);
        when(users.findAll(page)).thenReturn(new PageImpl<>(java.util.List.of(), page, 0));

        assertThat(service.list(page)).isEmpty();
    }
}
