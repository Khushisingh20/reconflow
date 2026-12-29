package recon.util;

import recon.model.Payment;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class PaymentParser {
    private static final Set<String> CURRENCIES = Set.of("INR", "USD", "EUR");

    private PaymentParser() {}

    public static Map<String, List<Payment>> parse(List<String> lines) {
        if (lines.isEmpty() || !lines.getFirst().equals("id,currency,amount")) {
            throw new IllegalArgumentException("Expected header id,currency,amount");
        }
        var payments = new HashMap<String, List<Payment>>();
        for (int i = 1; i < lines.size(); i++) {
            String[] fields = lines.get(i).split(",", -1);
            if (fields.length != 3 || !fields[0].matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")
                    || !CURRENCIES.contains(fields[1])
                    || !fields[2].matches("[0-9]{1,14}([.][0-9]{1,2})?")) {
                throw new IllegalArgumentException("Invalid row " + (i + 1));
            }
            var amount = new BigDecimal(fields[2]);
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Invalid row " + (i + 1));
            }
            payments.computeIfAbsent(fields[0], key -> new ArrayList<>())
                    .add(new Payment(fields[1], amount));
        }
        return payments;
    }
}
