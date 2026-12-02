package org.transport.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.transport.model.*;
import java.util.*;
public interface PackageRequestRepository extends JpaRepository<PackageRequest,UUID> {
    List<PackageRequest> findAllByOrderByCreatedAtDesc();
    List<PackageRequest> findByClientIdOrderByCreatedAtDesc(Long id);
    List<PackageRequest> findByTripIdOrderByCreatedAtDesc(UUID id);
    List<PackageRequest> findByTripIdAndStatus(UUID id,PackageStatus status);
    boolean existsByTripId(UUID id);
}
