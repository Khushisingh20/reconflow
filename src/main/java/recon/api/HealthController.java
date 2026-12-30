package recon.api;

import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
public class HealthController {
    private final JdbcTemplate db;

    public HealthController(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping("/healthz")
    public String ready() {
        db.queryForObject("SELECT 1", Integer.class);
        return "ok";
    }
}
