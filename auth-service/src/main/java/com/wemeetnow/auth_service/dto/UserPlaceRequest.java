package com.wemeetnow.auth_service.dto;

public record UserPlaceRequest(String type, String nickname, String name, String address,
                               Double latitude, Double longitude) {
}
