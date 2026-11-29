package org.transport.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.BookingDto;
import org.transport.dto.requests.*;
import org.transport.service.BookingService;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/bookings")
@RequiredArgsConstructor
public class BookingController {
    private final BookingService bookings;

    @PostMapping
    @PreAuthorize("hasRole('CLIENT')")
    public BookingDto create(@Valid @RequestBody CreateBookingRequest request, Authentication auth) {
        return bookings.create(request, auth);
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public List<BookingDto> list() { return bookings.list(); }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('CLIENT')")
    public List<BookingDto> mine(Authentication auth) { return bookings.mine(auth); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DRIVER', 'CLIENT')")
    public BookingDto get(@PathVariable UUID id, Authentication auth) { return bookings.get(id, auth); }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN', 'CLIENT')")
    public BookingDto cancel(@PathVariable UUID id, Authentication auth) { return bookings.cancel(id, auth); }

    @PutMapping("/{id}/payment")
    @PreAuthorize("hasRole('ADMIN')")
    public BookingDto payment(@PathVariable UUID id, @Valid @RequestBody BookingPaymentRequest request) {
        return bookings.updatePayment(id, request);
    }
}
