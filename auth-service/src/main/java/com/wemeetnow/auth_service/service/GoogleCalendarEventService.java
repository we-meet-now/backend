package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.UpdateEventRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

@Service
public class GoogleCalendarEventService {
    private final GoogleCalendarConnectionRepository connections;
    private final GoogleCalendarService calendar;
    private final JdbcTemplate jdbc;
    private final WebClient client;
    private final ObjectMapper mapper;

    public GoogleCalendarEventService(GoogleCalendarConnectionRepository connections, GoogleCalendarService calendar,
            JdbcTemplate jdbc, WebClient.Builder client, ObjectMapper mapper) {
        this.connections = connections;
        this.calendar = calendar;
        this.jdbc = jdbc;
        this.client = client.clone()
                .codecs(config -> config.defaultCodecs().maxInMemorySize(GoogleCalendarService.MAX_GOOGLE_RESPONSE_BYTES))
                .build();
        this.mapper = mapper;
    }

    @Transactional
    public void update(Long userId, String eventId, UpdateEventRequest request) {
        Instant requestedAt = Instant.now();
        ObjectNode patch = validate(request);
        change(userId, eventId, requestedAt, patch, false);
    }

    @Transactional
    public void delete(Long userId, String eventId) {
        change(userId, eventId, Instant.now(), null, true);
    }

    private void change(Long userId, String eventId, Instant requestedAt, ObjectNode patch, boolean delete) {
        if (eventId == null || eventId.length() > 1024 || !eventId.matches("[A-Za-z0-9_-]+")) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        GoogleCalendarConnection connection = connections.findForUpdate(userId)
                .filter(c -> c.getRefreshToken() != null && c.isWriteAuthorized())
                .orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
        String accessToken = calendar.accessToken(connection);
        URI uri = URI.create(UriComponentsBuilder.fromUriString("https://www.googleapis.com/calendar/v3/calendars")
                .pathSegment("primary", "events", eventId).build().encode().toUriString());
        try {
            JsonNode latest = get(uri, accessToken);
            for (int attempt = 0; attempt < 3; attempt++) {
                if (latest == null || latest.path("etag").asText("").isBlank()) {
                    throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                }
                ensureNotNewer(latest, requestedAt);
                String etag = latest.path("etag").asText();
                try {
                    if (delete) {
                        client.delete().uri(uri).headers(h -> {
                            h.setBearerAuth(accessToken);
                            h.setIfMatch(etag);
                        }).retrieve().toBodilessEntity().block(Duration.ofSeconds(15));
                        if (latest.hasNonNull("recurringEventId")) {
                            ObjectNode cancelled = ((ObjectNode) latest).deepCopy();
                            cancelled.put("status", "cancelled");
                            save(userId, eventId, cancelled);
                        } else {
                            jdbc.update("DELETE FROM google_calendar_event WHERE user_id = ? AND event_id = ?", userId, eventId);
                        }
                    } else {
                        JsonNode result = client.method(HttpMethod.PATCH).uri(uri).headers(h -> {
                            h.setBearerAuth(accessToken);
                            h.setIfMatch(etag);
                        }).contentType(MediaType.APPLICATION_JSON).bodyValue(patch)
                                .retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(15));
                        if (result == null || !eventId.equals(result.path("id").asText())) {
                            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                        }
                        save(userId, eventId, result);
                    }
                    jdbc.update("UPDATE google_calendar_sync SET dirty = true WHERE user_id = ?", userId);
                    return;
                } catch (WebClientResponseException ex) {
                    if (ex.getStatusCode().value() != 412) throw ex;
                    latest = get(uri, accessToken);
                }
            }
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_CONFLICT);
        } catch (WebClientResponseException ex) {
            if (ex.getStatusCode().value() == 404 || ex.getStatusCode().value() == 410) {
                throw new CustomException(ErrorCode.GOOGLE_CALENDAR_EVENT_NOT_FOUND);
            }
            throw calendar.googleGetError(ex, "event-update");
        } catch (WebClientException | IllegalStateException ex) {
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        }
    }

    private JsonNode get(URI uri, String accessToken) {
        return client.get().uri(uri).headers(h -> h.setBearerAuth(accessToken))
                .retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(15));
    }

    private void ensureNotNewer(JsonNode event, Instant requestedAt) {
        try {
            String updated = event.path("updated").asText("");
            if (updated.isBlank() || Instant.parse(updated).isAfter(requestedAt)) {
                throw new CustomException(ErrorCode.GOOGLE_CALENDAR_CONFLICT);
            }
        } catch (DateTimeParseException ex) {
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_CONFLICT);
        }
    }

    private void save(Long userId, String eventId, JsonNode event) {
        jdbc.update("""
                INSERT INTO google_calendar_event(user_id, event_id, event_data) VALUES (?, ?, ?)
                ON CONFLICT (user_id, event_id) DO UPDATE SET event_data = EXCLUDED.event_data
                """, userId, eventId, event.toString());
    }

    private ObjectNode validate(UpdateEventRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()
                || request.title().length() > 1024 || request.start() == null || request.end() == null
                || request.start().length() > 100 || request.end().length() > 100) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        try {
            boolean valid = request.allDay()
                    ? LocalDate.parse(request.start()).isBefore(LocalDate.parse(request.end()))
                    : OffsetDateTime.parse(request.start()).toInstant().isBefore(OffsetDateTime.parse(request.end()).toInstant());
            if (!valid) throw new IllegalArgumentException();
        } catch (DateTimeParseException ex) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        } catch (IllegalArgumentException ex) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        String field = request.allDay() ? "date" : "dateTime";
        ObjectNode node = mapper.createObjectNode();
        node.put("summary", request.title());
        node.putObject("start").put(field, request.start());
        node.putObject("end").put(field, request.end());
        return node;
    }
}
