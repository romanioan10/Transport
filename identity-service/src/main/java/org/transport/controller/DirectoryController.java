package org.transport.controller;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.UserDto;
import org.transport.repository.*;
/** Credential-free internal directory; never routed by the public gateway. */
@RestController @RequiredArgsConstructor
public class DirectoryController {
    private final UserRepository users;
    private final DriverProfileRepository drivers;
    @Value("${app.service-token}") private String serviceToken;
    public record Entry(UserDto user, boolean driverActive) {}
    @GetMapping("/internal/directory")
    public List<Entry> directory(@RequestHeader("X-Service-Token") String supplied) {
        if (serviceToken.length() < 32 || !MessageDigest.isEqual(serviceToken.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))
            throw new AccessDeniedException("Invalid service credential");
        return users.findAll().stream().map(u -> new Entry(UserDto.from(u), drivers.findByUserId(u.getId()).map(p -> p.isActive()).orElse(true))).toList();
    }
}
