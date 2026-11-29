package org.transport.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.transport.dto.BookingDto;
import org.transport.dto.requests.*;
import org.transport.exception.*;
import org.transport.model.*;
import org.transport.repository.*;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BookingService {
    private final BookingRepository bookings;
    private final TripRepository trips;
    private final UserService userService;
    private final TripService tripService;
    private final Clock clock;
    private final NotificationService notifications;

    @Transactional
    public BookingDto create(CreateBookingRequest request, Authentication auth) {
        User client = userService.getCurrentUserEntity(auth);
        if (client.getRole() != UserRole.CLIENT || client.getStatus() != UserStatus.ACTIVE) {
            throw new AccessDeniedException("Only active clients may create bookings");
        }
        Trip trip = lockTrip(request.tripId());
        if (!tripService.isAvailable(trip)) throw new BadRequestException("This trip is not open for bookings");
        if (request.seatCount() == null || request.seatCount() <= 0) {
            throw new BadRequestException("Seat count must be positive");
        }
        TripStop pickup = stop(trip, request.pickupStopId());
        TripStop dropOff = stop(trip, request.dropOffStopId());
        if (pickup.getStopOrder() >= dropOff.getStopOrder()) {
            throw new BadRequestException("Pickup must precede drop-off on the same trip");
        }
        long reserved = bookings.sumSeats(trip.getId(), BookingStatus.CONFIRMED);
        if (trip.getPassengerCapacity() == null || request.seatCount() > trip.getPassengerCapacity() - reserved) {
            throw new ConflictException("Not enough passenger seats remain");
        }
        Booking booking = new Booking();
        booking.setTrip(trip);
        booking.setClient(client);
        booking.setPickupStop(pickup);
        booking.setDropOffStop(dropOff);
        booking.setSeatCount(request.seatCount());
        booking.setNotes(request.notes());
        bookings.saveAndFlush(booking);
        notifications.send(client,"BOOKING_CONFIRMED","Your passenger booking is confirmed",trip.getId());
        notifications.send(trip.getDriver(),"BOOKING_CONFIRMED","A passenger booking was confirmed",trip.getId());
        return dto(booking);
    }

    public List<BookingDto> list() {
        return bookings.findAllByOrderByCreatedAtDesc().stream().map(this::dto).toList();
    }

    public List<BookingDto> mine(Authentication auth) {
        User client = userService.getCurrentUserEntity(auth);
        return bookings.findByClientIdOrderByCreatedAtDesc(client.getId()).stream().map(this::dto).toList();
    }

    public List<BookingDto> forTrip(UUID tripId, Authentication auth) {
        Trip trip = trips.findById(tripId).orElseThrow(() -> new NotFoundException("Trip not found"));
        tripService.requireOperationalAccess(trip, userService.getCurrentUserEntity(auth));
        return bookings.findByTripIdOrderByCreatedAtDesc(tripId).stream().map(this::dto).toList();
    }

    public BookingDto get(UUID id, Authentication auth) {
        Booking booking = find(id);
        User actor = userService.getCurrentUserEntity(auth);
        if (actor.getRole() == UserRole.CLIENT) requireOwner(booking, actor);
        else tripService.requireOperationalAccess(booking.getTrip(), actor);
        return dto(booking);
    }

    @Transactional
    public BookingDto cancel(UUID id, Authentication auth) {
        Booking booking = lockBookingTrip(id);
        User actor = userService.getCurrentUserEntity(auth);
        if (actor.getRole() != UserRole.ADMIN) {
            if (actor.getRole() != UserRole.CLIENT) throw new AccessDeniedException("Drivers cannot cancel bookings");
            requireOwner(booking, actor);
        }
        if (booking.getStatus() == BookingStatus.CANCELLED) return dto(booking);
        Trip trip = booking.getTrip();
        if (trip.getStatus() == TripStatus.COMPLETED) throw new BadRequestException("Completed-trip bookings cannot be cancelled");
        if (actor.getRole() == UserRole.CLIENT && (trip.getStatus() != TripStatus.PLANNED
                || !trip.getDepartureDateTime().isAfter(OffsetDateTime.now(clock)))) {
            throw new BadRequestException("Clients may cancel only before departure");
        }
        booking.setStatus(BookingStatus.CANCELLED);
        notifications.send(booking.getClient(),"BOOKING_CANCELLED","Your passenger booking is cancelled",trip.getId());
        notifications.send(trip.getDriver(),"BOOKING_CANCELLED","A passenger booking was cancelled",trip.getId());
        bookings.flush();
        return dto(booking);
    }

    @Transactional
    public BookingDto updatePayment(UUID id, BookingPaymentRequest request) {
        Booking booking = lockBookingTrip(id);
        booking.setPriceAmount(request.priceAmount());
        booking.setCurrency(request.currency());
        booking.setPaymentStatus(request.paymentStatus());
        bookings.flush();
        return dto(booking);
    }

    private Booking lockBookingTrip(UUID id) {
        UUID tripId = bookings.findTripIdById(id).orElseThrow(() -> new NotFoundException("Booking not found"));
        lockTrip(tripId);
        return find(id);
    }
    private Trip lockTrip(UUID id) {
        return trips.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Trip not found"));
    }
    private Booking find(UUID id) {
        return bookings.findById(id).orElseThrow(() -> new NotFoundException("Booking not found"));
    }
    private void requireOwner(Booking booking, User actor) {
        if (!booking.getClient().getId().equals(actor.getId())) throw new AccessDeniedException("You cannot access this booking");
    }
    private TripStop stop(Trip trip, UUID id) {
        return trip.getStops().stream().filter(stop -> stop.getId().equals(id)).findFirst()
                .orElseThrow(() -> new BadRequestException("Both stops must belong to the selected trip"));
    }
    private BookingDto dto(Booking booking) {
        return BookingDto.from(booking, bookings.sumSeats(booking.getTrip().getId(), BookingStatus.CONFIRMED));
    }
}
