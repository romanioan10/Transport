package org.transport.dto;

import org.transport.model.Trip;

public record TripDetailsDto(TripDto trip, Long driverId, Long vehicleId, UserDto driver) {
    public static TripDetailsDto from(Trip trip, long reservedSeats) {
        return new TripDetailsDto(TripDto.from(trip, reservedSeats),
                trip.getDriver() == null ? null : trip.getDriver().getId(),
                trip.getVehicle() == null ? null : trip.getVehicle().getId(),
                UserDto.from(trip.getDriver()));
    }
}
