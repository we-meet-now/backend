package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.GoogleCalendarConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class GoogleCalendarStateService {
    private final GoogleCalendarConnectionRepository repository;

    @Transactional
    public void begin(Long userId, String state) {
        GoogleCalendarConnection connection = repository.findForUpdate(userId)
                .orElseGet(() -> new GoogleCalendarConnection(userId));
        connection.setState(state);
        connection.setStateExpiresAt(Instant.now().plusSeconds(600));
        repository.save(connection);
    }

    @Transactional
    public void consume(Long userId, String state) {
        GoogleCalendarConnection connection = repository.findForUpdate(userId)
                .orElseThrow(() -> new CustomException(ErrorCode.INVALID_INPUT_VALUE));
        if (state == null || !state.equals(connection.getState()) || connection.getStateExpiresAt() == null
                || !connection.getStateExpiresAt().isAfter(Instant.now())) {
            throw new CustomException(ErrorCode.INVALID_INPUT_VALUE);
        }
        connection.setState(null);
        connection.setStateExpiresAt(null);
    }
}
