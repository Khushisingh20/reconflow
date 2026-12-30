package recon.security;

import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.transaction.support.TransactionTemplate;
import recon.service.ReportService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Configuration
@Profile("cloud")
class CloudDemo {
    // Outside the registration alphabet. No usable password or client-selected identity.
    private static final String OWNER = "demo:synthetic";

    private static void useDemoIdentity() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                OWNER, null, List.of(new SimpleGrantedAuthority("ROLE_DEMO"))));
        SecurityContextHolder.setContext(context);
    }

    @Bean
    SecurityFilterChain demoReads(HttpSecurity http) throws Exception {
        return http
                .requestCache(cache -> cache.disable())
                .logout(logout -> logout.disable())
                .addFilterBefore((request, response, chain) -> {
                    useDemoIdentity();
                    chain.doFilter(request, response);
                }, AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/assets/**", "/reconflow.svg",
                                "/healthz", "/api/v1/auth/session", "/api/v1/reconciliations",
                                "/api/v1/reconciliations/{id:[a-f0-9-]+}", "/api/v1/exceptions",
                                "/api/v1/exceptions/stats", "/api/v1/exceptions/{id:[a-f0-9-]+}").hasRole("DEMO")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.accessDeniedHandler((req, res, e) -> res.setStatus(403)))
                .build();
    }

    @Bean
    SmartInitializingSingleton seedDemo(JdbcTemplate db, TransactionTemplate tx, ReportService reports)
            throws IOException {
        var ledger = sample("ledger");
        var settlement = sample("settlement");
        return () -> {
            useDemoIdentity();
            try {
                tx.executeWithoutResult(status -> {
                    db.update("insert into app_account(username, password_hash) values (?, '!') on conflict do nothing", OWNER);
                    reports.submit("synthetic-v1", ledger, settlement);
                    status.flush(); // Make the JPA insert visible to the JDBC safety check.
                    if (!Boolean.TRUE.equals(db.queryForObject("""
                            select (select count(*) from app_account) = 1
                               and (select count(*) from reconciliation) = 1
                               and exists (select 1 from app_account where username = ? and password_hash = '!')
                            """, Boolean.class, OWNER))) {
                        throw new IllegalStateException("The public demo requires a dedicated synthetic database");
                    }
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        };
    }

    private static List<String> sample(String side) throws IOException {
        return new ClassPathResource("static/samples/demo-" + side + ".csv")
                .getContentAsString(StandardCharsets.UTF_8).lines().toList();
    }
}
