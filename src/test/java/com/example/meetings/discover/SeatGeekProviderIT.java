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
 * Integration test for the SeatGeek provider against a local {@link MockWebServer}. Focuses on
 * the SeatGeek-specific parsing rules: {@code datetime_utc} (no zone designator) is interpreted
 * as UTC, and the title falls back to {@code short_title} when {@code title} is absent.
 */
class SeatGeekProviderIT {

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

    private SeatGeekProvider provider() {
        return new SeatGeekProvider("test-client", server.url("/").toString());
    }

    @Test
    void parsesEventsTreatingDatetimeUtcAsUtcAndFallingBackToShortTitle() {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        {
                          "events": [
                            {
                              "id": 123456,
                              "title": "Lakers vs Celtics",
                              "datetime_utc": "2030-08-15T02:30:00",
                              "url": "https://seatgeek.com/e/123456",
                              "description": "NBA game",
                              "venue": { "name": "Crypto Arena" }
                            },
                            {
                              "id": 789,
                              "title": null,
                              "short_title": "Fallback Title",
                              "datetime_utc": "2030-09-01T18:00:00",
                              "url": "https://seatgeek.com/e/789",
                              "venue": { "name": "Some Venue" }
                            },
                            {
                              "id": 1,
                              "title": "No Date",
                              "datetime_utc": null
                            }
                          ]
                        }
                        """));

        List<DiscoveredEvent> events = provider().search("basketball");

        assertThat(events).hasSize(2); // the dateless event is skipped

        DiscoveredEvent first = events.get(0);
        assertThat(first.source()).isEqualTo("SeatGeek");
        assertThat(first.externalId()).isEqualTo("123456");
        assertThat(first.title()).isEqualTo("Lakers vs Celtics");
        assertThat(first.venue()).isEqualTo("Crypto Arena");
        assertThat(first.start()).isEqualTo(Instant.parse("2030-08-15T02:30:00Z"));

        assertThat(events.get(1).title()).isEqualTo("Fallback Title"); // short_title fallback
    }

    @Test
    void sendsQueryClientIdAndPerPageParameters() throws Exception {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("{\"events\":[]}"));

        provider().search("lakers");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath())
                .contains("/events")
                .contains("q=lakers")
                .contains("client_id=test-client")
                .contains("per_page=20");
    }

    @Test
    void returnsAnEmptyListWhenTheApiReturnsAnError() {
        server.enqueue(new MockResponse().setResponseCode(401));
        assertThat(provider().search("lakers")).isEmpty();
    }

    @Test
    void anUnconfiguredProviderNeverCallsTheApi() {
        SeatGeekProvider unconfigured = new SeatGeekProvider("", server.url("/").toString());

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThat(unconfigured.search("lakers")).isEmpty();
        assertThat(server.getRequestCount()).isZero();
    }
}
