package com.wemeetnow.auth_service.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class MiddleCraftResponseDto {
    private UUID craftId;
    private String destName;
    private String destAddr;
    private String destLat;
    private String destLng;
    private String destPlaceUrl;

    private boolean creator;

    @JsonProperty("isCreator")
    public boolean isCreator() {
        return creator;
    }
}
