package com.wemeetnow.chat_service.service;

import com.wemeetnow.chat_service.config.ChatPushAsyncConfig;
import com.wemeetnow.chat_service.config.common.CurrentUserAuditorAware;
import com.wemeetnow.chat_service.domain.ChatParticipant;
import com.wemeetnow.chat_service.domain.ChatPushSubscription;
import com.wemeetnow.chat_service.domain.ChatRoom;
import com.wemeetnow.chat_service.repository.ChatParticipantRepository;
import com.wemeetnow.chat_service.repository.ChatPushSubscriptionRepository;
import com.wemeetnow.chat_service.repository.ChatRoomRepository;
import nl.martijndwars.webpush.Utils;
import org.bouncycastle.jce.ECNamedCurveTable;
import org.bouncycastle.jce.interfaces.ECPrivateKey;
import org.bouncycastle.jce.interfaces.ECPublicKey;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.transaction.TestTransaction;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:push_after_commit;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CurrentUserAuditorAware.class, ChatNotificationService.class, ChatPushAsyncConfig.class,
        ChatPushAfterCommitTest.PushTestConfig.class})
class ChatPushAfterCommitTest {
    @Autowired ChatNotificationService service;
    @Autowired ChatRoomRepository rooms;
    @Autowired ChatParticipantRepository participants;
    @Autowired ChatPushSubscriptionRepository subscriptions;
    @Autowired HttpClient http;

    @DynamicPropertySource
    static void pushProperties(DynamicPropertyRegistry registry) throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator generator = KeyPairGenerator.getInstance("ECDH", "BC");
        generator.initialize(ECNamedCurveTable.getParameterSpec("prime256v1"));
        KeyPair server = generator.generateKeyPair();
        KeyPair browser = generator.generateKeyPair();
        var encoder = Base64.getUrlEncoder().withoutPadding();
        PushTestConfig.browserKey = encoder.encodeToString(Utils.encode((ECPublicKey) browser.getPublic()));
        String publicKey = encoder.encodeToString(Utils.encode((ECPublicKey) server.getPublic()));
        String privateKey = encoder.encodeToString(Utils.encode((ECPrivateKey) server.getPrivate()));
        registry.add("chat.push.public-key", () -> publicKey);
        registry.add("chat.push.private-key", () -> privateKey);
        registry.add("chat.push.subject", () -> "mailto:test@example.com");
    }

    @Test
    void dispatchesOnlyAfterMessageTransactionCommits() throws Exception {
        @SuppressWarnings("unchecked")
        HttpResponse<Void> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(201);
        when(http.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
        var room = rooms.saveAndFlush(ChatRoom.builder().chatRoomNm("모임").build());
        participants.saveAllAndFlush(List.of(
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(1L).useYn('Y').build(),
                ChatParticipant.builder().chatRoomId(room.getChatRoomId()).userId(2L).useYn('Y').build()));
        var subscription = new ChatPushSubscription();
        subscription.setUserId(2L);
        subscription.setEndpoint("https://fcm.googleapis.com/fcm/send/test");
        subscription.setP256dh(PushTestConfig.browserKey);
        subscription.setAuth(Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[16]));
        subscriptions.saveAndFlush(subscription);

        service.createForMessage(room.getChatRoomId(), 1L, "보낸 사람", "메시지");
        verifyNoInteractions(http);
        TestTransaction.flagForCommit();
        TestTransaction.end();

        await().atMost(Duration.ofSeconds(5))
                .untilAsserted(() -> verify(http).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)));
    }

    @TestConfiguration
    static class PushTestConfig {
        static String browserKey;

        @Bean
        HttpClient testPushHttpClient() {
            return mock(HttpClient.class);
        }

        @Bean
        ChatPushService chatPushService(ChatPushSubscriptionRepository subscriptions, HttpClient http) {
            return new ChatPushService(subscriptions, http);
        }
    }
}
