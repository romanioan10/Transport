package org.transport.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.*;
import org.transport.dto.requests.*;
import org.transport.service.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/trips")
@RequiredArgsConstructor
public class TripController {
    private final TripService trips;
    private final BookingService bookings;

    @GetMapping("/available")
    public List<TripDto> available() { return trips.available(); }

    @GetMapping("/available/{id}")
    public TripDto availableById(@PathVariable UUID id) { return trips.availableById(id); }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<TripDetailsDto> list() { return trips.list(); }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('DRIVER')")
    public List<TripDetailsDto> mine(Authentication auth) { return trips.mine(auth); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DRIVER')")
    public TripDetailsDto get(@PathVariable UUID id, Authentication auth) { return trips.get(id, auth); }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public TripDetailsDto create(@Valid @RequestBody TripRequest request) { return trips.create(request); }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public TripDetailsDto update(@PathVariable UUID id, @Valid @RequestBody TripRequest request) {
        return trips.update(id, request);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('ADMIN', 'DRIVER')")
    public TripDetailsDto status(@PathVariable UUID id, @Valid @RequestBody TripStatusRequest request,
                                 Authentication auth) {
        return trips.changeStatus(id, request.status(), auth);
    }

    @GetMapping("/{id}/bookings")
    @PreAuthorize("hasAnyRole('ADMIN', 'DRIVER')")
    public List<BookingDto> bookings(@PathVariable UUID id, Authentication auth) {
        return bookings.forTrip(id, auth);
    }
}
