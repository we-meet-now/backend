package com.wemeetnow.auth_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class MiddleCraftDetailResponseDto {
    private MiddleCraftResponseDto craft;
    private List<MiddleStartResponseDto> starts;
}
