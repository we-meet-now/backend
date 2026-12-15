package com.wemeetnow.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MiddleStartRequestDto {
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
}
