package com.wemeetnow.chat_service.config;

import com.wemeetnow.chat_service.config.jwt.JwtFilter;
import com.wemeetnow.chat_service.config.jwt.JwtUtil;
import com.wemeetnow.chat_service.domain.enums.Role;
import com.wemeetnow.chat_service.dto.AuthUserDto;
import com.wemeetnow.chat_service.service.CommonService;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MemberJwtFilterTest {
    private CommonService commonService;
    private JwtFilter filter;
    private Object secret;

    @BeforeEach
    void setUp() {
        secret = ReflectionTestUtils.getField(JwtUtil.class, "SECRET_KEY");
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", "01234567890123456789012345678901");
        commonService = mock(CommonService.class);
        filter = new JwtFilter(commonService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        ReflectionTestUtils.setField(JwtUtil.class, "SECRET_KEY", secret);
    }

    @Test
    void rejectsRevokedMemberTokenAndFailsClosedWhenAuthServiceIsUnavailable() throws Exception {
        String token = new JwtUtil().generateAccessToken(17L, "test@example.invalid", Role.ROLE_USER);
        String bearer = "Bearer " + token;
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/chat/v1/notifications");
        request.addHeader(HttpHeaders.AUTHORIZATION, bearer);
        FilterChain chain = mock(FilterChain.class);
        when(commonService.fetchUserFromAuthService(bearer))
                .thenThrow(new HttpClientErrorException(HttpStatus.UNAUTHORIZED))
                .thenThrow(new ResourceAccessException("unavailable"));

        MockHttpServletResponse revoked = new MockHttpServletResponse();
        filter.doFilter(request, revoked, chain);
        assertThat(revoked.getStatus()).isEqualTo(401);
        MockHttpServletResponse unavailable = new MockHttpServletResponse();
        filter.doFilter(request, unavailable, chain);
        assertThat(unavailable.getStatus()).isEqualTo(503);
        verifyNoInteractions(chain);
    }

    @Test
    void authenticatesMemberOnlyAfterAuthServiceConfirmsToken() throws Exception {
        String token = new JwtUtil().generateAccessToken(17L, "test@example.invalid", Role.ROLE_USER);
        String bearer = "Bearer " + token;
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/chat/v1/notifications");
        request.addHeader(HttpHeaders.AUTHORIZATION, bearer);
        AuthUserDto user = new AuthUserDto();
        user.setUserId(17L);
        when(commonService.fetchUserFromAuthService(bearer)).thenReturn(user);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isEqualTo(17L);
        verify(chain).doFilter(any(), any());
    }
}
