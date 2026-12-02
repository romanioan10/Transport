package org.transport.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import org.transport.model.DriverProfile;
import java.util.*;
public interface DriverProfileRepository extends JpaRepository<DriverProfile,UUID> { Optional<DriverProfile> findByUserId(Long id); }
