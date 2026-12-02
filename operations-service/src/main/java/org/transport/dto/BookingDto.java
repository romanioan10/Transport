package org.transport.dto;

import org.transport.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingDto(UUID id, TripDto trip, UserDto client, UUID pickupStopId, UUID dropOffStopId,
                         int seatCount, BookingStatus status, String notes, BigDecimal priceAmount,
                         String currency, PaymentStatus paymentStatus, DriverContact driver,
                         Instant createdAt, Instant updatedAt) {
    public static BookingDto from(Booking booking, long reservedSeats) {
        User driver = booking.getTrip().getDriver();
        DriverContact contact = booking.getStatus() == BookingStatus.CONFIRMED && driver != null
                ? new DriverContact(driver.getFirstName(), driver.getLastName(), driver.getPhoneNumber()) : null;
        return new BookingDto(booking.getId(), TripDto.from(booking.getTrip(), reservedSeats),
                UserDto.from(booking.getClient()), booking.getPickupStop().getId(), booking.getDropOffStop().getId(),
                booking.getSeatCount(), booking.getStatus(), booking.getNotes(), booking.getPriceAmount(),
                booking.getCurrency(), booking.getPaymentStatus(), contact, booking.getCreatedAt(), booking.getUpdatedAt());
    }
    public record DriverContact(String firstName, String lastName, String phoneNumber) {}
}
