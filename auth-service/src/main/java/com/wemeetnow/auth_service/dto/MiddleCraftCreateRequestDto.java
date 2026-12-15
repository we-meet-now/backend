package com.wemeetnow.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MiddleCraftCreateRequestDto {
    private String destName;
    private String destAddr;
    private String destLat;
    private String destLng;
    private String destPlaceUrl;
    private MiddleStartRequestDto start;
}
