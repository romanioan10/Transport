package org.transport.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.transport.model.ClientProfile;
import java.util.*;

public interface ClientProfileRepository extends JpaRepository<ClientProfile, UUID> {
    Optional<ClientProfile> findByUserId(Long id);
}
