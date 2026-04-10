package com.finders.app.auth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // 1. CSRF 보안 비활성화 (REST API이므로 필수)
                .csrf(csrf -> csrf.disable())

                // 2. H2 콘솔이나 기타 프레임 사용을 위한 설정 (나중을 위해 미리 추가)
                .headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::sameOrigin))

                // 3. 기본적인 인증 방식(Form, Basic) 모두 끄기
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)

                // 4. 경로별 권한 설정
                .authorizeHttpRequests(auth -> auth
                        // 이메일 인증 관련 모든 경로 허용
                        .requestMatchers("/api/v1/auth/email/**").permitAll()
                        .requestMatchers("/api/v1/auth/join").permitAll()
                        .requestMatchers("/api/v1/auth/withdraw").permitAll()
                        .requestMatchers("/error").permitAll() // 에러 페이지 접근 허용
                        // todo: 그 외 모든 요청은 일단 차단 (나중에 하나씩 풀 예정)
                        .anyRequest().authenticated()
                );

        return http.build();
    }
}