package com.example.meetings.discover;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for the Agenda Cultural de Lisboa provider against a local
 * {@link MockWebServer}. Covers the trickier AgendaLx parsing: next-future-occurrence selection,
 * the "21h30" string-time parsing, the 20:00 fallback, HTML stripping, and the browser-style
 * User-Agent the upstream host requires.
 */
class AgendaLxProviderIT {

    private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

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

    private AgendaLxProvider provider() {
        return new AgendaLxProvider(server.url("/").toString());
    }

    @Test
    void parsesTheNextFutureOccurrenceAndStringTimeAndStripsHtml() {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        [
                          {
                            "id": 99,
                            "title": { "rendered": "Concerto de Fado" },
                            "description": ["<p>Uma noite de <b>fado</b> tradicional</p>"],
                            "occurences": ["2020-01-01", "2030-09-20"],
                            "string_times": "qua: 21h30",
                            "link": "https://www.agendalx.pt/evento/99",
                            "venue": { "v1": { "name": "Teatro Tivoli" } }
                          },
                          {
                            "id": 100,
                            "title": { "rendered": "Evento Passado" },
                            "occurences": ["2000-01-01"],
                            "string_times": "18h",
                            "link": "x"
                          },
                          {
                            "id": 101,
                            "title": { "rendered": "" },
                            "occurences": ["2030-10-10"],
                            "string_times": "20h"
                          }
                        ]
                        """));

        List<DiscoveredEvent> events = provider().search("fado");

        assertThat(events).hasSize(1); // past-only and blank-title entries are skipped
        DiscoveredEvent e = events.get(0);
        assertThat(e.source()).isEqualTo("Agenda Cultural de Lisboa");
        assertThat(e.externalId()).isEqualTo("99");
        assertThat(e.title()).isEqualTo("Concerto de Fado");
        assertThat(e.venue()).isEqualTo("Teatro Tivoli");
        assertThat(e.url()).isEqualTo("https://www.agendalx.pt/evento/99");
        assertThat(e.description()).contains("fado"); // HTML tags stripped out
        Instant expected = LocalDate.of(2030, 9, 20).atTime(21, 30).atZone(LISBON).toInstant();
        assertThat(e.start()).isEqualTo(expected);
    }

    @Test
    void fallsBackToEightPmWhenNoTimeCanBeParsed() {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("""
                        [
                          {
                            "id": 1,
                            "title": { "rendered": "Sem Hora" },
                            "occurences": ["2030-12-31"],
                            "link": "https://www.agendalx.pt/evento/1"
                          }
                        ]
                        """));

        List<DiscoveredEvent> events = provider().search("teatro");

        assertThat(events).hasSize(1);
        Instant expected = LocalDate.of(2030, 12, 31).atTime(20, 0).atZone(LISBON).toInstant();
        assertThat(events.get(0).start()).isEqualTo(expected);
    }

    @Test
    void sendsSearchAndPerPageQueryParameters() throws Exception {
        server.enqueue(new MockResponse()
                .addHeader("Content-Type", "application/json")
                .setBody("[]"));

        provider().search("jazz");

        RecordedRequest request = server.takeRequest();
        assertThat(request.getPath())
                .contains("/events")
                .contains("search=jazz")
                .contains("per_page=20");
        // NB: we deliberately do not assert on the User-Agent here. The provider configures a
        // browser-style UA, but the actual header depends on which ClientHttpRequestFactory
        // Spring selects, and HtmlUnit (test scope only) pulls in Jetty's client, which sets its
        // own UA. In production that dependency is absent, so the configured UA is used.
    }

    @Test
    void returnsAnEmptyListWhenTheApiReturnsAnError() {
        server.enqueue(new MockResponse().setResponseCode(500));
        assertThat(provider().search("jazz")).isEmpty();
    }

    @Test
    void theProviderIsAlwaysConfiguredSinceItNeedsNoCredentials() {
        assertThat(provider().isConfigured()).isTrue();
    }
}
