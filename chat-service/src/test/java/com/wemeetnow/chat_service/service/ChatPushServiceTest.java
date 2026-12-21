package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.ChatPushSubscription;
import com.wemeetnow.chat_service.repository.ChatPushSubscriptionRepository;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChatPushServiceTest {
    private final ChatPushSubscriptionRepository subscriptions = mock(ChatPushSubscriptionRepository.class);
    private final HttpClient http = mock(HttpClient.class);
    private ChatPushService service;
    private String browserKey;
    private String auth;

    @BeforeEach
    void setup() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator generator = KeyPairGenerator.getInstance("ECDH", "BC");
        generator.initialize(ECNamedCurveTable.getParameterSpec("prime256v1"));
        KeyPair server = generator.generateKeyPair();
        KeyPair browser = generator.generateKeyPair();
        var encoder = Base64.getUrlEncoder().withoutPadding();
        browserKey = encoder.encodeToString(Utils.encode((ECPublicKey) browser.getPublic()));
        auth = encoder.encodeToString(new byte[16]);
        service = new ChatPushService(subscriptions, http);
        ReflectionTestUtils.setField(service, "publicKey", encoder.encodeToString(Utils.encode((ECPublicKey) server.getPublic())));
        ReflectionTestUtils.setField(service, "privateKey", encoder.encodeToString(Utils.encode((ECPrivateKey) server.getPrivate())));
        ReflectionTestUtils.setField(service, "subject", "mailto:test@example.com");
        service.initialize();
    }

    @Test
    void rejectsMismatchedVapidKeysBeforeAcceptingSubscriptions() {
        ReflectionTestUtils.setField(service, "publicKey", browserKey);
        assertThatThrownBy(service::initialize)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("웹 푸시 VAPID 공개키와 개인키가 일치하지 않습니다.");
    }

    @Test
    void rejectsUnsupportedOrUnsafePushEndpoints() {
        assertThatThrownBy(() -> service.validateSubscription("https://example.com/push", browserKey, auth))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.validateSubscription("https://fcm.googleapis.com:444/push", browserKey, auth))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.validateSubscription("https://fcm.googleapis.com/push", browserKey, "bad"))
                .isInstanceOf(IllegalArgumentException.class);
        service.validateSubscription("https://fcm.googleapis.com/fcm/send/test", browserKey, auth);
    }

    @Test
    void sendsOnlyToSubscribedRecipientsAndRemovesExpiredEndpoint() throws Exception {
        var subscription = new ChatPushSubscription();
        subscription.setUserId(2L);
        subscription.setEndpoint("https://fcm.googleapis.com/fcm/send/test");
        subscription.setP256dh(browserKey);
        subscription.setAuth(auth);
        when(subscriptions.findByUserIdIn(List.of(2L))).thenReturn(List.of(subscription));
        @SuppressWarnings("unchecked")
        HttpResponse<Void> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(410);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);

        service.send(new ChatNotificationService.ChatPushEvent(List.of(2L)));

        var request = org.mockito.ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any(HttpResponse.BodyHandler.class));
        assertThat(request.getValue().uri()).isEqualTo(URI.create("https://fcm.googleapis.com/wp/test"));
        assertThat(request.getValue().headers().firstValue("TTL")).contains("86400");
        verify(subscriptions).deleteByEndpointAndUserId(subscription.getEndpoint(), 2L);
    }
}
