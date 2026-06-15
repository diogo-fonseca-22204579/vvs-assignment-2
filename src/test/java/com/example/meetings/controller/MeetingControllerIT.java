package com.example.meetings.controller;

import com.example.meetings.config.SecurityConfig;
import com.example.meetings.model.InviteStatus;
import com.example.meetings.model.User;
import com.example.meetings.service.MeetingService;
import com.example.meetings.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * REST-level integration test for meeting proposal and invite responses, including
 * authentication enforcement and CSRF protection.
 */
@WebMvcTest(MeetingController.class)
@Import(SecurityConfig.class)
class MeetingControllerIT {

    @Autowired private MockMvc mvc;
    @MockBean private MeetingService meetingService;
    @MockBean private UserService userService;

    private User alice;

    @BeforeEach
    void setUp() {
        alice = new User("alice", "alice@example.pt", "hash");
        when(userService.requireByUsername("alice")).thenReturn(alice);
    }

    @Test
    void theProposeFormRequiresAuthentication() throws Exception {
        mvc.perform(get("/meetings/new"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    @WithMockUser(username = "alice")
    void theProposeFormRendersForAnAuthenticatedUser() throws Exception {
        mvc.perform(get("/meetings/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("propose"));
    }

    @Test
    @WithMockUser(username = "alice")
    void proposingAValidMeetingRedirectsToTheCalendar() throws Exception {
        mvc.perform(post("/meetings/new")
                        .param("title", "Sync")
                        .param("description", "agenda")
                        .param("start", "2030-05-01T09:00")
                        .param("end", "2030-05-01T10:00")
                        .param("invitees", "bob")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/calendar"));

        verify(meetingService).propose(eq(alice), eq("Sync"), eq("agenda"),
                any(Instant.class), any(Instant.class), eq(List.of("bob")));
    }

    @Test
    @WithMockUser(username = "alice")
    void anInvalidProposalReRendersTheFormWithAnError() throws Exception {
        doThrow(new IllegalArgumentException("End time must be after start time"))
                .when(meetingService).propose(any(), any(), any(), any(), any(), anyList());

        mvc.perform(post("/meetings/new")
                        .param("title", "Bad")
                        .param("start", "2030-05-01T10:00")
                        .param("end", "2030-05-01T09:00")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("propose"))
                .andExpect(model().attributeExists("error"));
    }

    @Test
    @WithMockUser(username = "alice")
    void respondingToAnInviteRedirectsToTheCalendar() throws Exception {
        mvc.perform(post("/meetings/5/respond")
                        .param("action", "accept")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/calendar"));

        verify(meetingService).respond(5L, alice, InviteStatus.ACCEPTED);
    }

    @Test
    @WithMockUser(username = "alice")
    void decliningMapsToTheDeclinedStatus() throws Exception {
        mvc.perform(post("/meetings/5/respond")
                        .param("action", "decline")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection());

        verify(meetingService).respond(5L, alice, InviteStatus.DECLINED);
    }
}
