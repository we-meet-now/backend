package com.wemeetnow.auth_service.repository;

import com.wemeetnow.auth_service.domain.RevokedMemberToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface RevokedMemberTokenRepository extends JpaRepository<RevokedMemberToken, String> {
    void deleteByExpiresAtBefore(Instant now);
}
