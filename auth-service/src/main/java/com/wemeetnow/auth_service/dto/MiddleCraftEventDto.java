package com.wemeetnow.auth_service.dto;

import java.util.UUID;

public record MiddleCraftEventDto(
        String type,
        UUID craftId,
        UUID startId
) {
}
