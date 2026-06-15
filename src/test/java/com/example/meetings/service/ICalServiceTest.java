package com.example.meetings.service;

import com.example.meetings.model.InviteStatus;
import com.example.meetings.model.Meeting;
import com.example.meetings.model.MeetingParticipant;
import com.example.meetings.model.User;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the VCALENDAR renderer. No collaborators to mock — the interesting behaviour
 * is the RFC 5545 formatting: CRLF line endings, the CONFIRMED/TENTATIVE status, PARTSTAT
 * mapping and text escaping.
 */
class ICalServiceTest {

    private final ICalService service = new ICalService();

    private static User user(String name) {
        return new User(name, name + "@example.pt", "hash");
    }

    private Meeting meeting(String title, User organizer) {
        return new Meeting(title, "agenda",
                Instant.parse("2030-05-01T09:00:00Z"),
                Instant.parse("2030-05-01T10:30:00Z"),
                organizer);
    }

    @Test
    void rendersAWellFormedConfirmedCalendar() {
        User alice = user("alice");
        Meeting m = meeting("Sprint review", alice);
        m.addParticipant(new MeetingParticipant(m, alice, InviteStatus.ACCEPTED));

        String ics = service.render(alice, List.of(m));

        assertThat(ics)
                .startsWith("BEGIN:VCALENDAR\r\n")
                .contains("VERSION:2.0")
                .contains("BEGIN:VEVENT")
                .contains("UID:meeting-")
                .contains("DTSTART:20300501T090000Z")
                .contains("DTEND:20300501T103000Z")
                .contains("SUMMARY:Sprint review")
                .contains("ORGANIZER;CN=alice:mailto:alice@example.pt")
                .contains("ATTENDEE;CN=alice;PARTSTAT=ACCEPTED:mailto:alice@example.pt")
                .contains("STATUS:CONFIRMED")
                .endsWith("END:VCALENDAR\r\n");
    }

    @Test
    void usesCrlfLineEndingsThroughout() {
        User alice = user("alice");
        String ics = service.render(alice, List.of());
        // Every line must terminate with CRLF and there must be no bare LF.
        assertThat(ics).contains("\r\n");
        assertThat(ics.replace("\r\n", "")).doesNotContain("\n");
    }

    @Test
    void aPendingParticipantMakesTheEventTentativeWithNeedsAction() {
        User alice = user("alice");
        User bob = user("bob");
        Meeting m = meeting("Planning", alice);
        m.addParticipant(new MeetingParticipant(m, alice, InviteStatus.ACCEPTED));
        m.addParticipant(new MeetingParticipant(m, bob, InviteStatus.PENDING));

        String ics = service.render(alice, List.of(m));

        assertThat(ics)
                .contains("STATUS:TENTATIVE")
                .contains("PARTSTAT=NEEDS-ACTION");
    }

    @Test
    void escapesSpecialCharactersPerRfc5545() {
        User alice = user("alice");
        // backslash, semicolon, comma and a newline must all be escaped.
        Meeting m = meeting("A; B, C\\D\nE", alice);
        m.addParticipant(new MeetingParticipant(m, alice, InviteStatus.ACCEPTED));

        String ics = service.render(alice, List.of(m));

        assertThat(ics).contains("SUMMARY:A\\; B\\, C\\\\D\\nE");
    }

    @Test
    void anEmptyCalendarHasNoEvents() {
        String ics = service.render(user("alice"), List.of());
        assertThat(ics).doesNotContain("BEGIN:VEVENT");
    }
}
