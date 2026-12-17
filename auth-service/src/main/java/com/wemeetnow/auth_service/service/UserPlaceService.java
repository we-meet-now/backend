package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserPlace;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.UserPlaceRequest;
import com.wemeetnow.auth_service.dto.UserPlaceResponse;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserPlaceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserPlaceService {
    private final UserPlaceRepository repository;

    @Transactional(readOnly = true)
    public List<UserPlaceResponse> list(Long userId) {
        return repository.findByUserIdOrderByIdDesc(userId).stream().map(UserPlaceResponse::from).toList();
    }

    @Transactional
    public UserPlaceResponse create(User user, UserPlaceRequest request) {
        validate(request);
        UserPlace place = UserPlace.builder().user(user).build();
        apply(place, request);
        return UserPlaceResponse.from(repository.save(place));
    }

    @Transactional
    public UserPlaceResponse update(Long userId, Long id, UserPlaceRequest request) {
        validate(request);
        UserPlace place = findOwned(userId, id);
        apply(place, request);
        return UserPlaceResponse.from(place);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        repository.delete(findOwned(userId, id));
    }

    private UserPlace findOwned(Long userId, Long id) {
        return repository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new CustomException(ErrorCode.USER_PLACE_NOT_FOUND));
    }

    private void validate(UserPlaceRequest request) {
        if (request == null || request.type() == null || !Set.of("HOME", "WORK", "OTHER").contains(request.type())
                || !validText(request.name(), 255) || !validText(request.address(), 255)
                || ("OTHER".equals(request.type()) && !validText(request.nickname(), 100))
                || request.latitude() == null || !Double.isFinite(request.latitude())
                || request.latitude() < -90 || request.latitude() > 90
                || request.longitude() == null || !Double.isFinite(request.longitude())
                || request.longitude() < -180 || request.longitude() > 180) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
    }

    private boolean validText(String value, int maxLength) {
        return value != null && !value.isBlank() && value.trim().length() <= maxLength;
    }

    private void apply(UserPlace place, UserPlaceRequest request) {
        place.setPlaceType(request.type());
        place.setNickname("OTHER".equals(request.type()) ? request.nickname().trim() : null);
        place.setStartPlaceNm(request.name().trim());
        place.setAddr(request.address().trim());
        place.setLatitude(request.latitude());
        place.setLongitude(request.longitude());
    }
}
