package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.UpdateEventRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GoogleCalendarEventServiceTest {
    private final GoogleCalendarConnectionRepository connections = mock(GoogleCalendarConnectionRepository.class);
    private final GoogleCalendarService calendar = mock(GoogleCalendarService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final GoogleCalendarConnection connection = new GoogleCalendarConnection(42L);

    private GoogleCalendarEventService service(java.util.function.Function<org.springframework.web.reactive.function.client.ClientRequest, Mono<ClientResponse>> responses) {
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findForUpdate(42L)).thenReturn(Optional.of(connection));
        when(calendar.accessToken(connection)).thenReturn("access");
        return new GoogleCalendarEventService(connections, calendar, jdbc,
                WebClient.builder().exchangeFunction(responses::apply), new ObjectMapper());
    }

    @Test
    void updatesGoogleWithEtagAndStoresReturnedEvent() {
        var service = service(request -> {
            if (request.method().name().equals("GET")) {
                return json(HttpStatus.OK, "{\"id\":\"event1\",\"etag\":\"\\\"v1\\\"\",\"updated\":\"2020-01-01T00:00:00Z\"}");
            }
            assertThat(request.headers().getFirst("If-Match")).isEqualTo("\"v1\"");
            return json(HttpStatus.OK, "{\"id\":\"event1\",\"summary\":\"new title\",\"description\":\"preserved\"}");
        });
        service.update(42L, "event1", new UpdateEventRequest("new title", "2026-03-01", "2026-03-02", true));
        verify(jdbc).update(contains("INSERT INTO google_calendar_event"), eq(42L), eq("event1"), contains("\"description\":\"preserved\""));
        verify(jdbc).update(contains("SET dirty = true"), eq(42L));
    }

    @Test
    void newerGoogleChangeWinsAfterPreconditionFailure() {
        AtomicInteger gets = new AtomicInteger();
        var service = service(request -> {
            if (request.method().name().equals("GET")) {
                String updated = gets.incrementAndGet() == 1 ? "2020-01-01T00:00:00Z" : "2100-01-01T00:00:00Z";
                return json(HttpStatus.OK, "{\"id\":\"event1\",\"etag\":\"\\\"v1\\\"\",\"updated\":\"" + updated + "\"}");
            }
            return json(HttpStatus.PRECONDITION_FAILED, "{}");
        });
        assertThatThrownBy(() -> service.update(42L, "event1", new UpdateEventRequest("new", "2026-03-01", "2026-03-02", true)))
                .isInstanceOfSatisfying(CustomException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GOOGLE_CALENDAR_CONFLICT));
        verify(jdbc, never()).update(contains("INSERT INTO google_calendar_event"), any(Object[].class));
    }

    @Test
    void rejectsInvalidInputAndUnconnectedUsers() {
        var service = service(request -> json(HttpStatus.OK, "{}"));
        assertThatThrownBy(() -> service.update(42L, "event", new UpdateEventRequest("title", "2026-03-02", "2026-03-01", true)))
                .isInstanceOfSatisfying(CustomException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        assertThatThrownBy(() -> service.delete(42L, "../bad"))
                .isInstanceOfSatisfying(CustomException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        when(connections.findForUpdate(42L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(42L, "event"))
                .isInstanceOfSatisfying(CustomException.class, ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
    }

    @Test
    void retriesPreconditionFailureWhenLocalRequestIsNewer() {
        AtomicInteger patches = new AtomicInteger();
        var service = service(request -> {
            if (request.method().name().equals("GET")) {
                return json(HttpStatus.OK, "{\"id\":\"event1\",\"etag\":\"\\\"v1\\\"\",\"updated\":\"2020-01-01T00:00:00Z\"}");
            }
            if (patches.incrementAndGet() == 1) return json(HttpStatus.PRECONDITION_FAILED, "{}");
            return json(HttpStatus.OK, "{\"id\":\"event1\",\"summary\":\"new\"}");
        });
        service.update(42L, "event1", new UpdateEventRequest("new", "2026-03-01", "2026-03-02", true));
        assertThat(patches).hasValue(2);
        verify(jdbc).update(contains("INSERT INTO google_calendar_event"), eq(42L), eq("event1"), contains("\"summary\":\"new\""));
    }

    @Test
    void deletingRecurringInstanceStoresCancellation() {
        var service = service(request -> request.method().name().equals("GET")
                ? json(HttpStatus.OK, "{\"id\":\"event1\",\"etag\":\"\\\"v1\\\"\",\"updated\":\"2020-01-01T00:00:00Z\",\"recurringEventId\":\"series\"}")
                : json(HttpStatus.NO_CONTENT, ""));
        service.delete(42L, "event1");
        verify(jdbc).update(contains("INSERT INTO google_calendar_event"), eq(42L), eq("event1"), contains("\"status\":\"cancelled\""));
    }

    private Mono<ClientResponse> json(HttpStatus status, String body) {
        return Mono.just(ClientResponse.create(status).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build());
    }
}
