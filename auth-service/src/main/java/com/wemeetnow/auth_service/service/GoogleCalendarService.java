package com.wemeetnow.auth_service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.GoogleCalendarDtos.*;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.codec.DecodingException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;

@Service
@Slf4j
public class GoogleCalendarService {
    static final int MAX_GOOGLE_RESPONSE_BYTES = 8 * 1024 * 1024;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Set<String> OAUTH_ERRORS = Set.of(
            "invalid_client", "invalid_grant", "invalid_request", "unauthorized_client",
            "unsupported_grant_type", "access_denied", "invalid_scope");
    private static final Set<String> GOOGLE_API_REASONS = Set.of(
            "SERVICE_DISABLED", "accessNotConfigured", "API_DISABLED",
            "ACCESS_TOKEN_SCOPE_INSUFFICIENT", "insufficientPermissions",
            "rateLimitExceeded", "userRateLimitExceeded", "dailyLimitExceeded",
            "RESOURCE_EXHAUSTED", "PERMISSION_DENIED");
    private static final String CALENDAR_SCOPE = "https://www.googleapis.com/auth/calendar";
    private static final int CALENDAR_CONCURRENCY = 4;
    private final GoogleCalendarConnectionRepository repository;
    private final GoogleCalendarStateService states;
    private final WebClient client;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;
    private final String encryptionKey;
    private final SecureRandom random = new SecureRandom();

    public GoogleCalendarService(GoogleCalendarConnectionRepository repository, GoogleCalendarStateService states,
            WebClient.Builder builder, @Value("${google.calendar.client-id:${GOOGLE_CALENDAR_CLIENT_ID:}}") String clientId,
            @Value("${google.calendar.client-secret:${GOOGLE_CALENDAR_CLIENT_SECRET:}}") String clientSecret,
            @Value("${google.calendar.redirect-uri:${GOOGLE_CALENDAR_REDIRECT_URI:}}") String redirectUri,
            @Value("${google.calendar.encryption-key:${GOOGLE_CALENDAR_ENCRYPTION_KEY:}}") String encryptionKey) {
        this.repository = repository;
        this.states = states;
        this.client = builder.clone()
                .codecs(config -> config.defaultCodecs().maxInMemorySize(MAX_GOOGLE_RESPONSE_BYTES)).build();
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.redirectUri = redirectUri;
        this.encryptionKey = encryptionKey;
    }

    public Status status(Long userId) {
        return repository.findById(userId).filter(c -> c.getRefreshToken() != null && c.isWriteAuthorized())
                .map(c -> new Status(true, c.getEmail())).orElse(new Status(false, null));
    }

