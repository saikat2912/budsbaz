package com.budsbaz.admin;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

/**
 * Admin panel security: session-based, CSRF-protected, two steps.
 * Step 1 (form login) grants {@code ADMIN_PASSWORD_OK} only; step 2 (/admin/totp) upgrades the
 * session to {@code ROLE_ADMIN}. Runs before the API chain, which handles everything else.
 */
@Configuration
class AdminSecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecurityContextRepository adminSecurityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    @Order(1)
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http, AdminUsers adminUsers,
                                                 SecurityContextRepository adminSecurityContextRepository) throws Exception {
        http
                .securityMatcher("/admin", "/admin/**")
                .userDetailsService(adminUsers)
                .securityContext(context -> context.securityContextRepository(adminSecurityContextRepository))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/admin/login").permitAll()
                        .requestMatchers("/admin/totp", "/admin/totp/**").hasAuthority(AdminUsers.PASSWORD_VERIFIED)
                        .anyRequest().hasAuthority(AdminUsers.ADMIN_ROLE))
                .formLogin(form -> form
                        .loginPage("/admin/login")
                        .loginProcessingUrl("/admin/login")
                        .defaultSuccessUrl("/admin/totp", true)
                        .failureUrl("/admin/login?error"))
                .logout(logout -> logout
                        .logoutUrl("/admin/logout")
                        .logoutSuccessUrl("/admin/login?logout"))
                .exceptionHandling(errors -> errors.accessDeniedHandler((request, response, denied) -> {
                    // Password-only sessions go to the code step; fully signed-in admins go home.
                    Authentication current = SecurityContextHolder.getContext().getAuthentication();
                    boolean fullAdmin = current != null && current.getAuthorities().stream()
                            .anyMatch(a -> AdminUsers.ADMIN_ROLE.equals(a.getAuthority()));
                    response.sendRedirect(request.getContextPath() + (fullAdmin ? "/admin" : "/admin/totp"));
                }))
                .headers(headers -> headers.frameOptions(frame -> frame.deny()));
        return http.build();
    }
}
