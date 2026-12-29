package recon.model;

import java.time.Instant;
import java.util.UUID;

public record ReportSummary(UUID id, Instant createdAt, ReportStatus status, int matchedCount,
                            int mismatchCount, int duplicateCount, int missingLedgerCount,
                            int missingSettlementCount) {}
