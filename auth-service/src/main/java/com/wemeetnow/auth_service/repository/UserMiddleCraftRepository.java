package com.wemeetnow.auth_service.repository;

import com.wemeetnow.auth_service.domain.UserMiddleCraft;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface UserMiddleCraftRepository extends JpaRepository<UserMiddleCraft, UUID> {
}
