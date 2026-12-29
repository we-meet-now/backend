package com.wemeetnow.chat_service.config;

import com.wemeetnow.chat_service.config.jwt.JwtFilter;
import com.wemeetnow.chat_service.service.CommonService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final CommonService commonService;

    @Value("${front.url}")
    private String frontUrl;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .addFilterBefore(corsFilter(), CorsFilter.class)
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .httpBasic(basic -> basic.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/chat/v1/notifications/**").authenticated()
                        .requestMatchers("/api/chat/v1/home-notifications/**").authenticated()
                        .requestMatchers(HttpMethod.GET,
                                "/api/chat/v1/chats/all",
                                "/api/chat/v1/chat-rooms",
                                "/api/chat/v1/chat-rooms/all",
                                "/api/chat/v1/chat-rooms/roomId=*",
                                "/api/chat/v1/chat-participants/all",
                                "/api/chat/v1/swagger-ui.html"
                        ).permitAll()
                        // Swagger UI 경로 허용
                        .requestMatchers(
                                "/api/chat/v1/swagger-ui/**",
                                "/api/chat/v1/api-docs/**",
                                "/api/chat/v1/api-docs.yaml",
                                "/api/chat/v1/message/ws-chat/**",
                                "/api/chat/v1/message/**",
                                "/api/chat/v1/chat-rooms/enter-room/**"
                        ).permitAll()
                        // 그 외 모든 요청은 인증 필요
                        .anyRequest().authenticated()
                )
                .addFilterBefore(new JwtFilter(commonService), UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        config.addAllowedOrigin(frontUrl);
        config.addAllowedOrigin("http://localhost:5173");
        config.addAllowedOrigin("http://localhost:3000");
        config.addAllowedHeader("*");
        config.addAllowedMethod("*");
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        return new CorsFilter(source);
    }
}
