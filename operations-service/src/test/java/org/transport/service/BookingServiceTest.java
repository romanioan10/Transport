package org.transport.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.transport.dto.requests.CreateBookingRequest;
import org.transport.exception.*;
import org.transport.model.*;
import org.transport.repository.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingServiceTest {
    private BookingRepository bookings;
    private TripRepository trips;
    private UserService users;
    private TripService tripService;
    private BookingService service;
    private Trip trip;
    private User client;
    private TripStop origin;
    private TripStop destination;
    private final Authentication auth = new UsernamePasswordAuthenticationToken("client@example.com", "");

    @BeforeEach
    void setUp() {
        bookings = mock(BookingRepository.class);
        trips = mock(TripRepository.class);
        users = mock(UserService.class);
        tripService = mock(TripService.class);
        Clock clock = Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC);
        service = new BookingService(bookings, trips, users, tripService, clock, mock(NotificationService.class));
        client = User.builder().id(1L).role(UserRole.CLIENT).status(UserStatus.ACTIVE).build();
        when(users.getCurrentUserEntity(auth)).thenReturn(client);
        trip = new Trip();
        trip.setId(UUID.randomUUID());
        trip.setPassengerCapacity(2);
        trip.setStatus(TripStatus.PLANNED);
        trip.setDepartureDateTime(OffsetDateTime.parse("2030-02-01T12:00:00Z"));
        origin = stop(0);
        destination = stop(1);
        trip.getStops().addAll(List.of(origin, destination));
        when(trips.findForUpdateById(trip.getId())).thenReturn(Optional.of(trip));
        when(tripService.isAvailable(trip)).thenReturn(true);
        when(bookings.saveAndFlush(any())).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void existingConfirmedSeatsPreventOverbooking() {
        when(bookings.sumSeats(trip.getId(), BookingStatus.CONFIRMED)).thenReturn(2L);
        assertThatThrownBy(() -> service.create(request(1), auth)).isInstanceOf(ConflictException.class);
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void refusesWrongOrderForeignStopsAndNonpositiveSeats() {
        assertThatThrownBy(() -> service.create(new CreateBookingRequest(trip.getId(),
                destination.getId(), origin.getId(), 1, null), auth)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create(new CreateBookingRequest(trip.getId(),
                UUID.randomUUID(), destination.getId(), 1, null), auth)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.create(request(0), auth)).isInstanceOf(BadRequestException.class);
        verify(bookings, never()).saveAndFlush(any());
    }

    @Test
    void unavailableTripsAndNonclientAccountsCannotBook() {
        when(tripService.isAvailable(trip)).thenReturn(false);
        assertThatThrownBy(() -> service.create(request(1), auth)).isInstanceOf(BadRequestException.class);
        client.setRole(UserRole.ADMIN);
        assertThatThrownBy(() -> service.create(request(1), auth)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void bookingIdentityAndInitialPaymentStateAreServerControlled() {
        service.create(request(1), auth);
        var saved = org.mockito.ArgumentCaptor.forClass(Booking.class);
        verify(bookings).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getClient()).isSameAs(client);
        assertThat(saved.getValue().getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(saved.getValue().getPriceAmount()).isNull();
        assertThat(saved.getValue().getCurrency()).isEqualTo("EUR");
        assertThat(saved.getValue().getPaymentStatus()).isEqualTo(PaymentStatus.UNPAID);
    }

    @Test
    void bookingReadsRejectAnotherClient() {
        Booking booking = new Booking();
        booking.setId(UUID.randomUUID());
        booking.setClient(User.builder().id(999L).build());
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> service.get(booking.getId(), auth)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void clientCannotCancelAfterDeparture() {
        Booking booking = new Booking();
        booking.setId(UUID.randomUUID());
        booking.setClient(client);
        booking.setTrip(trip);
        trip.setDepartureDateTime(OffsetDateTime.parse("2029-12-31T23:59:59Z"));
        when(bookings.findTripIdById(booking.getId())).thenReturn(Optional.of(trip.getId()));
        when(bookings.findById(booking.getId())).thenReturn(Optional.of(booking));
        assertThatThrownBy(() -> service.cancel(booking.getId(), auth))
                .isInstanceOf(BadRequestException.class).hasMessageContaining("before departure");
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    private TripStop stop(int order) {
        TripStop stop = new TripStop();
        stop.setId(UUID.randomUUID());
        stop.setStopOrder(order);
        stop.setType(order == 0 ? StopType.ORIGIN : StopType.DESTINATION);
        stop.setLocation(new Location("Romania", "Cluj", "Test station", null, null, null));
        return stop;
    }
    private CreateBookingRequest request(int seats) {
        return new CreateBookingRequest(trip.getId(), origin.getId(), destination.getId(), seats, null);
    }
}
