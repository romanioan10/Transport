package org.transport.repository;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;
import org.transport.model.Trailer;
import java.util.*;
public interface TrailerRepository extends JpaRepository<Trailer, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select t from Trailer t where t.id = :id")
    Optional<Trailer> findForUpdateById(UUID id);
}
