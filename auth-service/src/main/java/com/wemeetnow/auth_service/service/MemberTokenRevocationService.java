package com.wemeetnow.auth_service.service;

import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.domain.RevokedMemberToken;
import com.wemeetnow.auth_service.domain.User;
import com.wemeetnow.auth_service.domain.enums.ErrorCode;
import com.wemeetnow.auth_service.exception.CustomException;
import com.wemeetnow.auth_service.repository.RevokedMemberTokenRepository;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class MemberTokenRevocationService {
    private final RevokedMemberTokenRepository repository;

    @Transactional(readOnly = true)
    public boolean isRevoked(String token) {
        return repository.existsById(hash(token));
    }

    @Transactional
    public void revoke(User user, String accessToken, String refreshToken) {
        Claims access = JwtUtil.extractAllClaims(accessToken);
        Claims refresh = JwtUtil.extractAllClaims(refreshToken);
        if (access == null || refresh == null
                || access.getExpiration() == null || JwtUtil.isExpired(refreshToken)
                || accessToken.equals(refreshToken)
                || !user.getId().equals(JwtUtil.getId(accessToken))
                || !user.getId().equals(JwtUtil.getId(refreshToken))
                || JwtUtil.hasUUID(accessToken) || JwtUtil.hasUUID(refreshToken)
                || !Objects.equals(access.get("sid", String.class), refresh.get("sid", String.class))
                || !isTokenType(access, "access") || !isTokenType(refresh, "refresh")) {
            throw new CustomException(ErrorCode.UNAUTHORIZED);
        }

        repository.deleteByExpiresAtBefore(Instant.now());
        if (!JwtUtil.isExpired(accessToken)) {
            repository.save(new RevokedMemberToken(hash(accessToken), access.getExpiration().toInstant()));
        }
        repository.save(new RevokedMemberToken(hash(refreshToken), refresh.getExpiration().toInstant()));
    }

    private boolean isTokenType(Claims claims, String type) {
        String actual = claims.get("tokenType", String.class);
        return actual == null || actual.equals(type);
    }

    private String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }
}
