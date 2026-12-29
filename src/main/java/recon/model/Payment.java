package recon.model;

import java.math.BigDecimal;

public record Payment(String currency, BigDecimal amount) {}
