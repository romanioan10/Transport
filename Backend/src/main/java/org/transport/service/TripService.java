package org.transport.service;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.transport.dto.*;
import org.transport.dto.requests.TripRequest;
import org.transport.exception.*;
import org.transport.model.*;
import org.transport.repository.*;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TripService {
    private final TripRepository trips;
    private final BookingRepository bookings;
    private final UserRepository users;
    private final VehicleRepository vehicles;
    private final UserService userService;
    private final Clock clock;
    private final TrailerRepository trailers;
    private final PackageRequestRepository packages;
    private final NotificationService notifications;
    private final DriverProfileRepository driverProfiles;

    public List<TripDetailsDto> list() {
        return trips.findAllByOrderByDepartureDateTimeAsc().stream().map(this::details).toList();
    }

    public List<TripDto> available() {
        return trips.findByStatusAndDepartureDateTimeAfterOrderByDepartureDateTimeAsc(TripStatus.PLANNED, now())
                .stream().map(this::publicDto).toList();
    }

    public TripDto availableById(UUID id) {
        Trip trip = find(id);
        if (!isAvailable(trip)) throw new NotFoundException("Available trip not found");
        return publicDto(trip);
    }

    public List<TripDetailsDto> mine(Authentication auth) {
        User actor = userService.getCurrentUserEntity(auth);
        return trips.findByDriverIdOrderByDepartureDateTimeAsc(actor.getId()).stream().map(this::details).toList();
    }

    public TripDetailsDto get(UUID id, Authentication auth) {
        Trip trip = find(id);
        requireOperationalAccess(trip, userService.getCurrentUserEntity(auth));
        return details(trip);
    }

    @Transactional
    public TripDetailsDto create(TripRequest request) {
        Trip trip = trips.save(new Trip());
        apply(trip, request);
        trips.flush();
        return details(trip);
    }

    @Transactional
    public TripDetailsDto update(UUID id, TripRequest request) {
        Trip trip = lock(id);
        if (trip.getStatus() != TripStatus.DRAFT && trip.getStatus() != TripStatus.PLANNED) {
            throw new BadRequestException("Only draft or planned trips can be edited");
        }
        apply(trip, request);
        if (trip.getStatus() == TripStatus.PLANNED) validatePublication(trip);
        trips.flush();
        return details(trip);
    }

    @Transactional
    public TripDetailsDto changeStatus(UUID id, TripStatus target, Authentication auth) {
        Trip trip = lock(id);
        User actor = userService.getCurrentUserEntity(auth);
        requireOperationalAccess(trip, actor);
        if (actor.getRole() != UserRole.ADMIN
                && !((trip.getStatus() == TripStatus.PLANNED && target == TripStatus.IN_PROGRESS)
                || (trip.getStatus() == TripStatus.IN_PROGRESS && target == TripStatus.COMPLETED))) {
            throw new AccessDeniedException("Drivers may only start or complete their assigned trips");
        }
        Set<TripStatus> allowed = switch (trip.getStatus()) {
            case DRAFT -> Set.of(TripStatus.PLANNED, TripStatus.CANCELLED);
            case PLANNED -> Set.of(TripStatus.IN_PROGRESS, TripStatus.CANCELLED);
            case IN_PROGRESS -> Set.of(TripStatus.COMPLETED, TripStatus.CANCELLED);
            default -> Set.of();
        };
        if (!allowed.contains(target)) throw new BadRequestException("Invalid trip status transition");
        if (target == TripStatus.PLANNED) validatePublication(trip);
        if (target == TripStatus.IN_PROGRESS) lockAndValidateResources(trip);
        if (target == TripStatus.CANCELLED) {
            bookings.findByTripIdAndStatus(id, BookingStatus.CONFIRMED)
                    .forEach(booking -> { booking.setStatus(BookingStatus.CANCELLED); notifications.send(booking.getClient(),"TRIP_CANCELLED","Your trip and booking have been cancelled",id); });
            packages.findByTripIdOrderByCreatedAtDesc(id).stream().filter(p -> p.getStatus()==PackageStatus.PENDING || p.getStatus()==PackageStatus.APPROVED).forEach(p -> { p.setStatus(PackageStatus.CANCELLED); notifications.send(p.getClient(),"TRIP_CANCELLED","Your trip and package request have been cancelled",id); });
        }
        trip.setStatus(target);
        notifications.send(trip.getDriver(),"TRIP_"+target,"Trip status changed to "+target,id);
        if(target!=TripStatus.CANCELLED) {
            bookings.findByTripIdAndStatus(id,BookingStatus.CONFIRMED).stream().map(Booking::getClient).distinct().forEach(u -> notifications.send(u,"TRIP_"+target,"Trip status changed to "+target,id));
            packages.findByTripIdAndStatus(id,PackageStatus.APPROVED).stream().map(PackageRequest::getClient).distinct().forEach(u -> notifications.send(u,"TRIP_"+target,"Trip status changed to "+target,id));
        }
        trips.flush();
        return details(trip);
    }

    private void apply(Trip trip, TripRequest request) {
        List<TripRequest.StopRequest> stops = request.stops() == null ? List.of() : request.stops().stream()
                .sorted(Comparator.comparing(TripRequest.StopRequest::stopOrder)).toList();
        if (stops.stream().map(TripRequest.StopRequest::stopOrder).distinct().count() != stops.size()) {
            throw new BadRequestException("Stop orders must be unique");
        }
        validateSchedule(request.departureDateTime(), request.estimatedArrivalDateTime());
        boolean routeChanged = !stops.equals(trip.getStops().stream().map(TripRequest.StopRequest::from).toList());
        boolean scheduleChanged = !sameInstant(trip.getDepartureDateTime(), request.departureDateTime())
                || !sameInstant(trip.getEstimatedArrivalDateTime(), request.estimatedArrivalDateTime());
        if ((bookings.existsByTripId(trip.getId()) || packages.existsByTripId(trip.getId())) && (routeChanged || scheduleChanged)) {
            throw new ConflictException("Route and schedule cannot change after a trip has booking history");
        }
        boolean vehicleChanged = !Objects.equals(idOf(trip.getVehicle()), request.vehicleId());
        boolean trailerChanged = !Objects.equals(trip.getTrailer()==null?null:trip.getTrailer().getId(),request.trailerId());
        long reserved = reservedSeats(trip);
        boolean cargoReserved = !packages.findByTripIdAndStatus(trip.getId(),PackageStatus.APPROVED).isEmpty();
        if ((reserved > 0 || cargoReserved) && (vehicleChanged || trailerChanged)) {
            throw new ConflictException("Vehicle and capacity snapshots are locked while confirmed bookings exist");
        }
        trip.setDepartureDateTime(request.departureDateTime());
        trip.setEstimatedArrivalDateTime(request.estimatedArrivalDateTime());

        // Every resource mutation takes locks in the same order: trip, driver, vehicle.
        User driver = request.driverId() == null ? null : users.findForUpdateById(request.driverId())
                .orElseThrow(() -> new NotFoundException("Driver not found"));
        Vehicle vehicle = request.vehicleId() == null ? null : vehicles.findForUpdateById(request.vehicleId())
                .orElseThrow(() -> new NotFoundException("Vehicle not found"));
        boolean driverChanged = !Objects.equals(trip.getDriver()==null?null:trip.getDriver().getId(),request.driverId());
        User previousDriver = trip.getDriver();
        trip.setDriver(driver);
        trip.setVehicle(vehicle);
        trip.setTrailer(request.trailerId()==null?null:trailers.findForUpdateById(request.trailerId()).orElseThrow(() -> new NotFoundException("Trailer not found")));
        validateResourceState(trip);
        if ((driver != null || vehicle != null || trip.getTrailer()!=null) && (request.departureDateTime() == null
                || request.estimatedArrivalDateTime() == null)) {
            throw new BadRequestException("Both departure and estimated arrival are required before assigning resources");
        }
        if (reserved == 0 && !cargoReserved && (vehicleChanged || trailerChanged || trip.getPassengerCapacity() == null)) {
            snapshot(trip);
        }
        checkOverlaps(trip);
        if(driverChanged) {
            notifications.send(previousDriver,"TRIP_ASSIGNMENT_CHANGED","You are no longer assigned to this trip",trip.getId());
            notifications.send(driver,"TRIP_ASSIGNED","You have been assigned to a trip",trip.getId());
        }
        if (routeChanged) {
            if (!trip.getStops().isEmpty()) {
                trip.getStops().clear();
                trips.flush(); // Delete old orders before inserting replacement stops.
            }
            for (TripRequest.StopRequest input : stops) {
                TripStop stop = new TripStop();
                stop.setTrip(trip);
                stop.setStopOrder(input.stopOrder());
                stop.setType(input.type());
                stop.setLocation(input.location().toLocation());
                trip.getStops().add(stop);
            }
        }
    }

    private void validatePublication(Trip trip) {
        var stops = trip.getStops();
        if (stops.size() < 2 || stops.getFirst().getType() != StopType.ORIGIN
                || stops.getLast().getType() != StopType.DESTINATION
                || stops.stream().filter(stop -> stop.getType() == StopType.ORIGIN).count() != 1
                || stops.stream().filter(stop -> stop.getType() == StopType.DESTINATION).count() != 1) {
            throw new BadRequestException("A published trip needs one origin first and one destination last");
        }
        if (trip.getDepartureDateTime() == null || trip.getEstimatedArrivalDateTime() == null
                || !trip.getDepartureDateTime().isAfter(now())) {
            throw new BadRequestException("Publishing requires a future departure and an estimated arrival");
        }
        validateSchedule(trip.getDepartureDateTime(), trip.getEstimatedArrivalDateTime());
        lockAndValidateResources(trip);
        if (trip.getPassengerCapacity() == null || trip.getPassengerCapacity() < 0
                || trip.getCargoVolumeCapacity() == null || !Double.isFinite(trip.getCargoVolumeCapacity())
                || trip.getCargoVolumeCapacity() < 0 || trip.getCargoWeightCapacity() == null
                || !Double.isFinite(trip.getCargoWeightCapacity()) || trip.getCargoWeightCapacity() < 0) {
            throw new BadRequestException("Publishing requires complete nonnegative capacity snapshots");
        }
    }

    private void lockAndValidateResources(Trip trip) {
        if (trip.getDriver() == null || trip.getVehicle() == null) {
            throw new BadRequestException("An active driver and vehicle must be assigned");
        }
        trip.setDriver(users.findForUpdateById(trip.getDriver().getId())
                .orElseThrow(() -> new NotFoundException("Driver not found")));
        trip.setVehicle(vehicles.findForUpdateById(trip.getVehicle().getId())
                .orElseThrow(() -> new NotFoundException("Vehicle not found")));
        if(trip.getTrailer()!=null) trip.setTrailer(trailers.findForUpdateById(trip.getTrailer().getId()).orElseThrow(() -> new NotFoundException("Trailer not found")));
        validateResourceState(trip);
        checkOverlaps(trip);
    }

    private void validateResourceState(Trip trip) {
        User driver = trip.getDriver();
        if (driver != null && (driver.getRole() != UserRole.DRIVER || driver.getStatus() != UserStatus.ACTIVE)) {
            throw new BadRequestException("The driver must have an active DRIVER account");
        }
        if(driver!=null && driverProfiles.findByUserId(driver.getId()).map(p -> !p.isActive()).orElse(false)) throw new BadRequestException("Driver operational profile must be active");
        if(trip.getTrailer()!=null && trip.getTrailer().getStatus()!=ResourceStatus.ACTIVE) throw new BadRequestException("Trailer must be active");
        if (trip.getVehicle() != null && !trip.getVehicle().isActive()) {
            throw new BadRequestException("The vehicle must be active");
        }
    }

    private void checkOverlaps(Trip trip) {
        if (trip.getDepartureDateTime() == null || trip.getEstimatedArrivalDateTime() == null) return;
        if(trip.getTrailer()!=null && trips.countTrailerOverlaps(trip.getId(),trip.getTrailer().getId(),trip.getDepartureDateTime(),trip.getEstimatedArrivalDateTime(),List.of(TripStatus.PLANNED,TripStatus.IN_PROGRESS))>0) throw new ConflictException("Trailer is assigned to an overlapping trip");
        if ((trip.getDriver() != null || trip.getVehicle() != null) && trips.countOverlaps(trip.getId(),
                trip.getDriver() == null ? null : trip.getDriver().getId(), idOf(trip.getVehicle()),
                trip.getDepartureDateTime(), trip.getEstimatedArrivalDateTime(),
                List.of(TripStatus.PLANNED, TripStatus.IN_PROGRESS)) > 0) {
            throw new ConflictException("The driver or vehicle is already assigned to an overlapping trip");
        }
    }

    private void snapshot(Trip trip) {
        Vehicle vehicle = trip.getVehicle();
        trip.setPassengerCapacity(vehicle == null ? null :
                (vehicle.getPassengerCapacity() == null ? 0 : vehicle.getPassengerCapacity()));
        trip.setCargoVolumeCapacity(vehicle == null || vehicle.getCapacityVolume()==null ? null : vehicle.getCapacityVolume() + (trip.getTrailer()==null?0:trip.getTrailer().getVolumeCapacityCm3()));
        trip.setCargoWeightCapacity(vehicle == null || vehicle.getCapacityWeight()==null ? null : vehicle.getCapacityWeight() + (trip.getTrailer()==null?0:trip.getTrailer().getWeightCapacityKg()));
    }

    private void validateSchedule(OffsetDateTime departure, OffsetDateTime arrival) {
        if (departure != null && arrival != null && !arrival.isAfter(departure)) {
            throw new BadRequestException("Estimated arrival must be after departure");
        }
    }

    public void requireOperationalAccess(Trip trip, User actor) {
        if (actor.getRole() != UserRole.ADMIN && !(actor.getRole() == UserRole.DRIVER
                && trip.getDriver() != null && trip.getDriver().getId().equals(actor.getId()))) {
            throw new AccessDeniedException("You cannot access this trip");
        }
    }

    public boolean isAvailable(Trip trip) {
        return trip.getStatus() == TripStatus.PLANNED && trip.getDepartureDateTime() != null
                && trip.getDepartureDateTime().isAfter(now());
    }
    private boolean sameInstant(OffsetDateTime first, OffsetDateTime second) {
        return first == null ? second == null : second != null && first.isEqual(second);
    }
    private Long idOf(Vehicle vehicle) { return vehicle == null ? null : vehicle.getId(); }
    private OffsetDateTime now() { return OffsetDateTime.now(clock); }
    private Trip find(UUID id) { return trips.findById(id).orElseThrow(() -> new NotFoundException("Trip not found")); }
    private Trip lock(UUID id) { return trips.findForUpdateById(id).orElseThrow(() -> new NotFoundException("Trip not found")); }
    private long reservedSeats(Trip trip) { return bookings.sumSeats(trip.getId(), BookingStatus.CONFIRMED); }
    private TripDto publicDto(Trip trip) { return TripDto.from(trip, reservedSeats(trip)); }
    private TripDetailsDto details(Trip trip) {
        TripDetailsDto d=TripDetailsDto.from(trip,reservedSeats(trip));
        var approved=packages.findByTripIdAndStatus(trip.getId(),PackageStatus.APPROVED);
        return new TripDetailsDto(d.trip(),d.driverId(),d.vehicleId(),d.driver(),d.trailerId(),
            d.remainingCargoVolumeCm3()-approved.stream().mapToDouble(p -> p.volume().doubleValue()).sum(),
            d.remainingCargoWeightKg()-approved.stream().mapToDouble(p -> p.weight().doubleValue()).sum());
    }
}
