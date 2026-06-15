package com.example.meetings.service;

import com.example.meetings.model.User;
import com.example.meetings.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for registration. The repository and the password encoder are mocked so we can
 * assert the two invariants that matter: usernames are unique, and the raw password is never
 * stored verbatim (it goes through the encoder).
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @InjectMocks private UserService service;

    @Test
    void registerEncodesThePasswordAndPersistsTheUser() {
        when(userRepository.existsByUsername("alice")).thenReturn(false);
        when(passwordEncoder.encode("secret")).thenReturn("ENCODED");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        User saved = service.register("alice", "alice@example.pt", "secret");

        assertThat(saved.getUsername()).isEqualTo("alice");
        assertThat(saved.getEmail()).isEqualTo("alice@example.pt");
        assertThat(saved.getPasswordHash()).isEqualTo("ENCODED");
        assertThat(saved.getPasswordHash()).isNotEqualTo("secret");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("ENCODED");
    }

    @Test
    void registerRejectsADuplicateUsername() {
        when(userRepository.existsByUsername("alice")).thenReturn(true);

        assertThatThrownBy(() -> service.register("alice", "a@example.pt", "secret"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("taken");

        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void requireByUsernameReturnsTheUserWhenPresent() {
        User u = new User("bob", "bob@example.pt", "h");
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(u));

        assertThat(service.requireByUsername("bob")).isSameAs(u);
    }

    @Test
    void requireByUsernameThrowsWhenAbsent() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.requireByUsername("ghost"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ghost");
    }
}
