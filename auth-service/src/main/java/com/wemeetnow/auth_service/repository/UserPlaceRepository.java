package com.wemeetnow.auth_service.repository;

import com.wemeetnow.auth_service.domain.UserPlace;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface UserPlaceRepository extends JpaRepository<UserPlace, Long> {
    List<UserPlace> findByUserIdOrderByIdDesc(Long userId);
    Optional<UserPlace> findByIdAndUserId(Long id, Long userId);
}
