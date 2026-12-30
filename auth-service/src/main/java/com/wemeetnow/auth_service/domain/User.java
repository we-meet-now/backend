package com.wemeetnow.auth_service.domain;

import com.wemeetnow.auth_service.domain.enums.Role;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.lang.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter @Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString
@Table(name = "\"user\"")
public class User extends BaseTime {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "user_id")
    private Long id;

    @Column(unique = true)
    private String username;

    @Column(unique = true)
    private String email;

    private String password;

    @Column
    private String nickname;
    private String provider;
    @Column(name = "email_auth")
    private Boolean emailAuth;

    @Column(name = "img_url")
    private String imgUrl = "https://velog.velcdn.com/images/kyunghwan1207/post/ce34e29d-643a-4d52-8c1f-6f55232294c7/image.png";

    @Enumerated(EnumType.STRING)
    private Role role;
    
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true) // 양방향 매핑하기 위함
    private List<Friend> friends = new ArrayList<>();

    @Column(name = "phone_number")
    private String phoneNumber;

    @Column(name = "post_cd1", length = 5)
    private String postCd1;

    @Column(name = "addr1", length = 255)
    private String addr1;

    @Column(name = "detail_addr1", length = 255)
    private String detailAddr1;

    @Column(name = "uuid", length = 40)
    private String uuid;

    /** 비밀번호 찾기로 비밀번호를 바꾼 시각. 이보다 먼저 발급된 회원 토큰은 모두 거부한다(전체 기기 로그아웃) */
    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    @Builder
    public User(String username, String email, String password, String nickname, String provider, Boolean emailAuth, String phoneNumber, Role role) {
        this.username = username;
        this.email = email;
        this.password = password;
        this.nickname = nickname;
        this.provider = provider;
        this.emailAuth = emailAuth;
        this.phoneNumber = phoneNumber;
        this.role = role;
    }

    @Builder
    public User(String uuid) {
        this.uuid = uuid;
    }

    /** 비밀번호를 바꾸고, 그 전에 로그인돼 있던 모든 기기의 토큰을 무효화한다 */
    public void resetPassword(String encodedPassword, Instant changedAt) {
        this.password = encodedPassword;
        this.passwordChangedAt = changedAt;
    }

    public void emailVerifiedSuccess(){
        this.emailAuth = true;
    }

    public User toDto() {
        return User.builder()
                .email(this.email)
                .password(this.password)
                .username(this.username)
                .role(this.role)
                .build();
    }
}
