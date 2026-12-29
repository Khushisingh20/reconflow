package recon.security;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/v1")
public class AccountController {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder encoder;

    public AccountController(JdbcTemplate db, BCryptPasswordEncoder encoder) {
        this.db = db;
        this.encoder = encoder;
    }

    public record Session(String username, String role, String csrf) {}

    @GetMapping("/auth/session")
    public Session session(Authentication user, CsrfToken token) {
        if (user == null) return new Session(null, null, token.getToken());
        return new Session(user.getName(), user.getAuthorities().iterator().next().getAuthority()
                .substring("ROLE_".length()), token.getToken());
    }

    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    public void register(@RequestBody Map<String, Object> fields) {
        if (!fields.keySet().equals(Set.of("username", "password"))
                || !(fields.get("username") instanceof String username)
                || !(fields.get("password") instanceof String password)) {
            throw new IllegalArgumentException("Only username and password are accepted.");
        }
        if (!username.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{2,47}")) {
            throw new IllegalArgumentException("Enter a valid username (3–48 characters).");
        }
        if (password.isBlank() || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Use at least 12 characters and at most 72 UTF-8 bytes.");
        }
        int created = db.update("insert into app_account(username, password_hash) values (?, ?) on conflict do nothing",
                username.toLowerCase(Locale.ROOT), encoder.encode(password));
        if (created == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Username unavailable.");
    }

    public record AccountCount(String role, long count) {}

    @GetMapping("/admin/accounts")
    public java.util.List<AccountCount> counts() {
        return db.query("select role, count(*) from app_account group by role order by role",
                (rs, i) -> new AccountCount(rs.getString(1), rs.getLong(2)));
    }
}
