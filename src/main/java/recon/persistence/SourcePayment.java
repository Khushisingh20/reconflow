package recon.persistence;

import jakarta.persistence.Embeddable;
import recon.model.Payment;

import java.math.BigDecimal;

@Embeddable
public record SourcePayment(String transactionId, boolean ledger, String currency, String amount) {
    public SourcePayment(String id, boolean ledger, Payment payment) {
        this(id, ledger, payment.currency(), payment.amount().toPlainString());
    }

    public Payment payment() {
        return new Payment(currency, new BigDecimal(amount));
    }
}
