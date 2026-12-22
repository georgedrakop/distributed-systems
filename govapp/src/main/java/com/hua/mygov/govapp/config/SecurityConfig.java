package com.hua.mygov.govapp.config;

import com.hua.mygov.govapp.controller.mvc.error.UiAccessDeniedHandler;
import com.hua.mygov.govapp.controller.rest.error.RestApiAccessDeniedHandler;
import com.hua.mygov.govapp.controller.rest.error.RestApiAuthenticationEntryPoint;
import com.hua.mygov.govapp.core.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Security configuration.
 */
@Configuration
@EnableMethodSecurity // enables @PreAuthorize
public class SecurityConfig {

    /**
     * API chain "/api/v1/**" (stateless, JWT).
     */
    @Bean
    @Order(1)
    public SecurityFilterChain apiChain(final HttpSecurity http,
                                        final JwtAuthenticationFilter jwtAuthenticationFilter,
                                        final RestApiAuthenticationEntryPoint restApiAuthenticationEntryPoint,
                                        final RestApiAccessDeniedHandler restApiAccessDeniedHandler) throws Exception {
        http
                .securityMatcher("/api/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/**").permitAll()
                        .requestMatchers("/api/v1/services/**").permitAll()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/staff/**").hasRole("EMPLOYEE")
                        .requestMatchers("/api/v1/requests/**").hasRole("CITIZEN")
                        // Integration API (εξωτερικά συστήματα): ρόλος εδώ ΚΑΙ @PreAuthorize στη μέθοδο
                        .requestMatchers("/api/v1/user/**", "/api/v1/application/**").hasRole("INTEGRATION_READ")
                        .requestMatchers("/api/v1/**").authenticated()
                )
                .exceptionHandling(exh -> exh
                        .authenticationEntryPoint(restApiAuthenticationEntryPoint)
                        .accessDeniedHandler(restApiAccessDeniedHandler)
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /**
     * UI chain "/**" (stateful, cookie based, CSRF ενεργό).
     * Ο UiAccessDeniedHandler δίνει μήνυμα αντί για σκέτο 403 όταν έληξε η συνεδρία ή το αρχείο είναι πολύ μεγάλο.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain uiChain(final HttpSecurity http,
                                       final UiAccessDeniedHandler uiAccessDeniedHandler) throws Exception {
        http
                .securityMatcher("/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .requestMatchers("/css/**", "/js/**", "/images/**").permitAll()
                        // Τα σερβίρει το gateway (analytics-api). Αν φτάσουν εδώ (govapp χωρίς gateway): 404 και όχι
                        // redirect στο /login, αλλιώς μετά τη σύνδεση ο χρήστης θα κατέληγε στο /analytics.js.
                        .requestMatchers("/analytics.js", "/events").permitAll()
                        .requestMatchers("/", "/login", "/register", "/verify", "/verify/**", "/error").permitAll()
                        .requestMatchers("/catalog", "/catalog/**").permitAll()
                        // Ρόλοι ανά URL (πρώτο επίπεδο). Στους MVC controllers υπάρχει και @PreAuthorize ανά μέθοδο.
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/requests/department/**", "/appointments/department/**",
                                "/reports/department/**").hasRole("EMPLOYEE")
                        .anyRequest().authenticated()
                )
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        // Χωρίς "true": μετά τη σύνδεση επιστρέφει στη σελίδα που ζήτησε (αν υπάρχει), αλλιώς στην αρχική
                        .defaultSuccessUrl("/")
                        .failureUrl("/login?error")
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .deleteCookies("JSESSIONID")
                        .invalidateHttpSession(true)
                        .permitAll()
                )
                // Ο CsrfFilter χρησιμοποιεί τον ίδιο handler (CsrfConfigurer → exceptionHandling)
                .exceptionHandling(exh -> exh.accessDeniedHandler(uiAccessDeniedHandler))
                .httpBasic(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(final AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }
}