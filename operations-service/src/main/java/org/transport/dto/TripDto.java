package org.transport.dto;

import org.transport.dto.requests.TripRequest.LocationRequest;
import org.transport.model.*;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Public projection: no account, contact, booking, or vehicle identifiers. */
public record TripDto(UUID id, TripStatus status, OffsetDateTime departureDateTime,
                      OffsetDateTime estimatedArrivalDateTime, Integer passengerCapacity,
                      long remainingSeats, Double cargoVolumeCapacity, Double cargoWeightCapacity,
                      List<StopDto> stops, Instant createdAt, Instant updatedAt) {
    public static TripDto from(Trip trip, long reservedSeats) {
        int capacity = trip.getPassengerCapacity() == null ? 0 : trip.getPassengerCapacity();
        return new TripDto(trip.getId(), trip.getStatus(), trip.getDepartureDateTime(),
                trip.getEstimatedArrivalDateTime(), trip.getPassengerCapacity(),
                Math.max(0, capacity - reservedSeats), trip.getCargoVolumeCapacity(), trip.getCargoWeightCapacity(),
                trip.getStops().stream().map(StopDto::from).toList(), trip.getCreatedAt(), trip.getUpdatedAt());
    }
    public record StopDto(UUID id, int stopOrder, StopType type, LocationRequest location) {
        static StopDto from(TripStop stop) {
            return new StopDto(stop.getId(), stop.getStopOrder(), stop.getType(), LocationRequest.from(stop.getLocation()));
        }
    }
}
