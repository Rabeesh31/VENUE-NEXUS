package com.venuenexus.session.config;

import com.venuenexus.security.ApiSecurityErrorWriter;
import com.venuenexus.session.service.RedisSessionRevocationService;
import com.venuenexus.session.service.SessionActivityFilter;
import com.venuenexus.session.service.SessionCredentialService;
import com.venuenexus.security.filter.CustomerSessionAuthenticationFilter.OrderViewVerifier;
import com.venuenexus.session.service.SessionServiceImpl;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;

/**
 * Customer session credential filter chain ({@code @Order(3)}) for {@code /api/v1/customer/**}.
 * Unauthenticated OTP endpoints under {@code /api/v1/customer/otp/**} are matched earlier by
 * {@code SecurityConfig} ({@code @Order(1)}).
 */
@Configuration
public class SessionSecurityConfig {

    @Bean
    @Order(2)
    SecurityFilterChain customerOtpFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher("/api/v1/customer/otp/**")
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain customerSessionFilterChain(
            HttpSecurity http,
            ApiSecurityErrorWriter errorWriter,
            SessionCredentialService credentialService,
            RedisSessionRevocationService revocationService,
            SessionServiceImpl sessionService,
            SessionProperties properties,
            Clock clock,
            OrderViewVerifier orderViewVerifier
    ) throws Exception {
        SessionActivityFilter activityFilter = new SessionActivityFilter(
                credentialService,
                revocationService,
                sessionService,
                properties,
                errorWriter,
                clock,
                orderViewVerifier
        );
        return http
                .securityMatcher("/api/v1/customer/**")
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().hasAnyRole("CUSTOMER_SESSION", "ORDER_VIEW"))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorWriter)
                        .accessDeniedHandler(errorWriter))
                .addFilterBefore(activityFilter, AnonymousAuthenticationFilter.class)
                .build();
    }
}
