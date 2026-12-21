package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.RevokedMemberToken;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.Role;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.RevokedMemberTokenRepository;
import com.wemeetnow.auth_service.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;
import java.util.Date;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MemberTokenRevocationServiceTest {
    private RevokedMemberTokenRepository repository;
    private MemberTokenRevocationService service;
    private JwtUtil jwt;
    private User user;
    private Object originalSecret;

    @BeforeEach
    void setUp() {
        originalSecret = ReflectionTestUtils.getField(JwtUtil.class, "SECRET_KEY");
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", "01234567890123456789012345678901");
        repository = mock(RevokedMemberTokenRepository.class);
        service = new MemberTokenRevocationService(repository);
        jwt = new JwtUtil(mock(UserRepository.class), service);
        user = User.builder().email("test@example.invalid").role(Role.ROLE_USER).build();
        user.setId(42L);
    }

    @AfterEach
    void restoreSecret() {
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", originalSecret);
    }

    @Test
    void storesBothHashesAndRejectsRevokedAccessWithoutAffectingOtherSessions() {
        String sid = UUID.randomUUID().toString();
        String access = jwt.generateAccessToken(42L, user.getEmail(), user.getRole(), sid);
        String refresh = jwt.generateRefreshToken(42L, user.getEmail(), user.getRole(), sid);
        String other = jwt.generateAccessToken(42L, user.getEmail(), user.getRole(), UUID.randomUUID().toString());
        service.revoke(user, access, refresh);

        ArgumentCaptor<RevokedMemberToken> saved = ArgumentCaptor.forClass(RevokedMemberToken.class);
        verify(repository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(RevokedMemberToken::getTokenHash)
                .allSatisfy(hash -> assertThat(hash).hasSize(64).doesNotContain(access).doesNotContain(refresh));
        when(repository.existsById(saved.getAllValues().get(0).getTokenHash())).thenReturn(true);
        assertThat(jwt.isValidMemberAccessToken(access)).isFalse();
        assertThat(service.isRevoked(refresh)).isFalse();
        when(repository.existsById(saved.getAllValues().get(1).getTokenHash())).thenReturn(true);
        assertThat(service.isRevoked(refresh)).isTrue();
        assertThat(jwt.isValidMemberAccessToken(other)).isTrue();
        assertThat(jwt.isValidMemberAccessToken(refresh)).isFalse();
    }

    @Test
    void rejectsAnotherSessionOrAnotherUsersRefreshTokenWithoutSaving() {
        String sid = UUID.randomUUID().toString();
        String access = jwt.generateAccessToken(42L, user.getEmail(), user.getRole(), sid);
        String otherSession = jwt.generateRefreshToken(42L, user.getEmail(), user.getRole(), UUID.randomUUID().toString());
        String otherUser = jwt.generateRefreshToken(43L, "other@example.invalid", Role.ROLE_USER, sid);
        assertThatThrownBy(() -> service.revoke(user, access, otherSession)).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.revoke(user, access, otherUser)).isInstanceOf(CustomException.class);
        assertThatThrownBy(() -> service.revoke(user, access, access)).isInstanceOf(CustomException.class);
        verify(repository, never()).save(any());
    }

    @Test
    void expiredAccessCanRevokeMatchingUnexpiredRefreshToken() {
        String sid = UUID.randomUUID().toString();
        String expiredAccess = Jwts.builder()
                .claim("userId", 42L).claim("email", user.getEmail()).claim("sid", sid)
                .claim("tokenType", "access").setExpiration(new Date(System.currentTimeMillis() - 60000))
                .signWith(Keys.hmacShaKeyFor("01234567890123456789012345678901".getBytes(StandardCharsets.UTF_8)), SignatureAlgorithm.HS256)
                .compact();
        String refresh = jwt.generateRefreshToken(42L, user.getEmail(), user.getRole(), sid);

        assertThat(jwt.isValidMemberAccessTokenForLogout(expiredAccess)).isTrue();
        assertThat(jwt.isValidMemberAccessToken(expiredAccess)).isFalse();
        service.revoke(user, expiredAccess, refresh);
        verify(repository, times(1)).save(any(RevokedMemberToken.class));
    }
}
