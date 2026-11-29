package org.transport.controller;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.PackageDto;
import org.transport.dto.requests.*;
import org.transport.model.PackageStatus;
import org.transport.service.PackageService;
import java.util.*;
@RestController @RequestMapping("/package-requests") @RequiredArgsConstructor
public class PackageController {
    private final PackageService service;
    public record StatusRequest(@NotNull PackageStatus status) {}
    @GetMapping @PreAuthorize("hasAnyRole('ADMIN','CLIENT')") public List<PackageDto> list(Authentication auth) { return service.list(auth); }
    @PostMapping @PreAuthorize("hasRole('CLIENT')") public PackageDto create(@Valid @RequestBody CreatePackageRequest r,Authentication auth) { return service.create(r,auth); }
    @GetMapping("/trip/{id}") @PreAuthorize("hasAnyRole('ADMIN','DRIVER')") public List<PackageDto> forTrip(@PathVariable UUID id,Authentication auth) { return service.forTrip(id,auth); }
    @PutMapping("/{id}/status") @PreAuthorize("hasAnyRole('ADMIN','CLIENT')") public PackageDto status(@PathVariable UUID id,@Valid @RequestBody StatusRequest r,Authentication auth) { return service.status(id,r.status(),auth); }
    @PutMapping("/{id}/payment") @PreAuthorize("hasRole('ADMIN')") public PackageDto payment(@PathVariable UUID id,@Valid @RequestBody BookingPaymentRequest r) { return service.payment(id,r); }
}
