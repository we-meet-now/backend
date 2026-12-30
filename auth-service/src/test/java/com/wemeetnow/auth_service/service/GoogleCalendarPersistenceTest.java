package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.CreateEventRequest;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GoogleCalendarPersistenceTest {
    private final GoogleCalendarConnectionRepository connections = mock(GoogleCalendarConnectionRepository.class);
    private final GoogleCalendarService calendar = mock(GoogleCalendarService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final GoogleCalendarConnection connection = new GoogleCalendarConnection(42L);

    @Test
    void createsEventInGoogleAndPersistsReturnedEvent() {
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findById(42L)).thenReturn(Optional.of(connection));
        when(calendar.accessToken(connection)).thenReturn("access");
        WebClient.Builder client = WebClient.builder().exchangeFunction(request ->
                json("""
                        {"id":"created","summary":"new","start":{"date":"2026-03-01"},
                        "end":{"date":"2026-03-02"}}
                        """));
        var service = new GoogleCalendarEventService(connections, calendar, jdbc, client, new ObjectMapper());

        var created = service.create(42L,
                new CreateEventRequest("new", "2026-03-01", "2026-03-02", true));

        assertThat(created.id()).isEqualTo("created");
        verify(jdbc).update(contains("INSERT INTO google_calendar_event"),
                eq(42L), eq("created"), contains("\"summary\":\"new\""));
        verify(jdbc).update(contains("SET dirty = true"), eq(42L));
    }

    @Test
    void listsPersistedEventsAndExpandsWeeklyRecurrence() {
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findById(42L)).thenReturn(Optional.of(connection));
        when(jdbc.queryForList(contains("google_calendar_event"), eq(42L))).thenReturn(List.of(
                Map.of("event_id", "once", "event_data",
                        "{\"id\":\"once\",\"summary\":\"once\",\"start\":{\"date\":\"2026-03-10\"},\"end\":{\"date\":\"2026-03-11\"}}"),
                Map.of("event_id", "series", "event_data", """
                        {"id":"series","summary":"weekly","start":{"date":"2026-03-03"},
                         "end":{"date":"2026-03-04"},"recurrence":["RRULE:FREQ=WEEKLY;COUNT=3;BYDAY=TU"]}
                        """)));
        var service = new GoogleCalendarEventService(connections, calendar, jdbc,
                WebClient.builder(), new ObjectMapper());

        var events = service.list(42L, 2026, 3, "Asia/Seoul").events();

        assertThat(events).extracting(event -> event.id())
                .containsExactly("once", "series_20260303", "series_20260310", "series_20260317");
    }

    @Test
    void appliesStoredCancellationToRecurringOccurrence() {
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findById(42L)).thenReturn(Optional.of(connection));
        when(jdbc.queryForList(contains("google_calendar_event"), eq(42L))).thenReturn(List.of(
                Map.of("event_id", "series", "event_data", """
                        {"id":"series","summary":"weekly","start":{"date":"2026-03-01"},
                         "end":{"date":"2026-03-02"},"recurrence":["RRULE:FREQ=WEEKLY;COUNT=2;BYDAY=SU"]}
                        """),
                Map.of("event_id", "series_20260308", "event_data", """
                        {"id":"series_20260308","status":"cancelled","recurringEventId":"series",
                         "originalStartTime":{"date":"2026-03-08"}}
                        """)));
        var service = new GoogleCalendarEventService(connections, calendar, jdbc,
                WebClient.builder(), new ObjectMapper());

        var events = service.list(42L, 2026, 3, "Asia/Seoul").events();

        assertThat(events).extracting(event -> event.id()).containsExactly("series_20260301");
    }

    private Mono<ClientResponse> json(String body) {
        return Mono.just(ClientResponse.create(HttpStatus.OK)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build());
    }
}
