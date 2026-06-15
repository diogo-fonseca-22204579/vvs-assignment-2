package com.example.meetings.service;

import com.example.meetings.discover.DiscoveredEvent;
import com.example.meetings.model.InviteStatus;
import com.example.meetings.model.Meeting;
import com.example.meetings.model.MeetingParticipant;
import com.example.meetings.model.User;
import com.example.meetings.repository.MeetingParticipantRepository;
import com.example.meetings.repository.MeetingRepository;
import com.example.meetings.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the core booking logic. The three repositories are mocked, so these
 * tests pin down behaviour (auto-accept, invitee dedup, validation, defaults) independently
 * of persistence — exactly where a future regression would most likely hide.
 */
@ExtendWith(MockitoExtension.class)
class MeetingServiceTest {

    @Mock private MeetingRepository meetingRepository;
    @Mock private MeetingParticipantRepository participantRepository;
    @Mock private UserRepository userRepository;
    @InjectMocks private MeetingService service;

    private User organizer;
    private final Instant start = Instant.parse("2030-05-01T09:00:00Z");
    private final Instant end = Instant.parse("2030-05-01T10:00:00Z");

    @BeforeEach
    void setUp() {
        organizer = new User("alice", "alice@example.pt", "hash");
    }

    /** save() echoes its argument back so we can assert on the assembled aggregate. */
    private void echoSave() {
        when(meetingRepository.save(any(Meeting.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void proposeAutoAcceptsTheOrganizerAndLeavesInviteesPending() {
        echoSave();
        User bob = new User("bob", "bob@example.pt", "hash");
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        Meeting m = service.propose(organizer, "Sync", "agenda", start, end, List.of("bob"));

        assertThat(m.getParticipants()).hasSize(2);
        assertThat(statusOf(m, "alice")).isEqualTo(InviteStatus.ACCEPTED);
        assertThat(statusOf(m, "bob")).isEqualTo(InviteStatus.PENDING);
        assertThat(m.isConfirmed()).isFalse();
    }

    @Test
    void proposeWithoutInviteesIsImmediatelyConfirmed() {
        echoSave();

        Meeting m = service.propose(organizer, "Solo", null, start, end, List.of());

        assertThat(m.getParticipants()).hasSize(1);
        assertThat(m.isConfirmed()).isTrue();
    }

    @Test
    void proposeRejectsAnEndThatIsNotAfterStart() {
        assertThatThrownBy(() -> service.propose(organizer, "Bad", null, end, start, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        // Equal start/end is also invalid.
        assertThatThrownBy(() -> service.propose(organizer, "Bad", null, start, start, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(meetingRepository, never()).save(any());
    }

    @Test
    void proposeRejectsAnUnknownInvitee() {
        when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.propose(organizer, "X", null, start, end, List.of("ghost")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ghost");
        verify(meetingRepository, never()).save(any());
    }

    @Test
    void proposeDeduplicatesInviteesAndIgnoresBlankAndSelfInvites() {
        echoSave();
        User bob = new User("bob", "bob@example.pt", "hash");
        when(userRepository.findByUsername("bob")).thenReturn(Optional.of(bob));

        // "bob" twice, a blank, and the organizer inviting herself.
        Meeting m = service.propose(organizer, "Sync", null, start, end,
                List.of("bob", " bob ", "", "   ", "alice"));

        assertThat(m.getParticipants()).hasSize(2); // organizer + bob only
        // bob looked up exactly once despite appearing twice; "alice" never looked up.
        verify(userRepository).findByUsername("bob");
        verify(userRepository, never()).findByUsername("alice");
    }

    @Test
    void respondRejectsAStatusThatIsNeitherAcceptedNorDeclined() {
        assertThatThrownBy(() -> service.respond(1L, organizer, InviteStatus.PENDING))
                .isInstanceOf(IllegalArgumentException.class);
        verify(participantRepository, never()).findByMeetingIdAndUserId(anyLong(), any());
    }

    @Test
    void respondUpdatesTheStatusOfAnExistingInvite() {
        Meeting m = new Meeting("t", "d", start, end, organizer);
        MeetingParticipant p = new MeetingParticipant(m, organizer, InviteStatus.PENDING);
        when(participantRepository.findByMeetingIdAndUserId(eq(7L), any())).thenReturn(Optional.of(p));

        service.respond(7L, organizer, InviteStatus.ACCEPTED);

        assertThat(p.getStatus()).isEqualTo(InviteStatus.ACCEPTED);
    }

    @Test
    void respondFailsWhenThereIsNoInviteForTheUser() {
        when(participantRepository.findByMeetingIdAndUserId(eq(7L), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.respond(7L, organizer, InviteStatus.DECLINED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void copyFromDiscoveredDefaultsToTwoHoursWhenTheEventHasNoEnd() {
        echoSave();
        DiscoveredEvent event = new DiscoveredEvent(
                "Ticketmaster", "id-1", "Concert", null, start, null, "http://x", "Arena");

        Meeting m = service.copyFromDiscovered(organizer, event);

        assertThat(m.getEndTime()).isEqualTo(start.plus(Duration.ofHours(2)));
        assertThat(m.getParticipants()).hasSize(1);
        assertThat(m.isConfirmed()).isTrue(); // sole participant auto-accepts
    }

    @Test
    void copyFromDiscoveredHonoursAnExplicitEndAndBuildsADescription() {
        echoSave();
        Instant explicitEnd = start.plus(Duration.ofHours(3));
        DiscoveredEvent event = new DiscoveredEvent(
                "SeatGeek", "id-2", "Game", "Big match", explicitEnd, explicitEnd, "http://y", "Stadium");

        Meeting m = service.copyFromDiscovered(organizer, event);

        assertThat(m.getEndTime()).isEqualTo(explicitEnd);
        assertThat(m.getDescription())
                .contains("Big match")
                .contains("Venue: Stadium")
                .contains("Source: SeatGeek")
                .contains("http://y");
    }

    @Test
    void calendarForIcalTokenRejectsAnInvalidToken() {
        when(userRepository.findByIcalToken("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.calendarForIcalToken("nope"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void calendarForIcalTokenReturnsTheUsersMeetings() {
        when(userRepository.findByIcalToken("tok")).thenReturn(Optional.of(organizer));
        Meeting m = new Meeting("t", "d", start, end, organizer);
        when(meetingRepository.findCalendarMeetings(organizer)).thenReturn(List.of(m));

        assertThat(service.calendarForIcalToken("tok")).containsExactly(m);
    }

    @Test
    void pendingInvitesForDelegatesToTheParticipantRepository() {
        service.pendingInvitesFor(organizer);
        ArgumentCaptor<InviteStatus> status = ArgumentCaptor.forClass(InviteStatus.class);
        verify(participantRepository).findByUserAndStatus(eq(organizer), status.capture());
        assertThat(status.getValue()).isEqualTo(InviteStatus.PENDING);
    }

    private static InviteStatus statusOf(Meeting m, String username) {
        return m.getParticipants().stream()
                .filter(p -> p.getUser().getUsername().equals(username))
                .findFirst().orElseThrow().getStatus();
    }
}
