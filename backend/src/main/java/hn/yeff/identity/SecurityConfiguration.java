package hn.yeff.identity;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder.SecretKeyFactoryAlgorithm;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;

@Configuration
class SecurityConfiguration {
    @Bean
    ApplicationRunner initialTeacher(UserService users, @Value("${yeff.bootstrap-password}") String password) {
        return args -> users.initializeTeacher(password);
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new Pbkdf2PasswordEncoder("", 16, 600_000, SecretKeyFactoryAlgorithm.PBKDF2WithHmacSHA256);
    }

    @Bean
    AuthenticationManager authenticationManager(UserService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    HttpSessionSecurityContextRepository contexts() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    HttpSessionCsrfTokenRepository tokens() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, UserService users, ObjectMapper json,
                                 HttpSessionSecurityContextRepository contexts,
                                 HttpSessionCsrfTokenRepository tokens) throws Exception {
        return http
            .csrf(csrf -> csrf.csrfTokenRepository(tokens))
            .securityContext(sc -> sc.securityContextRepository(contexts))
            .requestCache(cache -> cache.disable())
            .logout(logout -> logout.disable())
            .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(
                "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; "
                + "form-action 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
                + "frame-src https://iframe.mediadelivery.net https://player.mediadelivery.net; "
                + "media-src 'self' blob:; connect-src 'self' https://video.bunnycdn.com")))
            .addFilterAfter(new CurrentAccountFilter(users), SecurityContextHolderFilter.class)
            .authorizeHttpRequests(rules -> rules
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers(CurrentAccountFilter.READINESS).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/csrf").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/api/auth/me", "/api/auth/password", "/api/auth/logout").authenticated()
                .requestMatchers(CurrentAccountFilter.DOCUMENTATION).hasRole("TEACHER")
                .requestMatchers("/api/teacher/**").hasRole("TEACHER")
                .requestMatchers("/api/student/**").hasRole("STUDENT")
                .requestMatchers("/api/**").denyAll()
                .requestMatchers(HttpMethod.GET, "/**").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/**").permitAll()
                .anyRequest().denyAll())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, exception) -> {
                    response.setStatus(401);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    json.writeValue(response.getOutputStream(), Map.of("message", "Iniciá sesión para continuar."));
                })
                .accessDeniedHandler((request, response, exception) -> {
                    response.setStatus(403);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    json.writeValue(response.getOutputStream(), Map.of("message",
                        "Acceso denegado o sesión vencida. Actualizá la página."));
                }))
            .build();
    }
}
