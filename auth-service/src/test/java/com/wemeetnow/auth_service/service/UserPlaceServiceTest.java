package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.UserPlace;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.dto.UserPlaceRequest;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.UserPlaceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UserPlaceServiceTest {
    private UserPlaceRepository repository;
    private UserPlaceService service;
    private User user;
    private UserPlaceRequest input;

    @BeforeEach
    void setUp() {
        repository = mock(UserPlaceRepository.class);
        service = new UserPlaceService(repository);
        user = User.builder().username("test").build();
        user.setId(42L);
        input = new UserPlaceRequest("OTHER", " 운동 ", "장소", "주소", 37.5, 127.0);
    }

    @Test
    void createsAndListsPlacesForTheAuthenticatedUser() {
        when(repository.save(any())).thenAnswer(invocation -> {
            UserPlace place = invocation.getArgument(0);
            place.setId(1L);
            return place;
        });
        var saved = service.create(user, input);
        assertThat(saved.nickname()).isEqualTo("운동");
        assertThat(saved.latitude()).isEqualTo(37.5);
        var existing = UserPlace.builder().user(user).startPlaceNm("장소").addr("주소").build();
        when(repository.findByUserIdOrderByIdDesc(42L)).thenReturn(List.of(existing));
        assertThat(service.list(42L)).hasSize(1);
        verify(repository).save(argThat(place -> place.getUser() == user));
    }

    @Test
    void updatesAndDeletesOnlyOwnedPlaces() {
        UserPlace place = UserPlace.builder().user(user).build();
        when(repository.findByIdAndUserId(7L, 42L)).thenReturn(Optional.of(place));
        service.update(42L, 7L, input);
        assertThat(place.getNickname()).isEqualTo("운동");
        service.update(42L, 7L, new UserPlaceRequest("HOME", "ignored", "집", "주소", 37.0, 127.0));
        assertThat(place.getNickname()).isNull();
        service.delete(42L, 7L);
        verify(repository).delete(place);
        assertThatThrownBy(() -> service.delete(99L, 7L))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_PLACE_NOT_FOUND));
    }

    @Test
    void rejectsInvalidInput() {
        assertThatThrownBy(() -> service.create(user, new UserPlaceRequest("OTHER", " ", "장소", "주소", 37.0, 127.0)))
                .isInstanceOfSatisfying(CustomException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT_VALUE));
        assertThatThrownBy(() -> service.create(user, new UserPlaceRequest("HOME", null, "장소", "주소", Double.NaN, 127.0)))
                .isInstanceOf(CustomException.class);
        verify(repository, never()).save(any());
    }
}
