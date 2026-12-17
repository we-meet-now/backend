package com.wemeetnow.auth_service.dto;

import com.wemeetnow.auth_service.domain.UserPlace;

public record UserPlaceResponse(Long id, String type, String nickname, String name, String address,
                                Double latitude, Double longitude) {
    public static UserPlaceResponse from(UserPlace place) {
        return new UserPlaceResponse(place.getId(), place.getPlaceType(), place.getNickname(),
                place.getStartPlaceNm(), place.getAddr(), place.getLatitude(), place.getLongitude());
    }
}
