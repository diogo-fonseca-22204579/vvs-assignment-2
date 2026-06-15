package com.example.meetings.controller;

import com.example.meetings.config.SecurityConfig;
import com.example.meetings.model.User;
import com.example.meetings.service.MeetingService;
import com.example.meetings.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * REST-level integration test for the calendar page, including the construction of the
 * subscribable iCal URLs from the configured base URL.
 */
@WebMvcTest(value = CalendarController.class, properties = "app.base-url=http://localhost:8080")
@Import(SecurityConfig.class)
class CalendarControllerIT {

    @Autowired private MockMvc mvc;
    @MockBean private MeetingService meetingService;
    @MockBean private UserService userService;

    @Test
    void theCalendarRequiresAuthentication() throws Exception {
        mvc.perform(get("/calendar"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @WithMockUser(username = "alice")
    void theCalendarExposesTheMeetingsPendingInvitesAndIcalUrls() throws Exception {
        User alice = new User("alice", "alice@example.pt", "hash");
        when(userService.requireByUsername("alice")).thenReturn(alice);
        when(meetingService.calendarFor(alice)).thenReturn(List.of());
        when(meetingService.pendingInvitesFor(alice)).thenReturn(List.of());

        mvc.perform(get("/calendar"))
                .andExpect(status().isOk())
                .andExpect(view().name("calendar"))
                .andExpect(model().attribute("user", alice))
                .andExpect(model().attributeExists("meetings", "pendingInvites"))
                .andExpect(model().attribute("icalHttpUrl",
                        "http://localhost:8080/ical/" + alice.getIcalToken() + ".ics"))
                .andExpect(model().attribute("icalWebcalUrl",
                        "webcal://localhost:8080/ical/" + alice.getIcalToken() + ".ics"));
    }
}
