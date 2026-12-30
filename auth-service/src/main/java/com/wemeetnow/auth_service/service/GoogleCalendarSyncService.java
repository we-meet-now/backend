package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriUtils;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
public class GoogleCalendarSyncService {
    private static final String EVENTS_URL = "https://www.googleapis.com/calendar/v3/calendars/primary/events";
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final GoogleCalendarConnectionRepository connections;
    private final GoogleCalendarService calendar;
    private final WebClient client;
    private final String webhookUrl;
    private final SecureRandom random = new SecureRandom();

    public GoogleCalendarSyncService(JdbcTemplate jdbc, TransactionTemplate transactions,
            GoogleCalendarConnectionRepository connections, GoogleCalendarService calendar,
            WebClient.Builder client, @Value("${google.calendar.webhook-url:${GOOGLE_CALENDAR_WEBHOOK_URL:}}") String webhookUrl) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.connections = connections;
        this.calendar = calendar;
        this.client = client.clone()
                .codecs(config -> config.defaultCodecs().maxInMemorySize(GoogleCalendarService.MAX_GOOGLE_RESPONSE_BYTES))
                .build();
        this.webhookUrl = webhookUrl;
    }

    @Scheduled(fixedDelayString = "${google.calendar.sync-check-delay-ms:10000}")
    public void runScheduled() {
        List<Long> users;
        try {
            users = jdbc.queryForList("""
                    SELECT c.user_id FROM google_calendar_connection c
                    LEFT JOIN google_calendar_sync s ON s.user_id = c.user_id
                    WHERE c.refresh_token IS NOT NULL AND c.write_authorized = true
                    AND (s.user_id IS NULL OR s.next_sync_attempt_at IS NULL OR s.next_sync_attempt_at <= now())
                    AND (s.user_id IS NULL OR s.account_email <> c.google_email OR s.dirty = true
                         OR s.last_synced_at IS NULL OR s.last_synced_at < now() - interval '5 minutes'
                         OR (? AND (s.channel_expires_at IS NULL OR s.channel_expires_at < now() + interval '1 day')
                             AND (s.next_watch_attempt_at IS NULL OR s.next_watch_attempt_at <= now())))
                    """, Long.class, !webhookUrl.isBlank());
        } catch (RuntimeException ex) {
            log.warn("Google Calendar sync scheduler could not read sync state ({}).", ex.getClass().getSimpleName());
            return;
        }
        for (Long userId : users) {
            try {
                transactions.executeWithoutResult(status -> synchronizeLocked(userId));
            } catch (RuntimeException ex) {
                log.warn("Google Calendar sync failed (error type: {}).", ex.getClass().getSimpleName());
                try {
                    jdbc.update("""
                            INSERT INTO google_calendar_sync(user_id, account_email, next_sync_attempt_at)
                            SELECT user_id, google_email, now() + interval '5 minutes'
                            FROM google_calendar_connection WHERE user_id = ? AND google_email IS NOT NULL
                            ON CONFLICT (user_id) DO UPDATE SET next_sync_attempt_at = now() + interval '5 minutes'
                            """, userId);
                } catch (RuntimeException ignored) {
                    log.warn("Google Calendar sync retry could not be scheduled.");
                }
            }
        }
    }

    void synchronizeLocked(Long userId) {
        GoogleCalendarConnection connection = connections.findForUpdate(userId).orElse(null);
        if (connection == null || connection.getRefreshToken() == null || !connection.isWriteAuthorized()) return;
        jdbc.update("""
                INSERT INTO google_calendar_sync(user_id, account_email) VALUES (?, ?)
                ON CONFLICT (user_id) DO NOTHING
                """, userId, connection.getEmail());
        Map<String, Object> state = jdbc.queryForMap("SELECT * FROM google_calendar_sync WHERE user_id = ? FOR UPDATE", userId);
        if (!connection.getEmail().equals(state.get("account_email"))) {
            jdbc.update("DELETE FROM google_calendar_event WHERE user_id = ?", userId);
            jdbc.update("""
                    UPDATE google_calendar_sync SET account_email = ?, sync_token = NULL, channel_id = NULL,
                    channel_token_hash = NULL, resource_id = NULL, channel_expires_at = NULL, next_watch_attempt_at = NULL,
                    dirty = true, last_synced_at = NULL, next_sync_attempt_at = NULL WHERE user_id = ?
                    """, connection.getEmail(), userId);
            state = jdbc.queryForMap("SELECT * FROM google_calendar_sync WHERE user_id = ? FOR UPDATE", userId);
        }
        String accessToken = calendar.accessToken(connection);
        String token = (String) state.get("sync_token");
        SyncBatch batch;
        try {
            batch = fetchBatch(accessToken, token);
        } catch (WebClientResponseException.Gone ex) {
            batch = fetchBatch(accessToken, null);
            token = null;
        }
        if (token == null) jdbc.update("DELETE FROM google_calendar_event WHERE user_id = ?", userId);
        for (JsonNode event : batch.events()) {
            String id = event.path("id").asText("");
            if (id.isBlank() || id.length() > 1024) throw new IllegalStateException("Invalid Google event id");
            if ("cancelled".equals(event.path("status").asText()) && !event.hasNonNull("recurringEventId")) {
                jdbc.update("DELETE FROM google_calendar_event WHERE user_id = ? AND event_id = ?", userId, id);
            } else {
                jdbc.update("""
                        INSERT INTO google_calendar_event(user_id, event_id, event_data) VALUES (?, ?, ?)
                        ON CONFLICT (user_id, event_id) DO UPDATE SET event_data = EXCLUDED.event_data
                        """, userId, id, event.toString());
            }
        }
        jdbc.update("UPDATE google_calendar_sync SET sync_token = ?, dirty = false, last_synced_at = now(), next_sync_attempt_at = NULL WHERE user_id = ?",
                batch.nextToken(), userId);
        Object expires = state.get("channel_expires_at");
        Instant expiration = expires instanceof java.sql.Timestamp t ? t.toInstant()
                : expires instanceof java.time.OffsetDateTime t ? t.toInstant() : Instant.EPOCH;
        Object nextAttempt = state.get("next_watch_attempt_at");
        Instant retryAt = nextAttempt instanceof java.sql.Timestamp t ? t.toInstant()
                : nextAttempt instanceof java.time.OffsetDateTime t ? t.toInstant() : Instant.EPOCH;
        if (!webhookUrl.isBlank() && expiration.isBefore(Instant.now().plus(Duration.ofDays(1)))
                && !retryAt.isAfter(Instant.now())) {
            try {
                registerChannel(userId, accessToken);
            } catch (RuntimeException ex) {
                jdbc.update("UPDATE google_calendar_sync SET next_watch_attempt_at = now() + interval '5 minutes' WHERE user_id = ?", userId);
                log.warn("Google Calendar watch registration failed (error type: {}).", ex.getClass().getSimpleName());
            }
        }
    }

    private SyncBatch fetchBatch(String accessToken, String syncToken) {
        List<JsonNode> events = new ArrayList<>();
        String pageToken = null;
        do {
            String uri = EVENTS_URL + "?maxResults=100&showDeleted=true";
            if (syncToken != null) uri += "&syncToken=" + UriUtils.encode(syncToken, StandardCharsets.UTF_8);
            if (pageToken != null) uri += "&pageToken=" + UriUtils.encode(pageToken, StandardCharsets.UTF_8);
            JsonNode page = client.get().uri(URI.create(uri))
                    .headers(h -> h.setBearerAuth(accessToken)).retrieve().bodyToMono(JsonNode.class)
                    .block(Duration.ofSeconds(15));
            if (page == null || (page.has("items") && !page.path("items").isArray())) throw new IllegalStateException("Invalid sync page");
            page.path("items").forEach(events::add);
            pageToken = page.path("nextPageToken").asText(null);
            if (pageToken == null) {
                String next = page.path("nextSyncToken").asText("");
                if (next.isBlank()) throw new IllegalStateException("Missing sync token");
                return new SyncBatch(events, next);
            }
        } while (true);
    }

    private void registerChannel(Long userId, String accessToken) {
        URI address = URI.create(webhookUrl);
        if (!"https".equalsIgnoreCase(address.getScheme()) || address.getHost() == null
                || address.getUserInfo() != null || address.getFragment() != null) {
            throw new IllegalStateException("Invalid webhook URL");
        }
        String channelId = UUID.randomUUID().toString();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        JsonNode response = client.post().uri(EVENTS_URL + "/watch")
                .headers(h -> h.setBearerAuth(accessToken))
                .bodyValue(Map.of("id", channelId, "type", "web_hook", "address", webhookUrl, "token", token))
                .retrieve().bodyToMono(JsonNode.class).block(Duration.ofSeconds(15));
        if (response == null || !channelId.equals(response.path("id").asText())
                || response.path("resourceId").asText("").isBlank()) {
            throw new IllegalStateException("Invalid watch response");
        }
        long expiration;
        try {
            expiration = Long.parseLong(response.path("expiration").asText(""));
            if (Instant.ofEpochMilli(expiration).isBefore(Instant.now().plus(Duration.ofMinutes(1)))) {
                throw new IllegalStateException("Invalid watch expiration");
            }
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("Invalid watch expiration", ex);
        }
        jdbc.update("""
                UPDATE google_calendar_sync SET channel_id = ?, channel_token_hash = ?, resource_id = ?,
                channel_expires_at = ?, next_watch_attempt_at = NULL, dirty = true WHERE user_id = ?
                """, channelId, hash(token), response.path("resourceId").asText(),
                java.sql.Timestamp.from(Instant.ofEpochMilli(expiration)), userId);
    }

    public void notification(String channelId, String token, String resourceId, String resourceState) {
        if (channelId == null || token == null || resourceId == null || channelId.length() > 64
                || token.length() > 256 || resourceId.length() > 255
                || !("exists".equals(resourceState) || "sync".equals(resourceState))) return;
        var matches = jdbc.queryForList("""
                SELECT user_id, channel_token_hash, resource_id FROM google_calendar_sync
                WHERE channel_id = ? AND channel_expires_at > now()
                """, channelId);
        if (matches.size() != 1) return;
        Map<String, Object> channel = matches.get(0);
        String expected = (String) channel.get("channel_token_hash");
        if (expected == null || !resourceId.equals(channel.get("resource_id"))
                || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                        hash(token).getBytes(StandardCharsets.US_ASCII))) return;
        jdbc.update("UPDATE google_calendar_sync SET dirty = true WHERE user_id = ? AND channel_id = ?",
                channel.get("user_id"), channelId);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private record SyncBatch(List<JsonNode> events, String nextToken) {}
}
