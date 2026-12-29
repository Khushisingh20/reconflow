package recon.model;

import java.util.List;

public record TransactionResult(String id, String status, List<Payment> ledger,
                                List<Payment> settlement, String difference) {
    public static TransactionResult from(Row row, List<Payment> ledger, List<Payment> settlement) {
        String difference = null;
        if (ledger != null && settlement != null && ledger.size() == 1 && settlement.size() == 1) {
            Payment left = ledger.getFirst();
            Payment right = settlement.getFirst();
            if (left.currency().equals(right.currency())) {
                difference = left.amount().subtract(right.amount()).toPlainString();
            }
        }
        return new TransactionResult(row.id(), row.status(), ledger, settlement, difference);
    }
}
