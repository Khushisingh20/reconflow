package recon.model;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import java.util.List;

public record ReportDetail(@JsonUnwrapped ReportSummary summary, List<TransactionResult> results) {}
