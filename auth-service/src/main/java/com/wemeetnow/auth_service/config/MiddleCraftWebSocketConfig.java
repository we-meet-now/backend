package com.wemeetnow.auth_service.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
@RequiredArgsConstructor
public class MiddleCraftWebSocketConfig implements WebSocketMessageBrokerConfigurer {
    @Value("${front.url}")
    private String frontUrl;

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic/middle-crafts");
        registry.setApplicationDestinationPrefixes("/app/middle-crafts");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/api/auth/v1/users/no-login/middle-crafts/ws")
                .setAllowedOriginPatterns(frontUrl, "http://localhost:5173", "https://localhost:5173")
                .withSockJS();
        registry.addEndpoint("/api/auth/v1/users/no-login/middle-crafts/ws")
                .setAllowedOriginPatterns(frontUrl, "http://localhost:5173", "https://localhost:5173");
    }
}
