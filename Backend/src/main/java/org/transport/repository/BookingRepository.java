package org.transport.repository;

import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import org.transport.model.*;
import java.util.*;

public interface BookingRepository extends JpaRepository<Booking, UUID> {
    @Query("select coalesce(sum(b.seatCount), 0) from Booking b where b.trip.id = :tripId and b.status = :status")
    long sumSeats(@Param("tripId") UUID tripId, @Param("status") BookingStatus status);
    boolean existsByTripId(UUID tripId);
    List<Booking> findAllByOrderByCreatedAtDesc();
    List<Booking> findByClientIdOrderByCreatedAtDesc(Long clientId);
    List<Booking> findByTripIdOrderByCreatedAtDesc(UUID tripId);
    List<Booking> findByTripIdAndStatus(UUID tripId, BookingStatus status);

    @Query("select b.trip.id from Booking b where b.id = :id")
    Optional<UUID> findTripIdById(@Param("id") UUID id);
}
