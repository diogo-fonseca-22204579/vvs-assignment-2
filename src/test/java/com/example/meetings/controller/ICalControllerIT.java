package com.example.meetings.controller;

import com.example.meetings.config.SecurityConfig;
import com.example.meetings.model.User;
import com.example.meetings.repository.UserRepository;
import com.example.meetings.service.ICalService;
import com.example.meetings.service.MeetingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * REST-level integration test for the public iCal feed: it must be reachable without
 * authentication (the unguessable token is the only access control) and return 404 for an
 * unknown token.
 */
@WebMvcTest(ICalController.class)
@Import(SecurityConfig.class)
class ICalControllerIT {

    @Autowired private MockMvc mvc;
    @MockBean private UserRepository userRepository;
    @MockBean private MeetingService meetingService;
    @MockBean private ICalService icalService;

    @Test
    void aValidTokenReturnsACalendarFeedWithoutAuthentication() throws Exception {
        User alice = new User("alice", "alice@example.pt", "hash");
        when(userRepository.findByIcalToken("tok-123")).thenReturn(Optional.of(alice));
        when(meetingService.calendarFor(alice)).thenReturn(List.of());
        when(icalService.render(eq(alice), anyList()))
                .thenReturn("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n");

        mvc.perform(get("/ical/tok-123.ics"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("BEGIN:VCALENDAR")));
    }

    @Test
    void anUnknownTokenReturns404() throws Exception {
        when(userRepository.findByIcalToken(any())).thenReturn(Optional.empty());

        mvc.perform(get("/ical/does-not-exist.ics"))
                .andExpect(status().isNotFound());
    }
}
