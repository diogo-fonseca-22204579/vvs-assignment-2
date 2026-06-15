package com.example.meetings.discover;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the fan-out / merge logic. The providers are mocked, so these tests focus on
 * the orchestration: skipping unconfigured providers, de-duplicating across providers, and
 * sorting the merged results by start time.
 */
@ExtendWith(MockitoExtension.class)
class DiscoveryServiceTest {

    @Mock private EventProvider p1;
    @Mock private EventProvider p2;

    private static DiscoveredEvent event(String source, String id, String url, Instant start) {
        return new DiscoveredEvent(source, id, "title", "desc", start, null, url, "venue");
    }

    @Test
    void aBlankOrNullQueryReturnsNothingWithoutHittingProviders() {
        DiscoveryService service = new DiscoveryService(List.of(p1));

        assertThat(service.search(null)).isEmpty();
        assertThat(service.search("")).isEmpty();
        assertThat(service.search("   ")).isEmpty();
        verifyNoInteractions(p1);
    }

    @Test
    void unconfiguredProvidersAreSkipped() {
        when(p1.isConfigured()).thenReturn(false);
        DiscoveryService service = new DiscoveryService(List.of(p1));

        assertThat(service.search("jazz")).isEmpty();
        verify(p1, never()).search(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void resultsFromConfiguredProvidersAreMergedAndSortedByStart() {
        Instant later = Instant.parse("2030-01-02T00:00:00Z");
        Instant earlier = Instant.parse("2030-01-01T00:00:00Z");
        when(p1.isConfigured()).thenReturn(true);
        when(p2.isConfigured()).thenReturn(true);
        when(p1.search("q")).thenReturn(List.of(event("A", "1", "http://a/1", later)));
        when(p2.search("q")).thenReturn(List.of(event("B", "2", "http://b/2", earlier)));

        DiscoveryService service = new DiscoveryService(List.of(p1, p2));
        List<DiscoveredEvent> results = service.search("q");

        assertThat(results).extracting(DiscoveredEvent::start)
                .containsExactly(earlier, later); // sorted ascending
    }

    @Test
    void duplicateUrlsAreDeduplicatedAcrossProviders() {
        Instant t = Instant.parse("2030-01-01T00:00:00Z");
        when(p1.isConfigured()).thenReturn(true);
        when(p2.isConfigured()).thenReturn(true);
        when(p1.search("q")).thenReturn(List.of(event("A", "1", "http://same", t)));
        when(p2.search("q")).thenReturn(List.of(event("B", "9", "http://same", t.plusSeconds(60))));

        DiscoveryService service = new DiscoveryService(List.of(p1, p2));

        assertThat(service.search("q")).hasSize(1); // second event with the same URL dropped
    }

    @Test
    void whenUrlIsMissingDedupFallsBackToSourcePlusExternalId() {
        Instant t = Instant.parse("2030-01-01T00:00:00Z");
        when(p1.isConfigured()).thenReturn(true);
        // Same source + externalId, no URL → treated as the same event.
        when(p1.search("q")).thenReturn(List.of(
                event("Agenda", "42", null, t),
                event("Agenda", "42", null, t.plusSeconds(120))));

        DiscoveryService service = new DiscoveryService(List.of(p1));

        assertThat(service.search("q")).hasSize(1);
    }

    @Test
    void providersAccessorReturnsTheInjectedList() {
        DiscoveryService service = new DiscoveryService(List.of(p1, p2));
        assertThat(service.providers()).containsExactly(p1, p2);
    }
}
