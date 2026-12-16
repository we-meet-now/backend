package com.wemeetnow.auth_service.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
@ToString
@Table(name = "user_middle_craft")
public class UserMiddleCraft extends BaseTime {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "user_middle_craft_id", nullable = false, updatable = false)
    private UUID userMiddleCraftId;

    @Column(name = "dest_name", length = 50)
    private String destName;

    @Column(name = "dest_addr", length = 200)
    private String destAddr;

    @Column(name = "dest_lat", precision = 10, scale = 7)
    private BigDecimal destLat;

    @Column(name = "dest_lng", precision = 10, scale = 7)
    private BigDecimal destLng;

    @Column(name = "dest_place_url", length = 500)
    private String destPlaceUrl;

    @Column(name = "creator_participant_key", length = 100)
    private String creatorParticipantKey;
}
