package com.wemeetnow.auth_service.config;

import com.wemeetnow.auth_service.config.jwt.JwtFilter;
import com.wemeetnow.auth_service.config.jwt.JwtUtil;
import com.wemeetnow.auth_service.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final UserService userService;
    private final JwtUtil jwtUtil;

    @Value("${front.url}")
    private String frontUrl;
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity) throws Exception {
        httpSecurity.addFilterBefore(corsFilter(), CorsFilter.class)
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(authorizeRequest ->
                        authorizeRequest
//                                .anyRequest().permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/join")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/login")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/auth/v1/users/check-email-duplicate")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/auth/v1/users/logout")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/reissue")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/get-id")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.GET, "/api/auth/v1/users/all")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.GET, "/api/auth/v1/friends/all")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/get-user-info")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/auth/v1/google-calendar/webhook")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/google-calendar/**")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/user-places/**")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/user-places")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.GET, "/api/auth/v1/friends/invitations")).authenticated()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/friend-request-notifications/**")).authenticated()
                                 // Guest tokens do not establish a SecurityContext, so the controller validates both token types.
                                 .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/auth/v1/users/set-username")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/login/page")).permitAll() // 카카오로그인 테스트용
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/stores/**")).permitAll() // 맛집 추천받기 테스트용
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/kakao/callback")).permitAll() // 카카오로그인 테스트용
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/swagger-ui/**")).permitAll() // Swagger-ui
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/swagger-ui.html")).permitAll() // Swagger-ui
                                .requestMatchers(AntPathRequestMatcher.antMatcher("/swagger-resources/**")).permitAll()
                                .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/api-docs/**")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/h2-console/**")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/favicon.ico")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher( "/api/auth/v1/error")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/create-random-username")).permitAll()
                                .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/email/**")).permitAll()
                                .requestMatchers(AntPathRequestMatcher.antMatcher(HttpMethod.POST, "/api/auth/v1/password-reset/**")).permitAll() // 비밀번호 찾기 (비로그인)
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/no-login/guest-browser-sessions/**")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/no-login/middle-crafts/**")).permitAll()
                                 .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/no-login/**")).permitAll()
                                .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/is-guest-token")).permitAll()
                                .requestMatchers(AntPathRequestMatcher.antMatcher("/api/auth/v1/users/get-guest-id")).permitAll() // 게스트 토큰 검증은 컨트롤러에서 직접 수행
                                .anyRequest().authenticated()
                        )
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(
                        headersConfigurer -> headersConfigurer.frameOptions(
                                HeadersConfigurer.FrameOptionsConfig::disable
                        )
                )
                .addFilterBefore(new JwtFilter(userService, jwtUtil), UsernamePasswordAuthenticationFilter.class);
        return httpSecurity.build();
    }
    @Bean
    public WebSecurityCustomizer webSecurityCustomizer() {
        // 정적 리소스 spring security 대상에서 제외
        return (web) ->
                web
                        .ignoring()
                        .requestMatchers(
                                PathRequest.toStaticResources().atCommonLocations()
                        );
    }

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        // application.properties의 front.url (환경별 관리, 쉼표로 복수 Origin 등록 가능)
        // 예: front.url=https://front-azure-iota.vercel.app,http://localhost:5173
        for (String origin : frontUrl.split(",")) {
            config.addAllowedOrigin(origin.trim());
        }
        config.addAllowedOrigin("http://localhost:5173"); // 로컬 개발 환경에서의 CORS 허용
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        return new CorsFilter(source);
    }
}
