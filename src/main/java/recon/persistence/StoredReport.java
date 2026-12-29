package recon.persistence;

import jakarta.persistence.*;
import recon.model.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "reconciliation")
public class StoredReport {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private Instant createdAt;
    private String requestKey;
    private String fingerprint;
    @Enumerated(EnumType.STRING)
    private ReportStatus status;
    private int matchedCount;
    private int mismatchCount;
    private int duplicateCount;
    private int missingLedgerCount;
    private int missingSettlementCount;

    @ElementCollection
    @CollectionTable(name = "transaction_result", joinColumns = @JoinColumn(name = "reconciliation_id"))
    @OrderColumn(name = "position")
    private List<Row> results;

    protected StoredReport() {}

    public StoredReport(String key, String fingerprint, ReconciliationReport report) {
        this.requestKey = key;
        this.fingerprint = fingerprint;
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        results = new ArrayList<>(report.results());
        matchedCount = report.matchedCount();
        mismatchCount = report.mismatchCount();
        duplicateCount = report.duplicateCount();
        missingLedgerCount = report.missingLedgerCount();
        missingSettlementCount = report.missingSettlementCount();
        status = matchedCount == results.size() ? ReportStatus.MATCHED : ReportStatus.HAS_EXCEPTIONS;
    }

    public boolean matches(String digest) {
        return fingerprint.equals(digest);
    }

    public ReportSummary summary() {
        return new ReportSummary(id, createdAt, status, matchedCount, mismatchCount,
                duplicateCount, missingLedgerCount, missingSettlementCount);
    }

    public ReportDetail detail() {
        return new ReportDetail(summary(), List.copyOf(results));
    }
}
