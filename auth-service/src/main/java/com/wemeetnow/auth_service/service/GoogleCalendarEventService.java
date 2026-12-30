package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.CreateEventRequest;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.Event;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.Events;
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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GoogleCalendarEventService {
    private static final URI COLLECTION_URI =
            URI.create("https://www.googleapis.com/calendar/v3/calendars/primary/events");
    private static final DateTimeFormatter ICAL_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssVV", Locale.ROOT);
    private static final DateTimeFormatter INSTANCE_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT);
    private static final DateTimeFormatter INSTANCE_DATE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT).withZone(ZoneId.of("UTC"));
    private static final Map<String, DayOfWeek> WEEKDAYS = Map.of(
            "MO", DayOfWeek.MONDAY, "TU", DayOfWeek.TUESDAY, "WE", DayOfWeek.WEDNESDAY,
            "TH", DayOfWeek.THURSDAY, "FR", DayOfWeek.FRIDAY, "SA", DayOfWeek.SATURDAY,
            "SU", DayOfWeek.SUNDAY);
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

    public Events list(Long userId, int year, int month, String timezone) {
        YearMonth requested;
        ZoneId zone;
        try {
            if (year < 1900 || year > 2100 || timezone == null || timezone.length() > 100) {
                throw new IllegalArgumentException();
            }
            requested = YearMonth.of(year, month);
            zone = ZoneId.of(timezone);
        } catch (RuntimeException ex) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        connections.findById(userId)
                .filter(c -> c.getRefreshToken() != null && c.isWriteAuthorized())
                .orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));

        List<JsonNode> stored = jdbc.queryForList("""
                        SELECT event_id, event_data FROM google_calendar_event
                        WHERE user_id = ? ORDER BY event_id
                        """, userId).stream()
                .map(row -> {
                    try {
                        JsonNode event = mapper.readTree((String) row.get("event_data"));
                        if (event == null || !event.isObject()) throw new IllegalStateException();
                        ((ObjectNode) event).put("_stored_id", (String) row.get("event_id"));
                        return event;
                    } catch (Exception ex) {
                        throw new IllegalStateException("Invalid stored Google calendar event", ex);
                    }
                }).toList();

        Map<String, Event> visible = new LinkedHashMap<>();
        List<JsonNode> exceptions = new ArrayList<>();
        for (JsonNode event : stored) {
            if ("cancelled".equals(event.path("status").asText())) {
                if (event.hasNonNull("recurringEventId")) exceptions.add(event);
                continue;
            }
            if (event.hasNonNull("recurringEventId")) {
                exceptions.add(event);
            } else if (event.path("recurrence").isArray()) {
                expand(event, requested, zone).forEach(item -> visible.put(item.id(), item));
            } else {
                toEvent(event).filter(item -> overlaps(item, requested, zone))
                        .ifPresent(item -> visible.put(item.id(), item));
            }
        }
        for (JsonNode exception : exceptions) {
            String id = exception.path("_stored_id").asText();
            if ("cancelled".equals(exception.path("status").asText())) {
                visible.remove(id);
            } else {
                toEvent(exception).filter(item -> overlaps(item, requested, zone))
                        .ifPresent(item -> visible.put(item.id(), item));
            }
        }
        return new Events(List.copyOf(visible.values()));
    }

    @Transactional
    public Event create(Long userId, CreateEventRequest request) {
        ObjectNode body = validate(request == null ? null : request.title(),
                request == null ? null : request.start(), request == null ? null : request.end(),
                request != null && request.allDay());
        GoogleCalendarConnection connection = connected(userId);
        String accessToken = calendar.accessToken(connection);
        try {
            JsonNode result = client.post().uri(COLLECTION_URI).headers(h -> h.setBearerAuth(accessToken))
                    .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                    .retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(15));
            String eventId = result == null ? "" : result.path("id").asText("");
            if (eventId.isBlank()) throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
            save(userId, eventId, result);
            jdbc.update("UPDATE google_calendar_sync SET dirty = true WHERE user_id = ?", userId);
            return toEvent(result).orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR));
        } catch (WebClientResponseException ex) {
            throw calendar.googleGetError(ex, "event-create");
        } catch (WebClientException | IllegalStateException ex) {
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        }
    }

    @Transactional
    public void update(Long userId, String eventId, UpdateEventRequest request) {
        Instant requestedAt = Instant.now();
        ObjectNode patch = validate(request == null ? null : request.title(),
                request == null ? null : request.start(), request == null ? null : request.end(),
                request != null && request.allDay());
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
        GoogleCalendarConnection connection = connectedForUpdate(userId);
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

    private ObjectNode validate(String title, String start, String end, boolean allDay) {
        if (title == null || title.isBlank() || title.length() > 1024 || start == null || end == null
                || start.length() > 100 || end.length() > 100) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        try {
            boolean valid = allDay
                    ? LocalDate.parse(start).isBefore(LocalDate.parse(end))
                    : OffsetDateTime.parse(start).toInstant().isBefore(OffsetDateTime.parse(end).toInstant());
            if (!valid) throw new IllegalArgumentException();
        } catch (DateTimeParseException | IllegalArgumentException ex) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        String field = allDay ? "date" : "dateTime";
        ObjectNode node = mapper.createObjectNode();
        node.put("summary", title);
        node.putObject("start").put(field, start);
        node.putObject("end").put(field, end);
        return node;
    }

    private GoogleCalendarConnection connected(Long userId) {
        return connections.findById(userId)
                .filter(c -> c.getRefreshToken() != null && c.isWriteAuthorized())
                .orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
    }

    private GoogleCalendarConnection connectedForUpdate(Long userId) {
        return connections.findForUpdate(userId)
                .filter(c -> c.getRefreshToken() != null && c.isWriteAuthorized())
                .orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
    }

    private List<Event> expand(JsonNode event, YearMonth month, ZoneId viewZone) {
        JsonNode startNode = event.path("start");
        JsonNode endNode = event.path("end");
        boolean allDay = startNode.hasNonNull("date");
        String rule = null;
        for (JsonNode recurrence : event.path("recurrence")) {
            if (recurrence.asText().startsWith("RRULE:")) {
                rule = recurrence.asText().substring("RRULE:".length());
                break;
            }
        }
        if (rule == null) return List.of();
        Map<String, String> parts = Arrays.stream(rule.split(";"))
                .map(value -> value.split("=", 2)).filter(value -> value.length == 2)
                .collect(Collectors.toMap(value -> value[0].toUpperCase(Locale.ROOT), value -> value[1]));
        String frequency = parts.get("FREQ");
        int interval = parsePositiveInt(parts.get("INTERVAL"), 1);
        Integer count = parts.containsKey("COUNT") ? parsePositiveInt(parts.get("COUNT"), -1) : null;
        LocalDate until = untilDate(parts.get("UNTIL"));
        List<Event> result = new ArrayList<>();
        if (allDay) {
            LocalDate start = LocalDate.parse(startNode.path("date").asText());
            LocalDate end = LocalDate.parse(endNode.path("date").asText());
            int duration = (int) ChronoUnit.DAYS.between(start, end);
            int occurrences = 0;
            LocalDate candidate = start;
            LocalDate last = month.atEndOfMonth().plusDays(1);
            while (!candidate.isAfter(last) && (count == null || occurrences < count)) {
                if (matches(candidate, start, frequency, interval, parts)
                        && (until == null || !candidate.isAfter(until))) {
                    occurrences++;
                    if (!candidate.plusDays(duration).isBefore(month.atDay(1))
                            && candidate.isBefore(last)) {
                        String id = event.path("_stored_id").asText() + "_" + INSTANCE_DATE.format(candidate);
                        result.add(new Event(id, "내 캘린더",
                                event.path("summary").asText("(제목 없음)"),
                                candidate.toString(), candidate.plusDays(duration).toString(), true, true));
                    }
                }
                candidate = candidate.plusDays(1);
            }
        } else {
            ZoneId sourceZone = ZoneId.of(startNode.path("timeZone")
                    .asText(startNode.path("dateTime").asText("").contains("[")
                            ? "UTC" : OffsetDateTime.parse(startNode.path("dateTime").asText()).getOffset().getId()));
            ZonedDateTime start = ZonedDateTime.of(OffsetDateTime.parse(startNode.path("dateTime").asText())
                    .toLocalDateTime(), sourceZone);
            ZonedDateTime end = ZonedDateTime.of(OffsetDateTime.parse(endNode.path("dateTime").asText())
                    .toLocalDateTime(), sourceZone);
            Duration duration = Duration.between(start, end);
            int occurrences = 0;
            LocalDate candidate = start.toLocalDate();
            LocalDate last = month.atEndOfMonth().plusDays(1);
            while (!candidate.isAfter(last) && (count == null || occurrences < count)) {
                if (matches(candidate, start.toLocalDate(), frequency, interval, parts)
                        && (until == null || !candidate.isAfter(until))) {
                    occurrences++;
                    ZonedDateTime occurrence = ZonedDateTime.of(candidate,
                            start.toLocalTime(), sourceZone);
                    if (!occurrence.plus(duration).toInstant().isBefore(month.atDay(1).atStartOfDay(viewZone).toInstant())
                            && occurrence.toInstant().isBefore(last.atStartOfDay(viewZone).toInstant())) {
                        String id = event.path("_stored_id").asText() + "_" + INSTANCE_DATE_TIME.format(occurrence.toInstant());
                        result.add(new Event(id, "내 캘린더", event.path("summary").asText("(제목 없음)"),
                                occurrence.toOffsetDateTime().toString(),
                                occurrence.plus(duration).toOffsetDateTime().toString(), false, true));
                    }
                }
                candidate = candidate.plusDays(1);
            }
        }
        return result;
    }

    private boolean matches(LocalDate date, LocalDate start, String frequency, int interval,
            Map<String, String> rule) {
        if (frequency == null || date.isBefore(start)) return false;
        return switch (frequency) {
            case "DAILY" -> ChronoUnit.DAYS.between(start, date) % interval == 0;
            case "WEEKLY" -> {
                Set<DayOfWeek> days = rule.containsKey("BYDAY")
                        ? Arrays.stream(rule.get("BYDAY").split(",")).map(WEEKDAYS::get)
                                .filter(java.util.Objects::nonNull).collect(Collectors.toSet())
                        : Set.of(start.getDayOfWeek());
                DayOfWeek weekStart = WEEKDAYS.getOrDefault(rule.getOrDefault("WKST", "MO"), DayOfWeek.MONDAY);
                long startOffset = Math.floorMod(start.getDayOfWeek().getValue() - weekStart.getValue(), 7);
                long dateOffset = Math.floorMod(date.getDayOfWeek().getValue() - weekStart.getValue(), 7);
                long weeks = ChronoUnit.WEEKS.between(start.minusDays(startOffset), date.minusDays(dateOffset));
                yield weeks % interval == 0 && days.contains(date.getDayOfWeek());
            }
            case "MONTHLY" -> {
                long months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(date));
                Set<Integer> days = parseNumbers(rule.get("BYMONTHDAY"), start.getDayOfMonth());
                yield months % interval == 0 && days.contains(date.getDayOfMonth());
            }
            case "YEARLY" -> {
                long years = date.getYear() - start.getYear();
                Set<Integer> months = parseNumbers(rule.get("BYMONTH"), start.getMonthValue());
                Set<Integer> days = parseNumbers(rule.get("BYMONTHDAY"), start.getDayOfMonth());
                yield years % interval == 0 && months.contains(date.getMonthValue())
                        && days.contains(date.getDayOfMonth());
            }
            default -> date.equals(start);
        };
    }

    private Set<Integer> parseNumbers(String value, int fallback) {
        if (value == null || value.isBlank()) return Set.of(fallback);
        return Arrays.stream(value.split(",")).map(Integer::parseInt).collect(Collectors.toSet());
    }

    private int parsePositiveInt(String value, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private LocalDate untilDate(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            if (value.length() == 8) return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
            return Instant.from(ICAL_DATE_TIME.parse(value)).atZone(ZoneId.of("UTC")).toLocalDate();
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Invalid recurrence until value", ex);
        }
    }

    private java.util.Optional<Event> toEvent(JsonNode event) {
        JsonNode start = event.path("start");
        JsonNode end = event.path("end");
        boolean allDay = start.hasNonNull("date");
        String startValue = start.path(allDay ? "date" : "dateTime").asText("");
        String endValue = end.path(allDay ? "date" : "dateTime").asText("");
        if (startValue.isBlank() || endValue.isBlank() || "cancelled".equals(event.path("status").asText())) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Event(event.path("_stored_id").asText(event.path("id").asText()),
                "내 캘린더", event.path("summary").asText("(제목 없음)"),
                startValue, endValue, allDay, true));
    }

    private boolean overlaps(Event event, YearMonth month, ZoneId zone) {
        Instant monthStart = month.atDay(1).atStartOfDay(zone).toInstant();
        Instant monthEnd = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
        if (event.allDay()) {
            Instant start = LocalDate.parse(event.start()).atStartOfDay(zone).toInstant();
            Instant end = LocalDate.parse(event.end()).atStartOfDay(zone).toInstant();
            return start.isBefore(monthEnd) && end.isAfter(monthStart);
        }
        return OffsetDateTime.parse(event.start()).toInstant().isBefore(monthEnd)
                && OffsetDateTime.parse(event.end()).toInstant().isAfter(monthStart);
    }
}
