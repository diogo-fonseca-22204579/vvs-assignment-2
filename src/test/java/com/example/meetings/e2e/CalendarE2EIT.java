package com.example.meetings.e2e;

import com.example.meetings.discover.DiscoveredEvent;
import com.example.meetings.discover.DiscoveryService;
import com.example.meetings.discover.EventProvider;
import com.example.meetings.repository.MeetingParticipantRepository;
import com.example.meetings.repository.MeetingRepository;
import com.example.meetings.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.htmlunit.HtmlUnitDriver;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * End-to-end tests that drive the real application through a headless browser (Selenium's
 * HtmlUnitDriver). The app runs on a random port backed by a throwaway in-memory database
 * (profile "e2e"), so these tests cover the whole stack: HTTP, Spring Security form login + CSRF,
 * the controllers, the services, JPA and the Thymeleaf views.
 *
 * DiscoveryService is mocked so the one test that exercises /discover stays offline and
 * deterministic; everything else uses the real beans.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("e2e")
class CalendarE2EIT {

    @LocalServerPort private int port;

    @MockBean private DiscoveryService discoveryService;

    @Autowired private UserRepository userRepository;
    @Autowired private MeetingRepository meetingRepository;
    @Autowired private MeetingParticipantRepository participantRepository;

    private WebDriver driver;
    private String base;

    @BeforeEach
    void setUp() {
        // Start each test from a clean database (the context — and its DB — is shared).
        participantRepository.deleteAll();
        meetingRepository.deleteAll();
        userRepository.deleteAll();

        // JavaScript is enabled only so we can set <input type="datetime-local"> values reliably
        // via the DOM; the application itself ships no JavaScript.
        driver = new HtmlUnitDriver(true);
        base = "http://localhost:" + port;
    }

    @AfterEach
    void tearDown() {
        driver.quit();
    }

    // ----- helpers ---------------------------------------------------------

    private void register(String username, String password) {
        driver.get(base + "/register");
        driver.findElement(By.id("username")).sendKeys(username);
        driver.findElement(By.id("email")).sendKeys(username + "@example.pt");
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.cssSelector("button[type=submit]")).click();
    }

    private void login(String username, String password) {
        driver.get(base + "/login");
        driver.findElement(By.id("username")).sendKeys(username);
        driver.findElement(By.id("password")).sendKeys(password);
        driver.findElement(By.cssSelector("button[type=submit]")).click();
    }

    private void logout() {
        driver.findElement(By.xpath("//button[contains(text(),'Sign out')]")).click();
    }

    private void propose(String title, String start, String end, String invitees) {
        driver.get(base + "/meetings/new");
        driver.findElement(By.id("title")).sendKeys(title);
        // datetime-local widgets are awkward to type into headlessly, so set the value directly.
        setValue("start", start);
        setValue("end", end);
        if (!invitees.isEmpty()) {
            driver.findElement(By.id("invitees")).sendKeys(invitees);
        }
        // Click the "Propose" button specifically — the nav also has a "Sign out" submit button.
        driver.findElement(By.xpath("//button[text()='Propose']")).click();
    }

    private void setValue(String elementId, String value) {
        ((org.openqa.selenium.JavascriptExecutor) driver).executeScript(
                "document.getElementById(arguments[0]).value = arguments[1];", elementId, value);
    }

    private String page() {
        return driver.getPageSource();
    }

    // ----- tests -----------------------------------------------------------

    @Test
    void anUnauthenticatedVisitorIsRedirectedToLogin() {
        driver.get(base + "/calendar");
        assertThat(driver.getCurrentUrl()).contains("/login");
    }

    @Test
    void registeringThenLoggingInLandsOnTheCalendar() {
        register("alice", "secret123");
        assertThat(driver.getCurrentUrl()).contains("/login");

        login("alice", "secret123");

        assertThat(driver.getCurrentUrl()).endsWith("/calendar");
        assertThat(page()).contains("Your calendar");
    }

    @Test
    void proposingASoloMeetingShowsItAsConfirmed() {
        register("alice", "secret123");
        login("alice", "secret123");

        propose("Solo Lunch", "2030-05-01T12:00", "2030-05-01T13:00", "");

        assertThat(driver.getCurrentUrl()).endsWith("/calendar");
        assertThat(page())
                .contains("Solo Lunch")
                .contains("confirmed");
    }

    @Test
    void invitingAUserStartsTentativeAndBecomesConfirmedOnAccept() {
        register("alice", "secret123");
        register("bob", "secret123");

        login("alice", "secret123");
        propose("AliceBobSync", "2030-06-01T09:00", "2030-06-01T10:00", "bob");
        // For the organizer the meeting is tentative until bob accepts.
        assertThat(page()).contains("AliceBobSync").contains("tentative");
        logout();

        login("bob", "secret123");
        // Bob sees a pending invite and accepts it.
        assertThat(page()).contains("AliceBobSync").contains("Pending invites");
        driver.findElement(By.xpath("//button[text()='Accept']")).click();

        // After accepting, every participant has accepted → confirmed.
        assertThat(page()).contains("AliceBobSync").contains("confirmed");
    }

    @Test
    void decliningAnInviteRemovesItFromTheInviteesCalendar() {
        register("alice", "secret123");
        register("bob", "secret123");

        login("alice", "secret123");
        propose("UnwantedMeeting", "2030-06-02T09:00", "2030-06-02T10:00", "bob");
        logout();

        login("bob", "secret123");
        assertThat(page()).contains("UnwantedMeeting");
        driver.findElement(By.xpath("//button[text()='Decline']")).click();

        // The declined meeting drops off bob's calendar entirely.
        assertThat(page()).doesNotContain("UnwantedMeeting");
    }

    @Test
    void theCalendarPageShowsTheSubscribableIcalUrl() {
        register("alice", "secret123");
        login("alice", "secret123");

        assertThat(page())
                .contains("webcal://")
                .contains("/ical/")
                .contains(".ics");
    }

    @Test
    void aDiscoveredEventCanBeCopiedOntoTheCalendar() {
        register("alice", "secret123");
        login("alice", "secret123");

        EventProvider ticketmaster = org.mockito.Mockito.mock(EventProvider.class);
        when(ticketmaster.name()).thenReturn("Ticketmaster");
        when(ticketmaster.isConfigured()).thenReturn(true);
        when(discoveryService.providers()).thenReturn(List.of(ticketmaster));
        when(discoveryService.search("jazz")).thenReturn(List.of(new DiscoveredEvent(
                "Ticketmaster", "ext-1", "Jazz Night", "A cool show",
                Instant.parse("2030-07-01T20:00:00Z"), null,
                "https://example.com/jazz", "Coliseu")));

        driver.get(base + "/discover?q=jazz");
        assertThat(page()).contains("Jazz Night");

        driver.findElement(By.xpath("//button[text()='Copy to my calendar']")).click();

        assertThat(driver.getCurrentUrl()).endsWith("/calendar");
        assertThat(page()).contains("Jazz Night");
    }
}
