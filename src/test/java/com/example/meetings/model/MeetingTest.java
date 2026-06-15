package com.example.meetings.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure unit tests for the {@link Meeting#isConfirmed()} invariant — the single most
 * important business rule on the entity and a prime target for a regression bug.
 */
class MeetingTest {

    private static User user(String name) {
        return new User(name, name + "@example.pt", "hash");
    }

    private static Meeting meeting() {
        return new Meeting("Standup", "daily",
                Instant.parse("2030-01-01T10:00:00Z"),
                Instant.parse("2030-01-01T11:00:00Z"),
                user("organizer"));
    }

    @Test
    void aMeetingWithoutParticipantsIsNotConfirmed() {
        assertThat(meeting().isConfirmed()).isFalse();
    }

    @Test
    void aMeetingIsConfirmedWhenEveryParticipantAccepted() {
        Meeting m = meeting();
        m.addParticipant(new MeetingParticipant(m, user("alice"), InviteStatus.ACCEPTED));
        m.addParticipant(new MeetingParticipant(m, user("bob"), InviteStatus.ACCEPTED));

        assertThat(m.isConfirmed()).isTrue();
    }

    @Test
    void aSinglePendingInviteKeepsTheMeetingTentative() {
        Meeting m = meeting();
        m.addParticipant(new MeetingParticipant(m, user("alice"), InviteStatus.ACCEPTED));
        m.addParticipant(new MeetingParticipant(m, user("bob"), InviteStatus.PENDING));

        assertThat(m.isConfirmed()).isFalse();
    }

    @Test
    void aDeclinedInviteKeepsTheMeetingTentative() {
        Meeting m = meeting();
        m.addParticipant(new MeetingParticipant(m, user("alice"), InviteStatus.ACCEPTED));
        m.addParticipant(new MeetingParticipant(m, user("bob"), InviteStatus.DECLINED));

        assertThat(m.isConfirmed()).isFalse();
    }
}
