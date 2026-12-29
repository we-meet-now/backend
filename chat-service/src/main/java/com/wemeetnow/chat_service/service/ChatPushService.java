package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.domain.ChatPushSubscription;
import com.wemeetnow.chat_service.repository.ChatPushSubscriptionRepository;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import nl.martijndwars.webpush.Encoding;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Security;
import java.time.Duration;
import java.util.Base64;
import java.util.Set;

@Service
@Slf4j
public class ChatPushService {
    private static final Set<String> PUSH_HOSTS = Set.of(
            "fcm.googleapis.com", "updates.push.services.mozilla.com");
    private final ChatPushSubscriptionRepository subscriptions;
    private final HttpClient http;

    @Autowired
    public ChatPushService(ChatPushSubscriptionRepository subscriptions) {
        this(subscriptions, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build());
    }

    ChatPushService(ChatPushSubscriptionRepository subscriptions, HttpClient http) {
        this.subscriptions = subscriptions;
        this.http = http;
    }

    @Value("${chat.push.public-key:}")
    private String publicKey;
    @Value("${chat.push.private-key:}")
    private String privateKey;
    @Value("${chat.push.subject:}")
    private String subject;
    private SafePushService pushService;

    private static class SafePushService extends PushService {
        SafePushService(String publicKey, String privateKey, String subject) throws Exception {
            super(publicKey, privateKey, subject);
        }

        nl.martijndwars.webpush.HttpRequest prepare(Notification notification) throws Exception {
            return prepareRequest(notification, Encoding.AES128GCM);
        }
    }

    @PostConstruct
    void initialize() throws Exception {
        if (publicKey.isBlank() && privateKey.isBlank() && subject.isBlank()) return;
        if (publicKey.isBlank() || privateKey.isBlank() || subject.isBlank()) {
            throw new IllegalStateException("웹 푸시 VAPID 설정이 불완전합니다.");
        }
        Security.addProvider(new BouncyCastleProvider());
        SafePushService configured = new SafePushService(publicKey, privateKey, subject);
        if (!Utils.verifyKeyPair(configured.getPrivateKey(), configured.getPublicKey())) {
            throw new IllegalStateException("웹 푸시 VAPID 공개키와 개인키가 일치하지 않습니다.");
        }
        pushService = configured;
    }

    public String publicKey() {
        if (pushService == null) throw new IllegalStateException("웹 푸시가 설정되지 않았습니다.");
        return publicKey;
    }

    public void validateSubscription(String endpoint, String p256dh, String auth) {
        publicKey();
        if (endpoint == null || endpoint.length() > 2048 || p256dh == null || p256dh.length() > 256
                || auth == null || auth.length() > 256) {
            throw new IllegalArgumentException("푸시 구독 정보가 올바르지 않습니다.");
        }
        URI uri;
        try {
            uri = URI.create(endpoint);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("푸시 구독 주소가 올바르지 않습니다.");
        }
        String host = uri.getHost();
        boolean supportedHost = host != null && (PUSH_HOSTS.contains(host)
                || host.endsWith(".push.apple.com") || host.endsWith(".notify.windows.com"));
        if (!"https".equals(uri.getScheme()) || !supportedHost
                || uri.getPort() != -1 || uri.getUserInfo() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("지원하지 않는 푸시 구독 주소입니다.");
        }
        try {
            if (Base64.getUrlDecoder().decode(auth).length != 16
                    || Base64.getUrlDecoder().decode(p256dh).length != 65) {
                throw new IllegalArgumentException();
            }
            new Notification(endpoint, p256dh, auth, "{}");
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalArgumentException("푸시 구독 키가 올바르지 않습니다.");
        }
    }

    @Async("chatPushExecutor")
    @TransactionalEventListener
    public void send(ChatNotificationService.ChatPushEvent event) {
        sendTo(event.recipients(), "새 채팅이 도착했어요");
    }

    @Async("chatPushExecutor")
    @TransactionalEventListener
    public void sendHome(ScheduleNotificationService.HomePushEvent event) {
        sendTo(event.recipients(), "새 알림이 도착했어요");
    }

    private void sendTo(java.util.List<Long> recipients, String title) {
        if (pushService == null) return;
        for (ChatPushSubscription subscription : subscriptions.findByUserIdIn(recipients)) {
            try {
                var notification = new Notification(subscription.getEndpoint(), subscription.getP256dh(),
                        subscription.getAuth(),
                        ("{\"title\":\"" + title + "\"}").getBytes(StandardCharsets.UTF_8), 86400);
                var prepared = pushService.prepare(notification);
                var request = HttpRequest.newBuilder(URI.create(prepared.getUrl()))
                        .timeout(Duration.ofSeconds(10))
                        .POST(HttpRequest.BodyPublishers.ofByteArray(prepared.getBody()));
                prepared.getHeaders().forEach(request::header);
                int status = http.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
                if (status == 404 || status == 410) {
                    subscriptions.deleteByEndpointAndUserId(subscription.getEndpoint(), subscription.getUserId());
                } else if (status < 200 || status >= 300) {
                    log.warn("채팅 푸시 전송 실패: HTTP {}", status);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("채팅 푸시 전송이 중단되었습니다.");
                return;
            } catch (Exception ex) {
                log.warn("채팅 푸시 전송 실패: {}", ex.getClass().getSimpleName());
            }
        }
    }
}
