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
import recon.model.ReconciliationReport;
import recon.service.ReconciliationService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
public class ReconciliationController {
    private final long maxBytes;

    public ReconciliationController(MultipartProperties limits) {
        maxBytes = limits.getMaxFileSize().toBytes();
    }

    @Operation(summary = "Compare ledger and settlement payments",
            description = "Upload two UTF-8 CSVs (1 MiB each) with header id,currency,amount. "
                    + "Mismatch count includes currency and amount differences.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Sorted results and counts", useReturnTypeSchema = true),
                    @ApiResponse(responseCode = "400", description = "Missing file or invalid CSV"),
                    @ApiResponse(responseCode = "413", description = "Upload too large"),
                    @ApiResponse(responseCode = "415", description = "Expected multipart form data")
            })
    @PostMapping(path = "/api/v1/reconciliations", consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ReconciliationReport reconcile(@RequestPart("ledger") MultipartFile ledger,
                                          @RequestPart("settlement") MultipartFile settlement) {
        return ReconciliationReport.from(ReconciliationService.reconcile(read(ledger), read(settlement)));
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
