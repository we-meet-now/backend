package com.wemeetnow.chat_service.config.jwt;

import com.wemeetnow.chat_service.service.CommonService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.util.List;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import static org.springframework.http.HttpHeaders.AUTHORIZATION;

@RequiredArgsConstructor
@Slf4j
public class JwtFilter extends OncePerRequestFilter {
    private final CommonService commonService;

    private static final List<RequestMatcher> NO_LOGIN_MATCHERS = List.of(
            new AntPathRequestMatcher("/api/chat/v1/chats/all", "GET"),
            new AntPathRequestMatcher("/api/chat/v1/chat-rooms", "GET"),
            new AntPathRequestMatcher("/api/chat/v1/chat-rooms/all", "GET"),
            new AntPathRequestMatcher("/api/chat/v1/chat-rooms/roomId=*", "GET"),
            new AntPathRequestMatcher("/api/chat/v1/chat-participants/all", "GET")
    );

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return NO_LOGIN_MATCHERS.stream().anyMatch(matcher -> matcher.matches(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        final String authorizationHeader = request.getHeader(AUTHORIZATION);
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token;
        try {
            token = authorizationHeader.split(" ")[1];
        } catch (Exception e) {
            log.error("토큰 추출에 실패했습니다");
            filterChain.doFilter(request, response);
            return;
        }

        if (!JwtUtil.validateToken(token)) {
            log.info("토큰이 유효하지 않습니다");
            filterChain.doFilter(request, response);
            return;
        }

        Long userId = JwtUtil.getId(token);
        if (JwtUtil.extractAllClaims(token).get("uuId") == null) {
            try {
                userId = commonService.fetchUserFromAuthService(authorizationHeader).getUserId();
            } catch (HttpClientErrorException e) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"statusCode\":\"4010\",\"data\":null,\"message\":\"유효하지 않은 회원 토큰입니다.\"}");
                return;
            } catch (RestClientException e) {
                log.warn("인증 서비스에 연결하지 못했습니다.", e);
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"statusCode\":\"5030\",\"data\":null,\"message\":\"인증 서비스를 사용할 수 없습니다.\"}");
                return;
            }
        }
        log.info("Access user's userId = {}", userId);

        UsernamePasswordAuthenticationToken authenticationToken = new UsernamePasswordAuthenticationToken(
                userId, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authenticationToken);

        filterChain.doFilter(request, response);
    }
}
