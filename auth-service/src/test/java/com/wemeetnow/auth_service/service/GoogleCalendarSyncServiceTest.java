package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.codec.HttpMessageWriter;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.client.reactive.MockClientHttpRequest;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.reactive.function.BodyInserter;
import org.springframework.web.reactive.function.client.ExchangeStrategies;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GoogleCalendarSyncServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final GoogleCalendarConnectionRepository connections = mock(GoogleCalendarConnectionRepository.class);
    private final GoogleCalendarService calendar = mock(GoogleCalendarService.class);
    private final GoogleCalendarConnection connection = new GoogleCalendarConnection(42L);
    private final List<String> urls = new ArrayList<>();

    private GoogleCalendarSyncService service(java.util.function.Function<String, Mono<ClientResponse>> responses, String syncToken) {
        connection.setEmail("test@example.com");
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findForUpdate(42L)).thenReturn(Optional.of(connection));
        when(calendar.accessToken(connection)).thenReturn("access");
        Map<String, Object> state = new HashMap<>();
        state.put("account_email", "test@example.com");
        state.put("sync_token", syncToken);
        state.put("channel_expires_at", Timestamp.from(Instant.now().plusSeconds(172800)));
        when(jdbc.queryForMap(anyString(), eq(42L))).thenReturn(state);
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            urls.add(request.url().toString());
            return responses.apply(request.url().toString());
        });
        return new GoogleCalendarSyncService(jdbc, mock(TransactionTemplate.class), connections, calendar, client, "");
    }

    @Test
    void appliesAllPagesBeforeAdvancingTokenAndPreservesRecurringExceptions() {
        var service = service(url -> url.contains("pageToken=")
                ? json(HttpStatus.OK, "{\"nextSyncToken\":\"new-token\",\"items\":[{\"id\":\"instance\",\"status\":\"cancelled\",\"recurringEventId\":\"series\"}]}")
                : json(HttpStatus.OK, "{\"nextPageToken\":\"next+/=\",\"items\":[{\"id\":\"removed\",\"status\":\"cancelled\"},{\"id\":\"one\",\"summary\":\"meeting\"}]}"),
                "old+/=");

        service.synchronizeLocked(42L);

        assertThat(urls).hasSize(2).allMatch(url -> url.contains("syncToken=old%2B%2F%3D")
                && url.contains("maxResults=100"));
        assertThat(urls.get(1)).contains("pageToken=next%2B%2F%3D");
        verify(jdbc).update(contains("DELETE FROM google_calendar_event WHERE user_id = ? AND event_id = ?"), eq(42L), eq("removed"));
        verify(jdbc).update(contains("INSERT INTO google_calendar_event"), eq(42L), eq("instance"), contains("\"recurringEventId\":\"series\""));
        verify(jdbc).update(contains("SET sync_token = ?"), eq("new-token"), eq(42L));
        verify(jdbc, never()).update(eq("DELETE FROM google_calendar_event WHERE user_id = ?"), eq(42L));
    }

    @Test
    void failedPageDoesNotReplaceDataOrAdvanceToken() {
        var service = service(url -> url.contains("pageToken=")
                ? json(HttpStatus.INTERNAL_SERVER_ERROR, "{}")
                : json(HttpStatus.OK, "{\"nextPageToken\":\"next\",\"items\":[{\"id\":\"first\"}]}"), null);

        assertThatThrownBy(() -> service.synchronizeLocked(42L)).isInstanceOf(RuntimeException.class);
        verify(jdbc, never()).update(contains("DELETE FROM google_calendar_event"), any(Object[].class));
        verify(jdbc, never()).update(contains("INSERT INTO google_calendar_event"), any(Object[].class));
        verify(jdbc, never()).update(contains("SET sync_token = ?"), any(Object[].class));
    }

    @Test
    void expiredTokenTriggersFullResyncOnlyAfterSuccessfulFetch() {
        var service = service(url -> url.contains("syncToken=")
                ? json(HttpStatus.GONE, "{}")
                : json(HttpStatus.OK, "{\"nextSyncToken\":\"fresh\",\"items\":[{\"id\":\"new\"}]}"), "expired");

        service.synchronizeLocked(42L);

        assertThat(urls).hasSize(2);
        verify(jdbc).update(eq("DELETE FROM google_calendar_event WHERE user_id = ?"), eq(42L));
        verify(jdbc).update(contains("SET sync_token = ?"), eq("fresh"), eq(42L));
    }

    @Test
    void rejectsWebhookWithoutMatchingChannelTokenAndResource() {
        var service = service(url -> json(HttpStatus.OK, "{}"), null);
        when(jdbc.queryForList(contains("channel_id = ?"), eq("channel")))
                .thenReturn(List.of(Map.of("user_id", 42L, "resource_id", "resource",
                        "channel_token_hash", "2bb80d537b1da3e38bd30361aa855686bde0eacd7162fef6a25fe97bf527a25b")));

        service.notification("channel", "wrong", "resource", "exists");
        service.notification("channel", "secret", "wrong-resource", "exists");
        verify(jdbc, never()).update(contains("SET dirty = true"), any(Object[].class));
        service.notification("channel", "secret", "resource", "exists");
        verify(jdbc).update(contains("SET dirty = true"), eq(42L), eq("channel"));
    }

    @Test
    void registersWatchWithStringExpirationAndStoresOnlyTokenHash() {
        connection.setEmail("test@example.com");
        connection.setRefreshToken("encrypted");
        connection.setWriteAuthorized(true);
        when(connections.findForUpdate(42L)).thenReturn(Optional.of(connection));
        when(calendar.accessToken(connection)).thenReturn("access");
        when(jdbc.queryForMap(anyString(), eq(42L))).thenReturn(Map.of("account_email", "test@example.com"));
        var objectMapper = new ObjectMapper();
        var rawToken = new java.util.concurrent.atomic.AtomicReference<String>();
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            if (!request.url().getPath().endsWith("/watch")) {
                return json(HttpStatus.OK, "{\"nextSyncToken\":\"sync\",\"items\":[]}");
            }
            var output = new MockClientHttpRequest(request.method(), request.url());
            BodyInserter.Context context = new BodyInserter.Context() {
                public List<HttpMessageWriter<?>> messageWriters() { return ExchangeStrategies.withDefaults().messageWriters(); }
                public Optional<ServerHttpRequest> serverRequest() { return Optional.empty(); }
                public Map<String, Object> hints() { return Map.of(); }
            };
            return request.body().insert(output, context).then(Mono.defer(output::getBodyAsString)).flatMap(body -> {
                try {
                    var sent = objectMapper.readTree(body);
                    assertThat(sent.path("address").asText()).isEqualTo("https://example.com/webhook");
                    rawToken.set(sent.path("token").asText());
                    return json(HttpStatus.OK, "{\"id\":\"" + sent.path("id").asText()
                            + "\",\"resourceId\":\"resource\",\"expiration\":\""
                            + Instant.now().plusSeconds(86400 * 7).toEpochMilli() + "\"}");
                } catch (Exception ex) {
                    return Mono.error(ex);
                }
            });
        });
        var service = new GoogleCalendarSyncService(jdbc, mock(TransactionTemplate.class), connections, calendar,
                client, "https://example.com/webhook");

        service.synchronizeLocked(42L);

        var tokenHash = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(contains("SET channel_id = ?"), anyString(), tokenHash.capture(),
                eq("resource"), any(Timestamp.class), eq(42L));
        assertThat(tokenHash.getValue()).hasSize(64).doesNotContain(rawToken.get());
    }

    private Mono<ClientResponse> json(HttpStatus status, String body) {
        return Mono.just(ClientResponse.create(status).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build());
    }
}
