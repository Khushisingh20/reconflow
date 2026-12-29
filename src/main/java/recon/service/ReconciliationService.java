package recon.service;

import recon.model.Payment;
import recon.model.Row;
import recon.util.PaymentParser;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

public final class ReconciliationService {
    private ReconciliationService() {}

    public static List<Row> reconcile(List<String> ledger, List<String> settlement) {
        return reconcile(PaymentParser.parse(ledger), PaymentParser.parse(settlement));
    }

    static List<Row> reconcile(Map<String, List<Payment>> left, Map<String, List<Payment>> right) {
        var ids = new TreeSet<>(left.keySet());
        ids.addAll(right.keySet());
        return ids.stream()
                .map(id -> new Row(id, compare(left.getOrDefault(id, List.of()),
                        right.getOrDefault(id, List.of()))))
                .toList();
    }

    private static String compare(List<Payment> ledger, List<Payment> settlement) {
        if (ledger.size() > 1 || settlement.size() > 1) return "DUPLICATE_ID";
        if (ledger.isEmpty()) return "MISSING_LEDGER";
        if (settlement.isEmpty()) return "MISSING_SETTLEMENT";

        Payment a = ledger.getFirst();
        Payment b = settlement.getFirst();
        if (!a.currency().equals(b.currency())) return "CURRENCY_MISMATCH";
        return a.amount().compareTo(b.amount()) == 0 ? "MATCH" : "AMOUNT_MISMATCH";
    }
}
