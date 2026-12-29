package recon.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import recon.model.Payment;
import recon.model.Row;
import recon.model.TransactionResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ExceptionService {
    public enum Status { OPEN, PENDING_REVIEW, REJECTED, RESOLVED }
    public enum Decision { APPROVE, REJECT }
    public record Submission(Integer version, String reviewer, String comments) {}
    public record Review(Integer version, Decision decision, String comments) {}
    public record Item(UUID id, String transactionId, String reason, String maker, String reviewer,
                       Status status, int version, Instant updatedAt) {}
    public record Event(String actor, Instant timestamp, String previousStatus, String newStatus,
                        String reviewer, String comments) {}
    public record Detail(Item item, TransactionResult transaction, List<Event> events) {}
    public record Queue(List<Item> content, long totalElements, long totalPages) {}
    public record Counts(long open, long pendingReview, long resolved, long rejected) {}

    private static final String FIELDS = """
            SELECT c.id, c.transaction_id, t.status AS reason, r.owner_name, c.reviewer,
                   c.status, c.version, c.updated_at
            """;
    private static final String BASE = """
             FROM exception_case c JOIN reconciliation r ON r.id = c.report_id
             JOIN transaction_result t ON t.reconciliation_id = c.report_id AND t.id = c.transaction_id
             WHERE r.owner_name IS NOT NULL AND t.status <> 'MATCH' AND
            """;
    private static final RowMapper<Item> ITEM = (rs, i) -> new Item(rs.getObject("id", UUID.class),
            rs.getString("transaction_id"), rs.getString("reason"), rs.getString("owner_name"),
            rs.getString("reviewer"), Status.valueOf(rs.getString("status")), rs.getInt("version"),
            rs.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate db;

    public ExceptionService(JdbcTemplate db) {
        this.db = db;
    }

    private static String scope(Authentication user) {
        boolean reviewer = user.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_REVIEWER"));
        return BASE + (reviewer ? " c.reviewer = ? " : " r.owner_name = ? ");
    }

    public List<String> reviewers(Authentication user) {
        return db.queryForList("SELECT username FROM app_account WHERE role='REVIEWER' AND username<>? ORDER BY username",
                String.class, user.getName());
    }

    public Queue list(Authentication user, String q, Status status, String reason, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || q.length() > 64) {
            throw new IllegalArgumentException("Use a search of up to 64 characters, page >= 0 and size 1-100.");
        }
        String where = scope(user) + " AND strpos(lower(c.transaction_id),lower(?)) > 0";
        var args = new ArrayList<Object>(List.of(user.getName(), q.strip()));
        if (status != null) {
            where += " AND c.status = ?";
            args.add(status.name());
        }
        if (!reason.isBlank()) {
            where += " AND t.status = ?";
            args.add(reason);
        }
        long count = db.queryForObject("SELECT count(*)" + where, Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        var rows = db.query(FIELDS + where + " ORDER BY c.updated_at DESC, c.id DESC LIMIT ? OFFSET ?",
                ITEM, args.toArray());
        return new Queue(rows, count, (count + size - 1) / size);
    }

    public Counts counts(Authentication user) {
        return db.queryForObject("""
                SELECT count(*) FILTER (WHERE c.status='OPEN'),
                       count(*) FILTER (WHERE c.status='PENDING_REVIEW'),
                       count(*) FILTER (WHERE c.status='RESOLVED'),
                       count(*) FILTER (WHERE c.status='REJECTED')
                """ + scope(user), (rs, i) -> new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                rs.getLong(4)), user.getName());
    }

    private Item find(Authentication user, UUID id, boolean lock) {
        return db.query(FIELDS + scope(user) + " AND c.id = ?" + (lock ? " FOR UPDATE OF c" : ""),
                ITEM, user.getName(), id).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Exception not found"));
    }

    public Detail detail(Authentication user, UUID id) {
        var item = find(user, id, false);
        List<Payment> ledger = new ArrayList<>(), settlement = new ArrayList<>();
        db.query("""
                SELECT p.ledger, p.currency, p.amount FROM source_payment p
                JOIN exception_case c ON c.report_id=p.reconciliation_id AND c.transaction_id=p.transaction_id
                WHERE c.id=? ORDER BY p.position
                """, rs -> {
            var side = rs.getBoolean(1) ? ledger : settlement;
            side.add(new Payment(rs.getString(2), new BigDecimal(rs.getString(3))));
        }, id);
        boolean known = !ledger.isEmpty() || !settlement.isEmpty();
        var result = TransactionResult.from(new Row(item.transactionId(), item.reason()),
                known ? ledger : null, known ? settlement : null);
        var events = db.query("""
                SELECT actor, occurred_at, previous_status, new_status, reviewer, comments
                FROM exception_event WHERE case_id=? ORDER BY version
                """, (rs, i) -> new Event(rs.getString(1), rs.getTimestamp(2).toInstant(),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6)), id);
        return new Detail(item, result, events);
    }

    @Transactional
    public Detail submit(Authentication user, UUID id, Submission request) {
        var item = find(user, id, true);
        if (item.status() != Status.OPEN && item.status() != Status.REJECTED) throw stale();
        if (item.maker().equals(request.reviewer()) || !Boolean.TRUE.equals(db.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM app_account WHERE username=? AND role='REVIEWER')",
                Boolean.class, request.reviewer()))) {
            throw new IllegalArgumentException("Choose a different user with the reviewer role.");
        }
        change(item, request.version(), user.getName(), request.reviewer(), Status.PENDING_REVIEW, request.comments());
        return detail(user, id);
    }

    @Transactional
    public Detail decide(Authentication user, UUID id, Review request) {
        var item = find(user, id, true);
        if (item.maker().equals(user.getName()) || !user.getName().equals(item.reviewer())) {
            throw new ResponseStatusException(FORBIDDEN, "Only the independent assigned reviewer can decide.");
        }
        if (item.status() != Status.PENDING_REVIEW) throw stale();
        if (request.decision() == null) throw new IllegalArgumentException("Choose approve or reject.");
        var next = request.decision() == Decision.APPROVE ? Status.RESOLVED : Status.REJECTED;
        change(item, request.version(), user.getName(), item.reviewer(), next, request.comments());
        return detail(user, id);
    }

    private static ResponseStatusException stale() {
        return new ResponseStatusException(CONFLICT, "This exception has changed. Refresh before continuing.");
    }

    private void change(Item item, Integer version, String actor, String reviewer, Status next, String comments) {
        if (version == null) throw new IllegalArgumentException("Supply the current version.");
        if (version != item.version()) throw stale();
        String text = comments == null ? "" : comments.strip();
        if (text.length() > 2000 || text.isEmpty() && next != Status.RESOLVED) {
            throw new IllegalArgumentException("Enter a comment of 1–2000 characters.");
        }
        // The row lock serializes decisions. Version also rejects old tabs after a resubmission.
        db.update("""
                WITH changed AS (
                    UPDATE exception_case SET reviewer=?, status=?, version=version+1, updated_at=clock_timestamp()
                    WHERE id=? RETURNING id, version, updated_at, status, reviewer
                )
                INSERT INTO exception_event(case_id, version, actor, occurred_at, previous_status, new_status, reviewer, comments)
                SELECT id, version, ?, updated_at, ?, status, reviewer, ? FROM changed
                """, reviewer, next.name(), item.id(), actor, item.status().name(), text);
    }
}
