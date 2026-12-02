package org.transport.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.transport.model.*;
import java.time.OffsetDateTime;
import java.util.*;

public interface TripRepository extends JpaRepository<Trip, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Trip t where t.id = :id")
    Optional<Trip> findForUpdateById(@Param("id") UUID id);

    List<Trip> findAllByOrderByDepartureDateTimeAsc();
    List<Trip> findByDriverIdOrderByDepartureDateTimeAsc(Long driverId);
    List<Trip> findByStatusAndDepartureDateTimeAfterOrderByDepartureDateTimeAsc(TripStatus status, OffsetDateTime now);

    boolean existsByTrailerId(UUID id);
    boolean existsByVehicleId(Long id);
    boolean existsByDriverId(Long id);

    @Query("select count(t) from Trip t where t.id <> :id and t.trailer.id = :trailer and t.status in :statuses and t.departureDateTime < :arrival and t.estimatedArrivalDateTime > :departure")
    long countTrailerOverlaps(UUID id, UUID trailer, OffsetDateTime departure, OffsetDateTime arrival, Collection<TripStatus> statuses);

    @Query("""
            select count(t) from Trip t
            where t.id <> :excludedId and t.status in :statuses
              and (t.driver.id = :driverId or t.vehicle.id = :vehicleId)
              and t.departureDateTime < :arrival and t.estimatedArrivalDateTime > :departure
            """)
    long countOverlaps(@Param("excludedId") UUID excludedId,
                       @Param("driverId") Long driverId, @Param("vehicleId") Long vehicleId,
                       @Param("departure") OffsetDateTime departure, @Param("arrival") OffsetDateTime arrival,
                       @Param("statuses") Collection<TripStatus> statuses);
}
