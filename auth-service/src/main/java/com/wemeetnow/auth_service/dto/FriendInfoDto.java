package com.wemeetnow.auth_service.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FriendInfoDto {
    private Long friendId;
    private String friendName;
    private String friendImgUrl;
    private String friendStatus;
    private String friendNickname;

    public FriendInfoDto(Long friendId, String friendName, String friendImgUrl, String friendStatus) {
        this(friendId, friendName, friendImgUrl, friendStatus, null);
    }
}
