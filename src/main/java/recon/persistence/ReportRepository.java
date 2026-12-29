package recon.persistence;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import recon.model.ReportStatus;

import java.util.Optional;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<StoredReport, UUID> {
    Optional<StoredReport> findByOwnerNameAndRequestKey(String owner, String key);
    Optional<StoredReport> findByOwnerNameAndId(String owner, UUID id);
    Page<StoredReport> findByOwnerName(String owner, Pageable pageable);

    Page<StoredReport> findByOwnerNameAndStatus(String owner, ReportStatus status, Pageable pageable);

    // Serialize even the first request, when there is no report row to lock yet.
    @Query(value = "select 1 from pg_advisory_xact_lock(hashtextextended(?1, 0))", nativeQuery = true)
    int lockRequest(String key);
}
