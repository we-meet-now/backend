package com.wemeetnow.auth_service.config.jwt;

import com.wemeetnow.auth_service.domain.enums.Role;
import com.wemeetnow.auth_service.repository.UserRepository;
import com.wemeetnow.auth_service.service.MemberTokenRevocationService;
import com.wemeetnow.auth_service.service.UserService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MemberJwtFilterTest {
    private Object secret;

    @BeforeEach
    void setUp() {
        secret = ReflectionTestUtils.getField(JwtUtil.class, "SECRET_KEY");
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", "01234567890123456789012345678901");
    }

    @AfterEach
    void tearDown() {
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", secret);
    }

    @Test
    void revokedAccessAndRefreshTokenAreRejectedEvenForPermitAllIdentityEndpoint() throws Exception {
        MemberTokenRevocationService revocation = mock(MemberTokenRevocationService.class);
        JwtUtil jwt = new JwtUtil(mock(UserRepository.class), revocation);
        JwtFilter filter = new JwtFilter(mock(UserService.class), jwt);
        String sid = UUID.randomUUID().toString();
        String access = jwt.generateAccessToken(17L, "test@example.invalid", Role.ROLE_USER, sid);
        String refresh = jwt.generateRefreshToken(17L, "test@example.invalid", Role.ROLE_USER, sid);
        when(revocation.isRevoked(access)).thenReturn(true);
        FilterChain chain = mock(FilterChain.class);

        for (String token : new String[]{access, refresh}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/v1/users/get-id");
            request.setServletPath("/api/auth/v1/users/get-id");
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(401);
        }
        verifyNoInteractions(chain);
    }
}
