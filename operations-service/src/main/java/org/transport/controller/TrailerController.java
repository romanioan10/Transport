package org.transport.controller;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.TrailerDto;
import org.transport.dto.requests.TrailerRequest;
import org.transport.service.TrailerService;
import java.util.*;
@RestController @RequestMapping("/trailers") @RequiredArgsConstructor @PreAuthorize("hasRole('ADMIN')")
public class TrailerController {
    private final TrailerService service;
    @GetMapping public List<TrailerDto> list() { return service.list(); }
    @PostMapping public TrailerDto create(@Valid @RequestBody TrailerRequest r) { return service.save(null,r); }
    @PutMapping("/{id}") public TrailerDto update(@PathVariable UUID id,@Valid @RequestBody TrailerRequest r) { return service.save(id,r); }
    @DeleteMapping("/{id}") public void delete(@PathVariable UUID id) { service.delete(id); }
}
