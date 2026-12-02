package org.transport.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.transport.exception.BadRequestException;
import org.transport.exception.ConflictException;
import org.transport.model.*;
import org.transport.repository.*;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class TripServiceTest {
    private final Authentication auth = new UsernamePasswordAuthenticationToken("test@trip.test", "");
    private TripRepository trips;
    private UserRepository users;
    private VehicleRepository vehicles;
    private UserService accounts;
    private NotificationService notifications;
    private TripService service;
    private Trip trip;
    private User driver;
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {
        trips = mock(TripRepository.class);
        users = mock(UserRepository.class);
        vehicles = mock(VehicleRepository.class);
        accounts = mock(UserService.class);
        notifications = mock(NotificationService.class);
        service = new TripService(trips, mock(BookingRepository.class), users, vehicles, accounts,
                Clock.fixed(Instant.parse("2030-01-01T00:00:00Z"), ZoneOffset.UTC), mock(TrailerRepository.class),
                mock(PackageRequestRepository.class), notifications, mock(DriverProfileRepository.class));
        driver = User.builder().id(2L).role(UserRole.DRIVER).status(UserStatus.ACTIVE).build();
        vehicle = Vehicle.builder().id(3L).active(true).passengerCapacity(8).capacityVolume(1000d).capacityWeight(10d).build();
        trip = new Trip();
        trip.setId(UUID.randomUUID());
        trip.setDriver(driver);
        trip.setVehicle(vehicle);
        trip.setDepartureDateTime(OffsetDateTime.parse("2030-01-02T08:00:00Z"));
        trip.setEstimatedArrivalDateTime(trip.getDepartureDateTime().plusHours(20));
        trip.setPassengerCapacity(8);
        trip.setCargoVolumeCapacity(1000d);
        trip.setCargoWeightCapacity(10d);
        trip.getStops().add(stop(0, StopType.ORIGIN));
        trip.getStops().add(stop(1, StopType.DESTINATION));
        when(trips.findForUpdateById(trip.getId())).thenReturn(Optional.of(trip));
        when(users.findForUpdateById(driver.getId())).thenReturn(Optional.of(driver));
        when(vehicles.findForUpdateById(vehicle.getId())).thenReturn(Optional.of(vehicle));
        when(accounts.getCurrentUserEntity(auth)).thenReturn(User.builder().id(1L).role(UserRole.ADMIN).build());
    }

    @Test
    void publicationRejectsMissingRouteAndIncompleteOrPastSchedule() {
        trip.getStops().clear();
        assertThatThrownBy(() -> publish()).isInstanceOf(BadRequestException.class);
        trip.getStops().addAll(List.of(stop(0, StopType.ORIGIN), stop(1, StopType.DESTINATION)));
        trip.setDepartureDateTime(null);
        assertThatThrownBy(() -> publish()).isInstanceOf(BadRequestException.class);
        trip.setDepartureDateTime(OffsetDateTime.parse("2029-12-31T08:00:00Z"));
        assertThatThrownBy(() -> publish()).isInstanceOf(BadRequestException.class);
        assertThat(trip.getStatus()).isEqualTo(TripStatus.DRAFT);
        verifyNoInteractions(notifications);
    }

    @Test
    void maintenanceAndDisabledDriversCannotBePublished() {
        vehicle.setStatus(ResourceStatus.MAINTENANCE);
        assertThatThrownBy(() -> publish()).isInstanceOf(BadRequestException.class).hasMessageContaining("vehicle");
        vehicle.setStatus(ResourceStatus.ACTIVE);
        driver.setStatus(UserStatus.DISABLED);
        assertThatThrownBy(() -> publish()).isInstanceOf(BadRequestException.class).hasMessageContaining("driver");
        assertThat(trip.getStatus()).isEqualTo(TripStatus.DRAFT);
        verifyNoInteractions(notifications);
    }

    @Test
    void overlappingDriverOrVehiclePreventsPublicationWithoutNotifications() {
        when(trips.countOverlaps(any(), any(), any(), any(), any(), any())).thenReturn(1L);
        assertThatThrownBy(() -> publish()).isInstanceOf(ConflictException.class);
        assertThat(trip.getStatus()).isEqualTo(TripStatus.DRAFT);
        verifyNoInteractions(notifications);
    }

    @Test
    void assignedDriversCannotPublishOrCancelTheirTrip() {
        when(accounts.getCurrentUserEntity(auth)).thenReturn(driver);
        assertThatThrownBy(() -> publish()).isInstanceOf(AccessDeniedException.class);
        trip.setStatus(TripStatus.PLANNED);
        assertThatThrownBy(() -> service.changeStatus(trip.getId(), TripStatus.CANCELLED, auth)).isInstanceOf(AccessDeniedException.class);
        assertThat(trip.getStatus()).isEqualTo(TripStatus.PLANNED);
        verifyNoInteractions(notifications);
    }

    private void publish() { service.changeStatus(trip.getId(), TripStatus.PLANNED, auth); }
    private TripStop stop(int order, StopType type) {
        var stop = new TripStop();
        stop.setId(UUID.randomUUID());
        stop.setStopOrder(order);
        stop.setType(type);
        stop.setLocation(new Location("Romania", "Test city", "Test station", null, null, null));
        return stop;
    }
}
