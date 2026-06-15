package com.example.meetings.repository;

import com.example.meetings.model.InviteStatus;
import com.example.meetings.model.Meeting;
import com.example.meetings.model.MeetingParticipant;
import com.example.meetings.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link MeetingParticipantRepository} against a real (in-memory H2)
 * database, covering the two derived finders used by the invite flow.
 */
@DataJpaTest
class MeetingParticipantRepositoryIT {

    @Autowired private MeetingParticipantRepository participantRepository;
    @Autowired private TestEntityManager em;

    private final Instant start = Instant.parse("2030-05-01T09:00:00Z");
    private final Instant end = Instant.parse("2030-05-01T10:00:00Z");

    private User user(String name) {
        return em.persist(new User(name, name + "@example.pt", "hash"));
    }

    @Test
    void findByUserAndStatusReturnsOnlyTheMatchingInvites() {
        User organizer = user("alice");
        User bob = user("bob");

        Meeting m1 = new Meeting("Pending one", "d", start, end, organizer);
        m1.addParticipant(new MeetingParticipant(m1, organizer, InviteStatus.ACCEPTED));
        m1.addParticipant(new MeetingParticipant(m1, bob, InviteStatus.PENDING));
        em.persist(m1);

        Meeting m2 = new Meeting("Accepted one", "d", start, end, organizer);
        m2.addParticipant(new MeetingParticipant(m2, bob, InviteStatus.ACCEPTED));
        em.persist(m2);

        em.flush();

        assertThat(participantRepository.findByUserAndStatus(bob, InviteStatus.PENDING))
                .hasSize(1)
                .allSatisfy(p -> assertThat(p.getMeeting().getTitle()).isEqualTo("Pending one"));
        assertThat(participantRepository.findByUserAndStatus(bob, InviteStatus.ACCEPTED))
                .hasSize(1);
        assertThat(participantRepository.findByUserAndStatus(organizer, InviteStatus.PENDING))
                .isEmpty();
    }

    @Test
    void findByMeetingIdAndUserIdLocatesTheSpecificInvite() {
        User organizer = user("alice");
        User bob = user("bob");

        Meeting m = new Meeting("Meeting", "d", start, end, organizer);
        m.addParticipant(new MeetingParticipant(m, organizer, InviteStatus.ACCEPTED));
        m.addParticipant(new MeetingParticipant(m, bob, InviteStatus.PENDING));
        em.persistAndFlush(m);

        assertThat(participantRepository.findByMeetingIdAndUserId(m.getId(), bob.getId()))
                .isPresent();
        assertThat(participantRepository.findByMeetingIdAndUserId(m.getId(), 9999L))
                .isEmpty();
    }
}
