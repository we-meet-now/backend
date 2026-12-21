package com.wemeetnow.auth_service.repository;

import com.wemeetnow.auth_service.domain.GoogleCalendarConnection;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface GoogleCalendarConnectionRepository extends JpaRepository<GoogleCalendarConnection, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from GoogleCalendarConnection c where c.userId = :userId")
    Optional<GoogleCalendarConnection> findForUpdate(@Param("userId") Long userId);
}
