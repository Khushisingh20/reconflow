package recon.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import recon.model.ReportDetail;
import recon.model.ReportStatus;
import recon.model.ReportSummary;
import recon.service.ReportService;
import java.util.UUID;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
public class ReconciliationController {
    private final long maxBytes;

    private final ReportService reports;

    public ReconciliationController(MultipartProperties limits, ReportService reports) {
        this.reports = reports;
        maxBytes = limits.getMaxFileSize().toBytes();
    }

    @Operation(summary = "Get a saved report and all transaction results")
    @ApiResponse(responseCode = "404", description = "Unknown report ID")
    @ApiResponse(responseCode = "200", description = "Saved report", useReturnTypeSchema = true)
    @GetMapping("/api/v1/reconciliations/{id}")
    public ReportDetail get(@PathVariable UUID id) {
        return reports.get(id);
    }

    @Operation(summary = "List reports newest first, optionally filtered by report status",
            description = "Pages start at 0. Size must be between 1 and 100.")
    @GetMapping("/api/v1/reconciliations")
    public PagedModel<ReportSummary> history(@RequestParam(required = false) ReportStatus status,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return reports.history(status, page, size);
    }

    @Operation(summary = "Compare ledger and settlement payments",
            description = "Upload two UTF-8 CSVs (1 MiB each) with header id,currency,amount. "
                    + "Mismatch count includes currency and amount differences. Retries use the optional "
                    + "Idempotency-Key (1-128 visible ASCII characters) or the normalized file pair.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Sorted results and counts", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Missing file or invalid CSV"),
                    @ApiResponse(responseCode = "409", description = "Key reused with different files"),
                    @ApiResponse(responseCode = "413", description = "Upload too large"),
                    @ApiResponse(responseCode = "415", description = "Expected multipart form data")
            })
    @PostMapping(path = "/api/v1/reconciliations", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ReportDetail reconcile(@RequestHeader(value = "Idempotency-Key", required = false) String key,
                                          @RequestPart("ledger") MultipartFile ledger,
                                          @RequestPart("settlement") MultipartFile settlement) {
        return reports.submit(key, read(ledger), read(settlement));
    }

    private List<String> read(MultipartFile file) {
        if (file.getSize() > maxBytes) {
            throw new MaxUploadSizeExceededException(maxBytes);
        }
        if (file.isEmpty()) {
            throw new IllegalArgumentException(file.getName() + " must contain a CSV header");
        }
        try (var reader = new java.io.BufferedReader(new java.io.InputStreamReader(
                file.getInputStream(), StandardCharsets.UTF_8.newDecoder()))) {
            var lines = new java.util.ArrayList<String>();
            for (String line; (line = reader.readLine()) != null;) {
                lines.add(line);
            }
            return lines;
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read " + file.getName() + " as UTF-8 CSV", e);
        }
    }
}
