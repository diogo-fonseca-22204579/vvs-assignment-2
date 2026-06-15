package com.example.meetings.controller;

import com.example.meetings.config.SecurityConfig;
import com.example.meetings.discover.DiscoveredEvent;
import com.example.meetings.discover.DiscoveryService;
import com.example.meetings.discover.EventProvider;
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

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/**
 * REST-level integration test for the discovery page and the "copy to calendar" action.
 */
@WebMvcTest(DiscoveryController.class)
@Import(SecurityConfig.class)
class DiscoveryControllerIT {

    @Autowired private MockMvc mvc;
    @MockBean private DiscoveryService discoveryService;
    @MockBean private MeetingService meetingService;
    @MockBean private UserService userService;

    private static EventProvider provider(String name, boolean configured) {
        EventProvider p = mock(EventProvider.class);
        when(p.name()).thenReturn(name);
        when(p.isConfigured()).thenReturn(configured);
        return p;
    }

    @Test
    void discoverRequiresAuthentication() throws Exception {
        mvc.perform(get("/discover"))
                .andExpect(status().is3xxRedirection());
    }

    @Test
    @WithMockUser
    void aQueryReturnsResultsFromTheDiscoveryService() throws Exception {
        EventProvider ticketmaster = provider("Ticketmaster", true);
        when(discoveryService.providers()).thenReturn(List.of(ticketmaster));
        when(discoveryService.search("jazz")).thenReturn(List.of(new DiscoveredEvent(
                "Ticketmaster", "1", "Jazz Night", "desc",
                Instant.parse("2030-07-01T20:00:00Z"), null, "http://x", "Coliseu")));

        mvc.perform(get("/discover").param("q", "jazz"))
                .andExpect(status().isOk())
                .andExpect(view().name("discover"))
                .andExpect(model().attribute("anyConfigured", true))
                .andExpect(model().attribute("results", hasSize(1)));
    }

    @Test
    @WithMockUser
    void withNoConfiguredProvidersTheSearchIsNotEvenAttempted() throws Exception {
        EventProvider ticketmaster = provider("Ticketmaster", false);
        when(discoveryService.providers()).thenReturn(List.of(ticketmaster));

        mvc.perform(get("/discover").param("q", "jazz"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("anyConfigured", false))
                .andExpect(model().attribute("results", hasSize(0)));

        verify(discoveryService, never()).search(anyString());
    }

    @Test
    @WithMockUser(username = "alice")
    void copyingADiscoveredEventAddsItToTheCalendarAndRedirects() throws Exception {
        User alice = new User("alice", "alice@example.pt", "hash");
        when(userService.requireByUsername("alice")).thenReturn(alice);

        mvc.perform(post("/discover/copy")
                        .param("source", "Ticketmaster")
                        .param("externalId", "1")
                        .param("title", "Jazz Night")
                        .param("start", "2030-07-01T20:00:00Z")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/calendar"));

        verify(meetingService).copyFromDiscovered(eq(alice), any(DiscoveredEvent.class));
    }
}
