package recon.model;

import java.util.List;

public record ReconciliationReport(List<Row> results, int matchedCount, int mismatchCount,
                                   int duplicateCount, int missingLedgerCount, int missingSettlementCount) {
    public static ReconciliationReport from(List<Row> results) {
        int matched = 0, mismatched = 0, duplicate = 0, missingLedger = 0, missingSettlement = 0;
        for (Row row : results) {
            switch (row.status()) {
                case "MATCH" -> matched++;
                case "AMOUNT_MISMATCH", "CURRENCY_MISMATCH" -> mismatched++;
                case "DUPLICATE_ID" -> duplicate++;
                case "MISSING_LEDGER" -> missingLedger++;
                case "MISSING_SETTLEMENT" -> missingSettlement++;
                default -> throw new IllegalStateException("Unknown reconciliation status");
            }
        }
        return new ReconciliationReport(results, matched, mismatched, duplicate, missingLedger, missingSettlement);
    }
}
