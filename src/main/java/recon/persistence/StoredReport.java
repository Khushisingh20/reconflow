package recon.persistence;

import jakarta.persistence.*;
import recon.model.*;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.UUID;

@Entity
@Table(name = "reconciliation")
public class StoredReport {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private Instant createdAt;
    private String requestKey;
    private String ownerName;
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

    @ElementCollection
    @CollectionTable(name = "source_payment", joinColumns = @JoinColumn(name = "reconciliation_id"))
    @OrderColumn(name = "position")
    private List<SourcePayment> sources = new ArrayList<>();

    protected StoredReport() {}

    public StoredReport(String ownerName, String key, String fingerprint, ReconciliationReport report,
                        Map<String, List<Payment>> ledger, Map<String, List<Payment>> settlement) {
        this.requestKey = key;
        this.ownerName = ownerName;
        this.fingerprint = fingerprint;
        createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
        results = new ArrayList<>(report.results());
        ledger.forEach((id, payments) -> payments.forEach(p -> sources.add(new SourcePayment(id, true, p))));
        settlement.forEach((id, payments) -> payments.forEach(p -> sources.add(new SourcePayment(id, false, p))));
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
        Map<String, List<Payment>> ledger = new HashMap<>();
        Map<String, List<Payment>> settlement = new HashMap<>();
        for (var source : sources) {
            var side = source.ledger() ? ledger : settlement;
            side.computeIfAbsent(source.transactionId(), id -> new ArrayList<>()).add(source.payment());
        }
        // Pre-V2 reports have no sources. Null means unknown, an empty list means absent.
        return new ReportDetail(summary(), results.stream().map(row -> TransactionResult.from(row,
                sources.isEmpty() ? null : ledger.getOrDefault(row.id(), List.of()),
                sources.isEmpty() ? null : settlement.getOrDefault(row.id(), List.of()))).toList());
    }
}
