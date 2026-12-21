package com.venuenexus.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.venuenexus.session.config.SessionProperties;
import com.venuenexus.session.service.OrderViewFilter;
import com.venuenexus.session.service.OrderViewTokenService;
import com.venuenexus.session.service.PaymentInFlightGuard;
import com.venuenexus.session.service.RedisSessionRevocationService;
import com.venuenexus.session.service.SessionActivityFilter;
import com.venuenexus.session.service.SessionCredentialService;
import com.venuenexus.session.service.SessionServiceImpl;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Clock;

/**
 * Dual-chain Spring Security configuration:
 * <ul>
 *     <li>{@code /api/v1/staff/**}: Keycloak JWT validation + {@link KeycloakJwtAuthenticationConverter} + {@link StaffContextFilter}.</li>
 *     <li>{@code /api/v1/customer/**}: Customer session &amp; order-view credential filter chain.</li>
 *     <li>Everything else: denied by default, except {@code /actuator/health}.</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    ApiSecurityErrorWriter apiSecurityErrorWriter(ObjectMapper objectMapper) {
        return new ApiSecurityErrorWriter(objectMapper);
    }

    @Bean
    KeycloakJwtAuthenticationConverter keycloakJwtAuthenticationConverter() {
        return new KeycloakJwtAuthenticationConverter();
    }

    @Bean
    @Order(2)
    SecurityFilterChain staffSecurityFilterChain(
            HttpSecurity http,
            ApiSecurityErrorWriter errorWriter,
            KeycloakJwtAuthenticationConverter jwtConverter
    ) throws Exception {
        StaffContextFilter staffContextFilter = new StaffContextFilter(errorWriter);
        return http
                .securityMatcher("/api/v1/staff/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(errorWriter)
                        .accessDeniedHandler(errorWriter)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtConverter))
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorWriter)
                        .accessDeniedHandler(errorWriter)
                )
                .addFilterAfter(staffContextFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain customerSecurityFilterChain(
            HttpSecurity http,
            ApiSecurityErrorWriter errorWriter,
            ObjectProvider<SessionCredentialService> credentialServiceProvider,
            ObjectProvider<OrderViewTokenService> orderViewTokenServiceProvider,
            ObjectProvider<RedisSessionRevocationService> revocationServiceProvider,
            ObjectProvider<SessionServiceImpl> sessionServiceProvider,
            ObjectProvider<SessionProperties> propertiesProvider,
            ObjectProvider<PaymentInFlightGuard> paymentInFlightGuardProvider,
            ObjectProvider<Clock> clockProvider
    ) throws Exception {
        http
                .securityMatcher("/api/v1/customer/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorWriter)
                        .accessDeniedHandler(errorWriter)
                );
        SessionCredentialService credSvc = credentialServiceProvider.getIfAvailable();
        RedisSessionRevocationService revSvc = revocationServiceProvider.getIfAvailable();
        SessionServiceImpl sessSvc = sessionServiceProvider.getIfAvailable();
        SessionProperties props = propertiesProvider.getIfAvailable();
        if (credSvc != null && revSvc != null && sessSvc != null && props != null) {
            OrderViewTokenService ovSvc = orderViewTokenServiceProvider.getIfAvailable();
            OrderViewFilter orderViewFilter = ovSvc != null
                    ? new OrderViewFilter(ovSvc, revSvc, sessSvc, errorWriter)
                    : null;
            http.addFilterBefore(
                    new SessionActivityFilter(
                            credSvc,
                            revSvc,
                            sessSvc,
                            props,
                            errorWriter,
                            clockProvider.getIfAvailable(Clock::systemUTC),
                            orderViewFilter,
                            paymentInFlightGuardProvider.getIfAvailable()
                    ),
                    UsernamePasswordAuthenticationFilter.class
            );
        }
        return http.build();
    }

    @Bean
    @Order(4)
    SecurityFilterChain defaultDenyFilterChain(
            HttpSecurity http,
            ApiSecurityErrorWriter errorWriter
    ) throws Exception {
        return http
                .securityMatcher("/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .anyRequest().denyAll()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(errorWriter)
                        .accessDeniedHandler(errorWriter)
                )
                .build();
    }
}
