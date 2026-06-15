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
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link MeetingRepository} against a real (in-memory H2) database. These
 * exercise the two hand-written JPQL queries — the calendar view and the conflict-detection
 * window — including the rule that DECLINED invites must drop off a user's calendar.
 */
@DataJpaTest
class MeetingRepositoryIT {

    @Autowired private MeetingRepository meetingRepository;
    @Autowired private TestEntityManager em;

    private User user(String name) {
        return em.persist(new User(name, name + "@example.pt", "hash"));
    }

    private Meeting persistMeeting(String title, User organizer, Instant start, Instant end,
                                   Map<User, InviteStatus> participants) {
        Meeting m = new Meeting(title, "d", start, end, organizer);
        participants.forEach((u, s) -> m.addParticipant(new MeetingParticipant(m, u, s)));
        em.persist(m);
        em.flush();
        return m;
    }

    private static Instant at(String iso) {
        return Instant.parse(iso);
    }

    @Test
    void theOrganizerSeesTheirOwnMeeting() {
        User alice = user("alice");
        Meeting m = persistMeeting("Solo", alice, at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"),
                Map.of(alice, InviteStatus.ACCEPTED));

        assertThat(meetingRepository.findCalendarMeetings(alice)).containsExactly(m);
    }

    @Test
    void aNonDeclinedParticipantSeesItButADeclinedOneDoesNot() {
        User alice = user("alice");
        User bob = user("bob");
        User carol = user("carol");

        Map<User, InviteStatus> parts = new LinkedHashMap<>();
        parts.put(alice, InviteStatus.ACCEPTED);
        parts.put(bob, InviteStatus.PENDING);
        parts.put(carol, InviteStatus.DECLINED);
        Meeting m = persistMeeting("Team", alice, at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"), parts);

        assertThat(meetingRepository.findCalendarMeetings(bob)).containsExactly(m);   // pending → visible
        assertThat(meetingRepository.findCalendarMeetings(carol)).isEmpty();          // declined → hidden
        assertThat(meetingRepository.findCalendarMeetings(alice)).containsExactly(m); // organizer → visible
    }

    @Test
    void calendarMeetingsAreOrderedByStartTime() {
        User alice = user("alice");
        Meeting later = persistMeeting("Later", alice, at("2030-05-02T10:00:00Z"), at("2030-05-02T11:00:00Z"),
                Map.of(alice, InviteStatus.ACCEPTED));
        Meeting earlier = persistMeeting("Earlier", alice, at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"),
                Map.of(alice, InviteStatus.ACCEPTED));

        assertThat(meetingRepository.findCalendarMeetings(alice)).containsExactly(earlier, later);
    }

    @Test
    void findOverlappingDetectsAnOverlapAndIgnoresDisjointOrTouchingWindows() {
        User alice = user("alice");
        Meeting m = persistMeeting("Booked", alice, at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"),
                Map.of(alice, InviteStatus.ACCEPTED));

        // A window inside the meeting overlaps.
        assertThat(meetingRepository.findOverlapping(alice,
                at("2030-05-01T10:30:00Z"), at("2030-05-01T10:45:00Z"))).containsExactly(m);
        // A window entirely before does not.
        assertThat(meetingRepository.findOverlapping(alice,
                at("2030-05-01T08:00:00Z"), at("2030-05-01T09:00:00Z"))).isEmpty();
        // A window that only touches the end boundary does not (end is exclusive).
        assertThat(meetingRepository.findOverlapping(alice,
                at("2030-05-01T11:00:00Z"), at("2030-05-01T12:00:00Z"))).isEmpty();
    }

    @Test
    void findOverlappingIgnoresMeetingsTheUserHasDeclined() {
        User alice = user("alice");
        User bob = user("bob");
        Map<User, InviteStatus> parts = new LinkedHashMap<>();
        parts.put(alice, InviteStatus.ACCEPTED);
        parts.put(bob, InviteStatus.DECLINED);
        persistMeeting("Booked", alice, at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"), parts);

        assertThat(meetingRepository.findOverlapping(bob,
                at("2030-05-01T10:00:00Z"), at("2030-05-01T11:00:00Z"))).isEmpty();
    }
}
