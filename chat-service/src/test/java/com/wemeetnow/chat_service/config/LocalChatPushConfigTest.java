package com.wemeetnow.chat_service.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class LocalChatPushConfigTest {
    @TempDir
    Path home;

    @Test
    void loadsLocalPushConfigurationAndAllowsEnvironmentOverrides() throws Exception {
        Path directory = Files.createDirectories(home.resolve(".wemeetnow").resolve("chat-service-push"));
        Files.writeString(directory.resolve("config.properties"),
                "chat.push.public-key=from-file\nchat.push.private-key=from-file-private\n");

        new ApplicationContextRunner()
                .withUserConfiguration(LocalChatPushConfig.class)
                .withPropertyValues("spring.profiles.active=local", "user.home=" + home,
                        "chat.push.public-key=override")
                .run(context -> {
                    assertThat(context.getEnvironment().getProperty("chat.push.public-key")).isEqualTo("override");
                    assertThat(context.getEnvironment().getProperty("chat.push.private-key")).isEqualTo("from-file-private");
                });
    }

    @Test
    void doesNotLoadLocalKeysInOtherProfiles() throws Exception {
        Path directory = Files.createDirectories(home.resolve(".wemeetnow").resolve("chat-service-push"));
        Files.writeString(directory.resolve("config.properties"), "chat.push.private-key=from-file-private\n");

        new ApplicationContextRunner()
                .withUserConfiguration(LocalChatPushConfig.class)
                .withPropertyValues("spring.profiles.active=dev", "user.home=" + home)
                .run(context -> assertThat(context.getEnvironment().getProperty("chat.push.private-key")).isNull());
    }
}