    public Authorization authorize(Long userId) {
        checkConfiguration();
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        states.begin(userId, state);
        String url = UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", clientId).queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code").queryParam("access_type", "offline")
                .queryParam("prompt", "select_account consent").queryParam("state", state)
                .queryParam("scope", CALENDAR_SCOPE + " https://www.googleapis.com/auth/userinfo.email")
                .build().encode().toUriString();
        return new Authorization(url);
    }

    public Status connect(Long userId, ConnectRequest request) {
        checkConfiguration();
        if (request == null || request.code() == null || request.code().isBlank()
                || request.code().length() > 4096 || request.state() == null || request.state().length() > 128) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        states.consume(userId, request.state());
        MultiValueMap<String, String> form = tokenForm();
        form.add("grant_type", "authorization_code");
        form.add("code", request.code());
        form.add("redirect_uri", redirectUri);
        JsonNode token = tokenRequest(form, false);
        String accessToken = required(token, "access_token");
        if (Arrays.stream(token.path("scope").asText("").split("\\s+")).noneMatch(CALENDAR_SCOPE::equals)) {
            log.warn("Google Calendar authorization did not include the requested calendar scope.");
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_SCOPE_MISSING);
        }
        String refreshToken = token.path("refresh_token").asText("");
        if (refreshToken.isBlank()) {
            log.warn("Google Calendar authorization returned no refresh token.");
            throw new CustomException(ErrorCode.GOOGLE_OAUTH_REFRESH_TOKEN_MISSING);
        }
        JsonNode profile = googleGet("https://www.googleapis.com/oauth2/v2/userinfo", accessToken, "profile");
        String email = required(profile, "email");
        if (!profile.path("verified_email").asBoolean(false)) {
            log.warn("Google Calendar profile did not contain a verified email.");
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        }
        GoogleCalendarConnection connection = repository.findById(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.INVALID_INPUT_VALUE));
        connection.setEmail(email);
        connection.setRefreshToken(encrypt(refreshToken));
        connection.setWriteAuthorized(true);
        repository.save(connection);
        return new Status(true, email);
    }

    public void disconnect(Long userId) {
        repository.deleteById(userId);
    }

    public Events events(Long userId, int year, int month, String timezone) {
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
        GoogleCalendarConnection connection = repository.findById(userId)
                .filter(c -> c.getRefreshToken() != null)
                .orElseThrow(() -> new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED));
        String accessToken = accessToken(connection);
        String min = requested.atDay(1).atStartOfDay(zone).toInstant().toString();
        String max = requested.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toString();
        UriComponentsBuilder calendarsUri = UriComponentsBuilder.fromUriString("https://www.googleapis.com/calendar/v3/users/me/calendarList")
                .queryParam("maxResults", 250)
                .queryParam("fields", "nextPageToken,items(id,summary,primary)");
        List<Event> result = pages(calendarsUri, accessToken, "calendar-list")
                .concatMap(page -> Flux.fromIterable(page.path("items")))
                .flatMapSequential(calendar -> calendarEvents(calendar, accessToken, min, max, timezone),
                        CALENDAR_CONCURRENCY)
                .collectList()
                .block();
        return new Events(result);
    }

    private Flux<Event> calendarEvents(JsonNode calendar, String accessToken, String min, String max, String timezone) {
        String calendarId = required(calendar, "id");
        String calendarName = calendar.path("summary").asText("");
        UriComponentsBuilder eventsUri = UriComponentsBuilder.fromUriString("https://www.googleapis.com/calendar/v3/calendars")
                .pathSegment(calendarId, "events").queryParam("singleEvents", true)
                .queryParam("maxResults", 2500).queryParam("timeMin", min).queryParam("timeMax", max)
                .queryParam("timeZone", timezone).queryParam("fields", "nextPageToken,items(id,summary,start,end)");
        return pages(eventsUri, accessToken, "events")
                .concatMap(page -> Flux.fromIterable(page.path("items")))
                .handle((event, sink) -> {
                    JsonNode start = event.path("start");
                    JsonNode end = event.path("end");
                    boolean allDay = start.hasNonNull("date");
                    String startValue = start.path(allDay ? "date" : "dateTime").asText("");
                    String endValue = end.path(allDay ? "date" : "dateTime").asText("");
                    if (!startValue.isEmpty() && !endValue.isEmpty()) {
                        sink.next(new Event(required(event, "id"), calendarName,
                                event.path("summary").asText("(제목 없음)"), startValue, endValue, allDay,
                                calendar.path("primary").asBoolean(false)));
                    }
                });
    }

    private Flux<JsonNode> pages(UriComponentsBuilder uri, String accessToken, String operation) {
        return googleGetAsync(pageUri(uri, null), accessToken, operation)
                .expand(page -> page.hasNonNull("nextPageToken")
                        ? googleGetAsync(pageUri(uri, page.get("nextPageToken").asText()), accessToken, operation)
                        : Mono.empty());
    }

    private MultiValueMap<String, String> tokenForm() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        return form;
    }

    String accessToken(GoogleCalendarConnection connection) {
        checkConfiguration();
        MultiValueMap<String, String> form = tokenForm();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", decrypt(connection.getRefreshToken()));
        return required(tokenRequest(form, true), "access_token");
    }

    private String pageUri(UriComponentsBuilder builder, String pageToken) {
        String uri = builder.build().encode().toUriString();
        return pageToken == null ? uri : uri + "&pageToken=" + UriUtils.encode(pageToken, StandardCharsets.UTF_8);
    }

    private JsonNode tokenRequest(MultiValueMap<String, String> form, boolean refresh) {
        String operation = refresh ? "refresh" : "authorization-code";
        try {
            return client.post().uri("https://oauth2.googleapis.com/token")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).bodyValue(form)
                    .retrieve().bodyToMono(JsonNode.class).timeout(Duration.ofSeconds(15))
                    .onErrorMap(TimeoutException.class, ex -> {
                        log.warn("Google Calendar token request timed out (operation: {}).", operation);
                        return new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                    }).block();
        } catch (WebClientResponseException ex) {
            String error = oauthError(ex);
            log.warn("Google Calendar token request failed (operation: {}, HTTP status: {}, error: {}).",
                    operation, ex.getStatusCode().value(), error);
            if ("invalid_client".equals(error) || "unauthorized_client".equals(error)) {
                throw new CustomException(ErrorCode.GOOGLE_OAUTH_CLIENT_ERROR);
            }
            if ("invalid_grant".equals(error)) {
                throw new CustomException(refresh ? ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED : ErrorCode.GOOGLE_OAUTH_CODE_INVALID);
            }
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        } catch (WebClientException ex) {
            log.warn("Google Calendar token request failed (operation: {}, error type: {}).", operation, ex.getClass().getSimpleName());
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        }
    }

    private String oauthError(WebClientResponseException ex) {
        try {
            JsonNode body = OBJECT_MAPPER.readTree(ex.getResponseBodyAsString());
            String error = body == null ? "" : body.path("error").asText("");
            return OAUTH_ERRORS.contains(error) ? error : "other";
        } catch (JsonProcessingException ex2) {
            return "unparseable";
        }
    }

    private JsonNode googleGet(String uri, String accessToken, String operation) {
        return googleGetAsync(uri, accessToken, operation).block();
    }

    private Mono<JsonNode> googleGetAsync(String uri, String accessToken, String operation) {
        return client.get().uri(URI.create(uri)).headers(h -> h.setBearerAuth(accessToken))
                .retrieve().bodyToMono(JsonNode.class)
                .switchIfEmpty(Mono.defer(() -> {
                    log.warn("Google Calendar response was empty (operation: {}).", operation);
                    return Mono.error(new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR));
                }))
                .timeout(Duration.ofSeconds(15))
                .onErrorMap(TimeoutException.class, ex -> {
                    log.warn("Google Calendar request timed out (operation: {}).", operation);
                    return new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                })
                .onErrorMap(WebClientResponseException.class, ex -> googleGetError(ex, operation))
                .onErrorMap(DecodingException.class, ex -> {
                    log.warn("Google Calendar response was invalid JSON (operation: {}).", operation);
                    return new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                })
                .onErrorMap(WebClientException.class, ex -> {
                    log.warn("Google Calendar request failed (operation: {}, error type: {}).",
                            operation, ex.getClass().getSimpleName());
                    return new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
                });
    }

    CustomException googleGetError(WebClientResponseException ex, String operation) {
        String reason = googleApiReason(ex);
        log.warn("Google Calendar request failed (operation: {}, HTTP status: {}, reason: {}).",
                operation, ex.getStatusCode().value(), reason);
        if (!"profile".equals(operation)) {
            if (Set.of("SERVICE_DISABLED", "accessNotConfigured", "API_DISABLED").contains(reason)) {
                return new CustomException(ErrorCode.GOOGLE_CALENDAR_API_DISABLED);
            }
            if (Set.of("ACCESS_TOKEN_SCOPE_INSUFFICIENT", "insufficientPermissions").contains(reason)
                    || ex.getStatusCode().value() == 401) {
                return new CustomException(ErrorCode.GOOGLE_CALENDAR_NOT_CONNECTED);
            }
            if (Set.of("rateLimitExceeded", "userRateLimitExceeded", "dailyLimitExceeded", "RESOURCE_EXHAUSTED").contains(reason)
                    || ex.getStatusCode().value() == 429) {
                return new CustomException(ErrorCode.GOOGLE_CALENDAR_RATE_LIMITED);
            }
        }
        return new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
    }

    private String googleApiReason(WebClientResponseException ex) {
        try {
            JsonNode body = OBJECT_MAPPER.readTree(ex.getResponseBodyAsString());
            if (body == null) return "other";
            JsonNode error = body.path("error");
            for (String list : List.of("details", "errors")) {
                for (JsonNode item : error.path(list)) {
                    String reason = item.path("reason").asText("");
                    if (GOOGLE_API_REASONS.contains(reason)) return reason;
                }
            }
            String status = error.path("status").asText("");
            return GOOGLE_API_REASONS.contains(status) ? status : "other";
        } catch (JsonProcessingException ex2) {
            return "unparseable";
        }
    }

    private String required(JsonNode json, String field) {
        String value = json == null ? "" : json.path(field).asText("");
        if (value.isBlank()) {
            log.warn("Google Calendar response is missing required field: {}.", field);
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_ERROR);
        }
        return value;
    }

    private void checkConfiguration() {
        if (clientId.isBlank() || clientSecret.isBlank() || redirectUri.isBlank()) {
            log.error("Google Calendar OAuth configuration is incomplete (client ID present: {}, client secret present: {}, redirect URI present: {}).",
                    !clientId.isBlank(), !clientSecret.isBlank(), !redirectUri.isBlank());
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_CONFIGURATION_ERROR);
        }
        key();
    }

    private SecretKeySpec key() {
        try {
            byte[] bytes = Base64.getDecoder().decode(encryptionKey);
            if (bytes.length != 32) throw new IllegalArgumentException();
            return new SecretKeySpec(bytes, "AES");
        } catch (IllegalArgumentException ex) {
            log.error("Google Calendar encryption key is missing or invalid.");
            throw new CustomException(ErrorCode.GOOGLE_CALENDAR_CONFIGURATION_ERROR);
        }
    }

    private String encrypt(String value) {
        try {
            byte[] nonce = new byte[12];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key(), new GCMParameterSpec(128, nonce));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(nonce) + "." + Base64.getEncoder().encodeToString(encrypted);
        } catch (GeneralSecurityException ex) {
            throw new CustomException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    private String decrypt(String value) {
        try {
            String[] parts = value.split("\\.", -1);
            if (parts.length != 2) throw new IllegalArgumentException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.getDecoder().decode(parts[0])));
            return new String(cipher.doFinal(Base64.getDecoder().decode(parts[1])), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new CustomException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }
}
