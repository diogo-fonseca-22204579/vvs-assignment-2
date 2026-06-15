package com.example.meetings.discover;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for the Ticketmaster provider against a local {@link MockWebServer}.
 * It exercises the real HTTP + Jackson stack (the provider's RestClient actually performs the
 * request) without ever touching the live Ticketmaster API. The base URL is injected via the
 * constructor parameter added for testability.
 */
class TicketmasterProviderIT {

    private MockWebServer server;

    @BeforeEach
    void startServer() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        server.shutdown();
    }

    private TicketmasterProvider provider() {
        return new TicketmasterProvider("test-key", "PT", server.url("/").toString());
    }

    @Test
    void parsesEventsAndSkipsEntriesWithoutAStartDateTime() {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "_embedded": {
                            "events": [
                              {
                                "id": "G5v0Z9",
                                "name": "Jazz Night",
                                "url": "https://www.ticketmaster.pt/event/G5v0Z9",
                                "info": "An evening of jazz",
                                "dates": { "start": { "dateTime": "2030-07-01T20:00:00Z" } },
                                "_embedded": { "venues": [ { "name": "Coliseu dos Recreios" } ] }
                              },
                              {
                                "id": "TBA-1",
                                "name": "Date To Be Announced",
                                "dates": { "start": { } }
                              }
                            ]
                          }
                        }
                        """));

        List<DiscoveredEvent> events = provider().search("jazz");

        assertThat(events).hasSize(1); // the TBA event is dropped
        DiscoveredEvent e = events.get(0);
        assertThat(e.source()).isEqualTo("Ticketmaster");
        assertThat(e.externalId()).isEqualTo("G5v0Z9");
        assertThat(e.title()).isEqualTo("Jazz Night");
        assertThat(e.description()).isEqualTo("An evening of jazz");
        assertThat(e.venue()).isEqualTo("Coliseu dos Recreios");
        assertThat(e.url()).isEqualTo("https://www.ticketmaster.pt/event/G5v0Z9");
        assertThat(e.start()).isEqualTo(Instant.parse("2030-07-01T20:00:00Z"));
    }

    @Test
    void sendsKeywordApiKeySizeAndCountryAsQueryParameters() throws Exception {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("{\"_embedded\":{\"events\":[]}}"));

        provider().search("taylor swift");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath())
                .contains("/events.json")
                .contains("keyword=taylor")
                .contains("apikey=test-key")
                .contains("countryCode=PT")
                .contains("size=20");
    }

    @Test
    void omitsTheCountryFilterWhenItIsBlank() throws Exception {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("{\"_embedded\":{\"events\":[]}}"));

        new TicketmasterProvider("test-key", "", server.url("/").toString()).search("jazz");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath()).doesNotContain("countryCode");
    }

    @Test
    void returnsAnEmptyListWhenTheApiReturnsAnError() {
        server.enqueue(new MockResponse().setResponseCode(500));
        assertThat(provider().search("jazz")).isEmpty();
    }

    @Test
    void returnsAnEmptyListOnMalformedJson() {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("<<not json>>"));
        assertThat(provider().search("jazz")).isEmpty();
    }

    @Test
    void anUnconfiguredProviderNeverCallsTheApi() {
        TicketmasterProvider unconfigured =
                new TicketmasterProvider("", "PT", server.url("/").toString());

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThat(unconfigured.search("jazz")).isEmpty();
        assertThat(server.getRequestCount()).isZero();
    }
}
