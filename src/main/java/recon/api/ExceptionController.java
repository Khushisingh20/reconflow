package recon.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import recon.service.ExceptionService;
import recon.service.ExceptionService.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/exceptions")
@Tag(name = "Exception resolution", description = "Owner or assigned reviewer scope. POST requires CSRF and the current case version. Stale transitions return 409.")
public class ExceptionController {
    private final ExceptionService service;

    public ExceptionController(ExceptionService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Search visible exceptions by transaction ID, workflow status and reconciliation reason")
    public Queue list(Authentication user, @RequestParam(defaultValue = "") String q,
                      @RequestParam(required = false) Status status, @RequestParam(defaultValue = "") String reason,
                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return service.list(user, q, status, reason, page, size);
    }

    @GetMapping("/stats")
    @Operation(summary = "Count visible exceptions by workflow status")
    public Counts stats(Authentication user) {
        return service.counts(user);
    }

    @GetMapping("/reviewers")
    @Operation(summary = "List eligible reviewer usernames for an analyst")
    public List<String> reviewers(Authentication user) {
        return service.reviewers(user);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read one exception, its supporting payments and chronological audit events")
    public Detail detail(Authentication user, @PathVariable UUID id) {
        return service.detail(user, id);
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Analyst submits an open or rejected exception with comments and a reviewer")
    public Detail submit(Authentication user, @PathVariable UUID id, @RequestBody Submission submission) {
        return service.submit(user, id, submission);
    }

    @PostMapping("/{id}/decision")
    @Operation(summary = "Assigned reviewer approves or rejects a pending exception. Rejection requires comments.")
    public Detail decide(Authentication user, @PathVariable UUID id, @RequestBody Review review) {
        return service.decide(user, id, review);
    }
}
