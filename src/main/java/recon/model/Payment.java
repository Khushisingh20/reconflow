package recon.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.math.BigDecimal;

public record Payment(String currency, @JsonFormat(shape = JsonFormat.Shape.STRING) BigDecimal amount) {}
