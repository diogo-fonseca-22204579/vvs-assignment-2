package com.example.meetings.repository;

import com.example.meetings.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for {@link UserRepository} against a real (in-memory H2) database. Verifies
 * the derived finders and the uniqueness constraints declared on the entity actually hold at
 * the database level — these are not exercised by the mocked unit tests.
 */
@DataJpaTest
class UserRepositoryIT {

    @Autowired private UserRepository userRepository;
    @Autowired private TestEntityManager em;

    @Test
    void findByUsernameReturnsTheMatchingUserOrEmpty() {
        em.persistAndFlush(new User("alice", "alice@example.pt", "hash"));

        assertThat(userRepository.findByUsername("alice")).isPresent();
        assertThat(userRepository.findByUsername("nobody")).isEmpty();
    }

    @Test
    void findByIcalTokenLooksUpByTheOpaqueToken() {
        User saved = em.persistAndFlush(new User("alice", "alice@example.pt", "hash"));

        assertThat(userRepository.findByIcalToken(saved.getIcalToken()))
                .get()
                .extracting(User::getUsername)
                .isEqualTo("alice");
        assertThat(userRepository.findByIcalToken("garbage")).isEmpty();
    }

    @Test
    void existsByUsernameReflectsPersistedState() {
        em.persistAndFlush(new User("alice", "alice@example.pt", "hash"));

        assertThat(userRepository.existsByUsername("alice")).isTrue();
        assertThat(userRepository.existsByUsername("bob")).isFalse();
    }

    @Test
    void theUsernameUniqueConstraintIsEnforced() {
        userRepository.saveAndFlush(new User("alice", "alice@example.pt", "hash"));

        assertThatThrownBy(() ->
                userRepository.saveAndFlush(new User("alice", "other@example.pt", "hash")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
