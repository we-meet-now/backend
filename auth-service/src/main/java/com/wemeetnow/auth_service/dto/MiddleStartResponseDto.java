package com.wemeetnow.auth_service.dto;

import lombok.Builder;
import lombok.Getter;

import java.util.UUID;

@Getter
@Builder
public class MiddleStartResponseDto {
    private UUID startId;
    private UUID craftId;
    private String userNickname;
    private String userZipCode;
    private String userAddrCity;
    private String userAddrGu;
    private String userRoadAddress;
    private String userJibunAddress;
    private String userDetailAddr;
    private String userExtraAddr;
    private String userBcode;
    private Integer travelTime;
    private boolean mine;
}
