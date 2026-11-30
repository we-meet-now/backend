package com.wemeetnow.auth_service.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.UUID;

@Entity
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString
@Table(name = "user_middle_start")
public class UserMiddleStart extends BaseTime {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "user_middle_start_id", nullable = false, updatable = false)
    private UUID userMiddleStartId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_middle_craft_id", nullable = false)
    @ToString.Exclude
    private UserMiddleCraft userMiddleCraft;

    @Column(name = "user_nickname", length = 100)
    private String userNickname;

    @Column(name = "user_zip_code", length = 6)
    private String userZipCode;

    @Column(name = "user_addr_city", length = 50)
    private String userAddrCity;

    @Column(name = "user_addr_gu", length = 50)
    private String userAddrGu;

    @Column(name = "user_road_address", length = 200)
    private String userRoadAddress;

    @Column(name = "user_jibun_address", length = 200)
    private String userJibunAddress;

    @Column(name = "user_detail_addr", length = 200)
    private String userDetailAddr;

    @Column(name = "user_extra_addr", length = 100)
    private String userExtraAddr;

    @Column(name = "user_bcode", length = 10)
    private String userBcode;

    @Column(name = "travel_time")
    private Integer travelTime;
}
