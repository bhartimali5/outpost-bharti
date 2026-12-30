package com.thub.outpost.common.security;

import com.thub.outpost.founder.repository.FounderRepository;
import com.thub.outpost.founder.security.JwtAuthFilter;
import com.thub.outpost.founder.security.OAuthLoginFailureHandler;
import com.thub.outpost.founder.security.OAuthLoginSuccessHandler;
import com.thub.outpost.founder.security.OnboardingGateFilter;
import com.thub.outpost.founder.security.TokenService;
import java.time.Duration;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * The API's security rules (OP-017).
 *
 * Every request passes through a chain of security filters before it reaches a controller. This class configures
 * that chain:
 * <ul>
 *   <li><b>Stateless.</b> No HTTP session: every request proves who it is with "Authorization: Bearer &lt;JWT&gt;".</li>
 *   <li><b>CSRF off.</b> CSRF attacks ride on cookies a browser sends automatically. A bearer token is never sent
 *       automatically, so there is nothing to forge.</li>
 *   <li><b>CORS from configuration</b> (outpost.security.cors.allowed-origins): only the listed frontends may call
 *       the API from a browser.</li>
 *   <li><b>JwtAuthFilter before UsernamePasswordAuthenticationFilter</b>: the token is checked early, so by the time
 *       authorization runs, the user is known.</li>
 *   <li><b>OnboardingGateFilter right after it</b> (OP-023): a signed-in founder who has not finished onboarding gets
 *       403 ONBOARDING_REQUIRED everywhere except the few URLs the onboarding screen needs.</li>
 *   <li><b>Rules</b>, checked top to bottom, first match wins: auth, health and API docs are public; everything
 *       else needs a valid token.</li>
 *   <li><b>Errors</b>: 401/403 from the chain are written as ProblemDetail by {@link JsonSecurityErrorHandler}.</li>
 *   <li><b>Google sign-in</b> (OP-020): Spring's oauth2Login runs the browser redirect flow at
 *       /oauth2/authorization/google and /login/oauth2/code/google; our handlers then send the browser to the
 *       frontend with a one-time login code. The explicit entry point above still applies, so API calls without a
 *       token get a 401, not a redirect to Google.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity // turns on @PreAuthorize on controllers (wall 2 for /api/v1/admin/**)
public class SecurityConfig {

    /** BCrypt work factor: each +1 doubles the time to hash (and to brute-force). 10 is the story's minimum. */
    static final int BCRYPT_STRENGTH = 10;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, TokenService tokens, FounderRepository founders,
            JsonSecurityErrorHandler errors, OAuthLoginSuccessHandler oauthSuccess,
            OAuthLoginFailureHandler oauthFailure) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults()) // uses the CorsConfigurationSource bean below
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // No browser login page, no Basic auth prompt, no /logout endpoint: this is a token API.
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .oauth2Login(oauth -> oauth
                        .successHandler(oauthSuccess)
                        .failureHandler(oauthFailure))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        // The dropdown lists the onboarding form and the grant filters need. Read-only and not
                        // personal, so public. GET only: any other method on these URLs still needs a token.
                        .requestMatchers(HttpMethod.GET, "/api/v1/lookups/**").permitAll()
                        // Anyone may apply to become a mentor (OP-040). POST only: the mentor listing stays private.
                        .requestMatchers(HttpMethod.POST, "/api/v1/mentors/apply").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // Wall 1 of 2 (OP-027): every admin URL needs role ADMIN, including controllers added later.
                        // Wall 2 is @PreAuthorize on each admin controller. hasRole("ADMIN") checks the authority
                        // "ROLE_ADMIN" (Spring adds the prefix), which AuthenticatedFounder.authorities() grants.
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .addFilterBefore(new JwtAuthFilter(tokens, founders), UsernamePasswordAuthenticationFilter.class)
                // Registered AFTER JwtAuthFilter has put the signed-in founder into the SecurityContext.
                .addFilterAfter(new OnboardingGateFilter(errors), JwtAuthFilter.class);
        return http.build();
    }

    /**
     * BCrypt: slow on purpose, and salted, so identical passwords get different hashes. The stored value carries its
     * algorithm, cost and salt ("$2a$10$..."), so the cost can be raised later without breaking existing hashes.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(BCRYPT_STRENGTH);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties cors) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(cors.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        config.setExposedHeaders(List.of("Location"));
        config.setAllowCredentials(false); // tokens travel in a header, not in cookies
        config.setMaxAge(Duration.ofHours(1)); // browsers may cache the preflight answer for an hour
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
