package recon.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import recon.model.*;
import recon.persistence.ReportRepository;
import recon.persistence.StoredReport;
import recon.util.PaymentParser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ReportService {
    private final ReportRepository reports;

    public ReportService(ReportRepository reports) {
        this.reports = reports;
    }

    @Transactional
    public ReportDetail submit(String key, List<String> ledger, List<String> settlement) {
        if (key != null && !key.matches("[!-~]{1,128}")) {
            throw new IllegalArgumentException("Idempotency-Key must be 1-128 visible ASCII characters");
        }
        var left = PaymentParser.parse(ledger);
        var right = PaymentParser.parse(settlement);
        String digest = fingerprint(ledger, settlement);
        String requestKey = key == null ? "csv:" + digest : "key:" + key;
        String owner = currentUser();
        reports.lockRequest(owner + ":" + requestKey);
        var existing = reports.findByOwnerNameAndRequestKey(owner, requestKey);
        if (existing.isPresent()) {
            if (!existing.get().matches(digest)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Key already used for different files");
            }
            return existing.get().detail();
        }
        var rows = ReconciliationService.reconcile(left, right);
        return reports.save(new StoredReport(owner, requestKey, digest, ReconciliationReport.from(rows), left, right)).detail();
    }

    // Validated CSV fields cannot contain a NUL. Normalize line endings for retries.
    private static String fingerprint(List<String> ledger, List<String> settlement) {
        try {
            var hash = MessageDigest.getInstance("SHA-256");
            hash.update(String.join("\n", ledger).getBytes(StandardCharsets.UTF_8));
            hash.update((byte) 0);
            return HexFormat.of().formatHex(hash.digest(String.join("\n", settlement).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public ReportDetail get(UUID id) {
        return reports.findByOwnerNameAndId(currentUser(), id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found")).detail();
    }

    public PagedModel<ReportSummary> history(ReportStatus status, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Use a valid zero-based page and size 1-100");
        }
        var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        String owner = currentUser();
        var results = status == null ? reports.findByOwnerName(owner, request)
                : reports.findByOwnerNameAndStatus(owner, status, request);
        return new PagedModel<>(results.map(StoredReport::summary));
    }

    private static String currentUser() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
