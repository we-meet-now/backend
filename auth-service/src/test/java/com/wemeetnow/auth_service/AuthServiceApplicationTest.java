package com.wemeetnow.auth_service;

import io.github.cdimascio.dotenv.Dotenv;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class AuthServiceApplicationTest {
    @TempDir
    Path directory;

    @Test
    void loadsServiceEnvWhenStartedFromRepositoryRoot() throws IOException {
        Path serviceDirectory = Files.createDirectory(directory.resolve("auth-service"));
        Files.writeString(serviceDirectory.resolve(".env.local"), "EXAMPLE=value\n");

        assertThat(AuthServiceApplication.resolveEnvDirectory(directory, "local")).isEqualTo(serviceDirectory);
        Dotenv dotenv = Dotenv.configure()
                .directory(AuthServiceApplication.resolveEnvDirectory(directory, "local").toString())
                .filename(".env.local")
                .load();
        assertThat(dotenv.get("EXAMPLE")).isEqualTo("value");
    }

    @Test
    void prefersWorkingDirectoryAndKeepsDefaultWhenNoFileExists() throws IOException {
        Path serviceDirectory = Files.createDirectory(directory.resolve("auth-service"));
        Files.writeString(serviceDirectory.resolve(".env.local"), "EXAMPLE=service\n");
        Files.writeString(directory.resolve(".env.local"), "EXAMPLE=working\n");

        assertThat(AuthServiceApplication.resolveEnvDirectory(directory, "local")).isEqualTo(directory);
        assertThat(AuthServiceApplication.resolveEnvDirectory(directory, "dev")).isEqualTo(directory);
    }
}
