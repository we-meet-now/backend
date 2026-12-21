package com.wemeetnow.chat_service.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.context.annotation.PropertySource;

@Configuration
@Profile("local")
@PropertySource(
        value = "file:${user.home}${file.separator}.wemeetnow${file.separator}chat-service-push${file.separator}config.properties",
        ignoreResourceNotFound = true
)
public class LocalChatPushConfig {
}
