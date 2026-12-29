package com.workmitra.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.service.AccountService;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.MvcRequestMatcher;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.servlet.handler.HandlerMappingIntrospector;

@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
class SecurityConfig {
    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, JwtTokens tokens, AccountService accounts, ObjectMapper json,
            HandlerMappingIntrospector introspector) throws Exception {
        var mvc = new MvcRequestMatcher.Builder(introspector);
        var owner = mvc.pattern("/api/v1/workers/me/**");
        var privateRoutes = new OrRequestMatcher(owner, mvc.pattern("/api/v1/bookings/**"),
                mvc.pattern("/api/v1/service-requests/**"), mvc.pattern("/api/v1/quotations/**"));
        var publicWorkerReads = new AndRequestMatcher(new NegatedRequestMatcher(owner), new OrRequestMatcher(
                mvc.pattern(HttpMethod.GET, "/api/v1/skills"),
                mvc.pattern(HttpMethod.GET, "/api/v1/workers"),
                mvc.pattern(HttpMethod.GET, "/api/v1/workers/{workerId}")));
        var publicRequests = new OrRequestMatcher(
                publicWorkerReads,
                new AntPathRequestMatcher("/api/v1/auth/register/customer", "POST"),
                new AntPathRequestMatcher("/api/v1/auth/register/worker", "POST"),
                new AntPathRequestMatcher("/api/v1/auth/login", "POST"));
        var errors = new SecurityErrors(json);

        return http
                .cors(Customizer.withDefaults())
                .headers(headers -> headers.addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(privateRoutes,
                        (request, response) -> response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store"))))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(config -> config
                        .authenticationEntryPoint((request, response, failure) -> errors.write(response, Error.UNAUTHORIZED))
                        .accessDeniedHandler((request, response, failure) -> errors.write(response, Error.FORBIDDEN)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/api/v1/**").permitAll()
                        .requestMatchers(owner).hasRole("WORKER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/bookings/mine", "/api/v1/bookings/{bookingId}")
                            .hasAnyRole("CUSTOMER", "WORKER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/service-requests", "/api/v1/bookings",
                                "/api/v1/quotations/{quotationId}/respond",
                                "/api/v1/bookings/{bookingId}/assignments/{assignmentId}/completion/respond")
                            .hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{bookingId}/cancel")
                            .hasAnyRole("CUSTOMER", "WORKER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/bookings/{bookingId}/assignments/{assignmentId}/**")
                            .hasRole("WORKER")
                        .requestMatchers(publicRequests).permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(new BearerTokenFilter(publicRequests, tokens, accounts, errors),
                        AnonymousAuthenticationFilter.class)
                .build();
    }

    @Bean
    UrlBasedCorsConfigurationSource corsConfigurationSource(
            @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5173}") String allowedOrigins) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::strip)
                .filter(origin -> !origin.isEmpty()).toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of(HttpHeaders.AUTHORIZATION, HttpHeaders.CONTENT_TYPE));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/v1/**", config);
        return source;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
