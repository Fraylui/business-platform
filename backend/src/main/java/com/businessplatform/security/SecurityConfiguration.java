package com.businessplatform.security;

import com.businessplatform.identity.SessionAuthenticationFilter;
import com.businessplatform.identity.SessionService;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfException;

/** Denies by default. Routes outside the API do not exist and API routes need a valid session. */
@Configuration(proxyBeanMethods = false)
class SecurityConfiguration {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, SessionService sessions, @Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled)
            throws Exception {
        return http
                .authorizeHttpRequests(requests -> {
                    if (apiDocsEnabled) {
                        requests.requestMatchers("/v3/api-docs").permitAll();
                    }
                    // A download written while it is read finishes on a second, async dispatch of a request that was already
                    // authorized; it carries no new input, so it is not checked again.
                    requests.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll();
                    requests.requestMatchers("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")
                            .permitAll()
                            .requestMatchers(HttpMethod.POST, PublicActions.PATHS)
                            .permitAll()
                            .requestMatchers(HttpMethod.GET, PublicActions.READS)
                            .permitAll()
                            .requestMatchers("/api/v1/**")
                            .authenticated()
                            .anyRequest()
                            .denyAll();
                })
                .addFilterBefore(new SessionAuthenticationFilter(sessions), UsernamePasswordAuthenticationFilter.class)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, failure) ->
                                ProblemResponse.write(response, 401, "UNAUTHENTICATED", "Tu sesión terminó. Vuelve a ingresar."))
                        .accessDeniedHandler((request, response, failure) -> {
                            if (failure instanceof CsrfException) {
                                ProblemResponse.write(response, 403, "CSRF_INVALID", "Recarga la página e inténtalo otra vez.");
                            } else {
                                ProblemResponse.write(response, 403, "FORBIDDEN", "No tienes permiso para hacer esto.");
                            }
                        }))
                .csrf(csrf -> csrf.spa().ignoringRequestMatchers(PublicActions.PATHS))
                .headers(Customizer.withDefaults())
                .build();
    }

    /** Sessions are the only way in; password checks live in the identity module. */
    @Bean
    AuthenticationManager authenticationManager() {
        return authentication -> {
            throw new BadCredentialsException("Authentication is handled by sessions");
        };
    }
}
