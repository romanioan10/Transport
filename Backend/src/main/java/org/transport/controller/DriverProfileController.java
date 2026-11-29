package org.transport.controller;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.transport.service.DriverProfileService;
import java.util.List;
@RestController @RequestMapping("/driver-profiles") @RequiredArgsConstructor @PreAuthorize("hasRole('ADMIN')")
public class DriverProfileController {
    private final DriverProfileService service;
    public record Update(@NotNull Boolean active,@Size(max=72) String temporaryPassword) {}
    @GetMapping public List<DriverProfileService.Profile> list() { return service.list(); }
    @PutMapping("/{id}") public DriverProfileService.Profile update(@PathVariable Long id,@Valid @RequestBody Update r) { return service.update(id,r.active(),r.temporaryPassword()); }
}
