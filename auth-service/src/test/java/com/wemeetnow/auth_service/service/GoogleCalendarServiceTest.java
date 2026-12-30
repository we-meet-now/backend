package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.ConnectRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GoogleCalendarServiceTest {
    @Test
    void acceptsUppercaseConfigurationAndRequestsGoogleAccountSelection() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var states = mock(GoogleCalendarStateService.class);
        new ApplicationContextRunner()
                .withBean(GoogleCalendarConnectionRepository.class, () -> repository)
                .withBean(GoogleCalendarStateService.class, () -> states)
                .withBean(WebClient.Builder.class, WebClient::builder)
                .withBean(GoogleCalendarService.class)
                .withPropertyValues("GOOGLE_CALENDAR_CLIENT_ID=client",
                        "GOOGLE_CALENDAR_CLIENT_SECRET=secret",
                        "GOOGLE_CALENDAR_REDIRECT_URI=https://example.com/calendar",
                        "GOOGLE_CALENDAR_ENCRYPTION_KEY=" + Base64.getEncoder().encodeToString(new byte[32]))
                .run(context -> {
                    var service = context.getBean(GoogleCalendarService.class);
                    assertThat(service.authorize(42L).url()).contains("prompt=select_account%20consent");
                    verify(states).begin(eq(42L), anyString());
                });
    }

    @Test
    void reportsMissingGoogleConfiguration() {
        var service = new GoogleCalendarService(mock(GoogleCalendarConnectionRepository.class),
                mock(GoogleCalendarStateService.class), WebClient.builder(), "", "", "", "");
        assertThatThrownBy(() -> service.authorize(42L))
                .isInstanceOfSatisfying(CustomException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.GOOGLE_CALENDAR_CONFIGURATION_ERROR));
    }

    @Test
    void connectsAndLoadsAllPagesForTheRequestedMonth() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var states = mock(GoogleCalendarStateService.class);
        var connection = new GoogleCalendarConnection(42L);
        when(repository.findById(42L)).thenReturn(Optional.of(connection));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        List<String> urls = new ArrayList<>();
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            String url = request.url().toString();
            urls.add(url);
            String json;
            if (url.contains("oauth2.googleapis.com/token")) {
                json = "{\"access_token\":\"access\",\"refresh_token\":\"secret-refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar https://www.googleapis.com/auth/userinfo.email\"}";
            } else if (url.contains("/userinfo")) {
                json = "{\"email\":\"test@example.com\",\"verified_email\":true}";
            } else if (url.contains("calendarList")) {
                json = "{\"items\":[{\"id\":\"test@example.com\",\"summary\":\"내 캘린더\"}]}";
            } else if (url.contains("pageToken=next%2B%2F%3D")) {
                json = "{\"items\":[{\"id\":\"2\",\"summary\":\"종일\",\"start\":{\"date\":\"2026-03-02\"},\"end\":{\"date\":\"2026-03-03\"}}]}";
            } else {
                json = "{\"nextPageToken\":\"next+/=\",\"items\":[{\"id\":\"1\",\"summary\":\"회의\",\"start\":{\"dateTime\":\"2026-03-01T10:00:00+09:00\"},\"end\":{\"dateTime\":\"2026-03-01T11:00:00+09:00\"}}]}";
            }
            return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(json).build());
        });
        var service = new GoogleCalendarService(repository, states, client, "client", "secret",
                "https://example.com/calendar", Base64.getEncoder().encodeToString(new byte[32]));

        assertThat(service.connect(42L, new ConnectRequest("code", "state")).email()).isEqualTo("test@example.com");
        verify(states).consume(42L, "state");
        assertThat(connection.getRefreshToken()).doesNotContain("secret-refresh");
        var events = service.events(42L, 2026, 3, "Asia/Seoul").events();
        assertThat(events).extracting("title").containsExactly("회의", "종일");
        assertThat(events.get(1).allDay()).isTrue();
        assertThat(urls).anyMatch(url -> url.contains("timeMin=2026-02-28T15:00:00Z")
                && url.contains("timeMax=2026-03-31T15:00:00Z"));
        assertThat(urls).anyMatch(url -> url.contains("pageToken=next%2B%2F%3D"));
    }

    @Test
    void loadsMultipleCalendarsConcurrentlyAndPreservesAllPages() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var connection = new GoogleCalendarConnection(42L);
        when(repository.findById(42L)).thenReturn(Optional.of(connection));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        var inFlight = new AtomicInteger();
        var maxInFlight = new AtomicInteger();
        var eventUrls = new ConcurrentLinkedQueue<String>();
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            String url = request.url().toString();
            if (url.contains("oauth2.googleapis.com/token")) {
                return json(HttpStatus.OK, "{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar\"}");
            }
            if (url.contains("/userinfo")) {
                return json(HttpStatus.OK, "{\"email\":\"test@example.com\",\"verified_email\":true}");
            }
            if (url.contains("calendarList")) {
                return json(HttpStatus.OK, url.contains("pageToken=calnext")
                        ? "{\"items\":[{\"id\":\"c3\"},{\"id\":\"c4\"},{\"id\":\"c5\"}]}"
                        : "{\"nextPageToken\":\"calnext\",\"items\":[{\"id\":\"c0\"},{\"id\":\"c1\"},{\"id\":\"c2\"}]}");
            }
            return Mono.defer(() -> {
                eventUrls.add(url);
                int current = inFlight.incrementAndGet();
                maxInFlight.accumulateAndGet(current, Math::max);
                String calendar = request.url().getPath().split("/")[4];
                boolean secondPage = url.contains("pageToken=eventnext");
                String next = calendar.equals("c0") && !secondPage ? "\"nextPageToken\":\"eventnext\"," : "";
                String id = calendar + (secondPage ? "-second" : "-first");
                String body = "{" + next + "\"items\":[{\"id\":\"" + id
                        + "\",\"summary\":\"" + id
                        + "\",\"start\":{\"date\":\"2026-12-01\"},\"end\":{\"date\":\"2026-12-02\"}}]}";
                return Mono.delay(Duration.ofMillis(50)).flatMap(ignored -> {
                    inFlight.decrementAndGet();
                    return json(HttpStatus.OK, body);
                });
            });
        });
        var service = new GoogleCalendarService(repository, mock(GoogleCalendarStateService.class), client,
                "client", "secret", "https://example.com/calendar", Base64.getEncoder().encodeToString(new byte[32]));
        service.connect(42L, new ConnectRequest("code", "state"));

        var result = service.events(42L, 2026, 12, "Asia/Seoul").events();

        assertThat(result).extracting("id").containsExactly(
                "c0-first", "c0-second", "c1-first", "c2-first", "c3-first", "c4-first", "c5-first");
        assertThat(maxInFlight.get()).isBetween(2, 4);
        assertThat(eventUrls).hasSize(7).allMatch(url -> url.contains("timeMin=2026-11-30T15:00:00Z")
                && url.contains("timeMax=2026-12-31T15:00:00Z")
                && url.contains("maxResults=2500") && url.contains("fields="));
    }

    @Test
    void failsInsteadOfReturningPartialEventsWhenOneCalendarFails() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var connection = new GoogleCalendarConnection(42L);
        when(repository.findById(42L)).thenReturn(Optional.of(connection));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            String url = request.url().toString();
            if (url.contains("oauth2.googleapis.com/token")) {
                return json(HttpStatus.OK, "{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar\"}");
            }
            if (url.contains("/userinfo")) {
                return json(HttpStatus.OK, "{\"email\":\"test@example.com\",\"verified_email\":true}");
            }
            if (url.contains("calendarList")) {
                return json(HttpStatus.OK, "{\"items\":[{\"id\":\"good\"},{\"id\":\"bad\"}]}");
            }
            if (url.contains("/bad/events")) {
                return json(HttpStatus.FORBIDDEN, "{\"error\":{\"details\":[{\"reason\":\"SERVICE_DISABLED\"}]}}");
            }
            return json(HttpStatus.OK, "{\"items\":[{\"id\":\"event\",\"start\":{\"date\":\"2026-12-01\"},\"end\":{\"date\":\"2026-12-02\"}}]}");
        });
        var service = new GoogleCalendarService(repository, mock(GoogleCalendarStateService.class), client,
                "client", "secret", "https://example.com/calendar", Base64.getEncoder().encodeToString(new byte[32]));
        service.connect(42L, new ConnectRequest("code", "state"));
        assertThatThrownBy(() -> service.events(42L, 2026, 12, "Asia/Seoul"))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.GOOGLE_CALENDAR_API_DISABLED));
    }

    private Mono<ClientResponse> json(HttpStatus status, String body) {
        return Mono.just(ClientResponse.create(status).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build());
    }

    @Test
    void rejectsInvalidInputAndMissingConnection() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var service = new GoogleCalendarService(repository, mock(GoogleCalendarStateService.class),
                WebClient.builder(), "", "", "", "");
        assertThatThrownBy(() -> service.events(1L, 2026, 13, "Asia/Seoul"))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        assertThatThrownBy(() -> service.events(1L, 2026, 1, "Asia/Seoul"))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
    }

    @Test
    void reportsOAuthClientAndAuthorizationCodeErrorsWithoutSavingTokens() {
        assertConnectError(HttpStatus.UNAUTHORIZED, "{\"error\":\"invalid_client\"}", ErrorCode.GOOGLE_OAUTH_CLIENT_ERROR);
        assertConnectError(HttpStatus.BAD_REQUEST, "{\"error\":\"invalid_grant\"}", ErrorCode.GOOGLE_OAUTH_CODE_INVALID);
    }

    @Test
    void rejectsMissingCalendarConsentOrOfflineAccess() {
        assertConnectError(HttpStatus.OK,
                "{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/userinfo.email\"}",
                ErrorCode.GOOGLE_CALENDAR_SCOPE_MISSING);
        assertConnectError(HttpStatus.OK,
                "{\"access_token\":\"access\",\"scope\":\"https://www.googleapis.com/auth/calendar\"}",
                ErrorCode.GOOGLE_OAUTH_REFRESH_TOKEN_MISSING);
    }

    @Test
    void distinguishesCalendarApiDisabledFromPermissionAndQuotaErrors() {
        assertCalendarError(HttpStatus.FORBIDDEN,
                "{\"error\":{\"status\":\"PERMISSION_DENIED\",\"details\":[{\"reason\":\"SERVICE_DISABLED\"}]}}",
                ErrorCode.GOOGLE_CALENDAR_API_DISABLED);
        assertCalendarError(HttpStatus.FORBIDDEN,
                "{\"error\":{\"errors\":[{\"reason\":\"insufficientPermissions\"}]}}",
                ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED);
        assertCalendarError(HttpStatus.FORBIDDEN,
                "{\"error\":{\"errors\":[{\"reason\":\"userRateLimitExceeded\"}]}}",
                ErrorCode.GOOGLE_CALENDAR_RATE_LIMITED);
        assertCalendarError(HttpStatus.FORBIDDEN, "{\"error\":{\"status\":\"PERMISSION_DENIED\"}}",
                ErrorCode.GOOGLE_CALENDAR_ERROR);
        assertCalendarError(HttpStatus.FORBIDDEN, "", ErrorCode.GOOGLE_CALENDAR_ERROR);
        assertCalendarError(HttpStatus.OK, "", ErrorCode.GOOGLE_CALENDAR_ERROR);
    }

    private void assertCalendarError(HttpStatus status, String errorBody, ErrorCode expected) {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var connection = new GoogleCalendarConnection(42L);
        when(repository.findById(42L)).thenReturn(Optional.of(connection));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> {
            String url = request.url().toString();
            if (url.contains("oauth2.googleapis.com/token")) {
                return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .body("{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"scope\":\"https://www.googleapis.com/auth/calendar\"}").build());
            }
            if (url.contains("/userinfo")) {
                return Mono.just(ClientResponse.create(HttpStatus.OK).header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                        .body("{\"email\":\"test@example.com\",\"verified_email\":true}").build());
            }
            return Mono.just(ClientResponse.create(status).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(errorBody).build());
        });
        var service = new GoogleCalendarService(repository, mock(GoogleCalendarStateService.class), client,
                "client", "secret", "https://example.com/calendar", Base64.getEncoder().encodeToString(new byte[32]));
        service.connect(42L, new ConnectRequest("code", "state"));
        assertThatThrownBy(() -> service.events(42L, 2026, 12, "Asia/Seoul"))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private void assertConnectError(HttpStatus status, String body, ErrorCode expected) {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var states = mock(GoogleCalendarStateService.class);
        WebClient.Builder client = WebClient.builder().exchangeFunction(request -> Mono.just(
                ClientResponse.create(status).header("Content-Type", MediaType.APPLICATION_JSON_VALUE).body(body).build()));
        var service = new GoogleCalendarService(repository, states, client, "client", "secret",
                "https://example.com/calendar", Base64.getEncoder().encodeToString(new byte[32]));
        assertThatThrownBy(() -> service.connect(42L, new ConnectRequest("code", "state")))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
        verify(states).consume(42L, "state");
        verify(repository, never()).save(any());
    }

    @Test
    void stateIsBoundToUserExpiresAndCanOnlyBeUsedOnce() {
        var repository = mock(GoogleCalendarConnectionRepository.class);
        var states = new GoogleCalendarStateService(repository);
        var connection = new GoogleCalendarConnection(42L);
        connection.setState("state");
        connection.setStateExpiresAt(Instant.now().plusSeconds(60));
        when(repository.findForUpdate(42L)).thenReturn(Optional.of(connection));
        assertThatThrownBy(() -> states.consume(43L, "state")).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> states.consume(42L, "wrong")).isInstanceOf(CustomException.class);
        states.consume(42L, "state");
        assertThatThrownBy(() -> states.consume(42L, "state")).isInstanceOf(CustomException.class);
        connection.setState("expired");
        connection.setStateExpiresAt(Instant.now().minusSeconds(1));
        assertThatThrownBy(() -> states.consume(42L, "expired")).isInstanceOf(CustomException.class);
    }
}
