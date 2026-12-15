package com.wemeetnow.auth_service.repository;

import com.wemeetnow.auth_service.domain.UserMiddleStart;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface UserMiddleStartRepository extends JpaRepository<UserMiddleStart, UUID> {
    List<UserMiddleStart> findAllByUserMiddleCraft_UserMiddleCraftIdOrderByInpDateAsc(UUID craftId);

    void deleteAllByUserMiddleCraft_UserMiddleCraftId(UUID craftId);
}
