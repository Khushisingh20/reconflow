package recon.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Profile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Locale;

@Configuration
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    UserDetailsService users(JdbcTemplate db) {
        return name -> db.query("select username, password_hash, role from app_account where username = ?",
                (rs, i) -> User.withUsername(rs.getString(1)).password(rs.getString(2))
                        .roles(rs.getString(3)).build(), name.toLowerCase(Locale.ROOT))
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
    }

    @Bean
    @Profile("!cloud")
    SecurityFilterChain api(HttpSecurity http, @Value("${server.servlet.session.cookie.name}") String cookie) throws Exception {
        // Vite and NGINX proxy /api on the same origin.
        return http
                .requestCache(cache -> cache.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/healthz", "/api/v1/auth/session", "/swagger-ui.html",
                                "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/register").anonymous()
                        .requestMatchers(HttpMethod.GET, "/api/v1/exceptions/reviewers").hasRole("ANALYST")
                        .requestMatchers(HttpMethod.GET, "/api/v1/exceptions", "/api/v1/exceptions/*")
                                .hasAnyRole("ANALYST", "REVIEWER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/exceptions/*/submit").hasRole("ANALYST")
                        .requestMatchers(HttpMethod.POST, "/api/v1/exceptions/*/decision").hasRole("REVIEWER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/reconciliations").hasAnyRole("ANALYST", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/reconciliations", "/api/v1/reconciliations/*")
                                .hasAnyRole("ANALYST", "REVIEWER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/accounts").hasRole("ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((req, res, e) -> res.setStatus(401))
                        .accessDeniedHandler((req, res, e) -> res.setStatus(403)))
                .formLogin(login -> login.loginProcessingUrl("/api/v1/auth/login")
                        .successHandler((req, res, auth) -> res.setStatus(204))
                        .failureHandler((req, res, e) -> res.setStatus(401)))
                .logout(logout -> logout.logoutUrl("/api/v1/auth/logout")
                        .deleteCookies(cookie)
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
                .build();
    }
}
