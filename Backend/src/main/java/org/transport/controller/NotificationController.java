package org.transport.controller;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.transport.dto.NotificationDto;
import org.transport.service.NotificationService;
import java.util.*;
@RestController @RequestMapping("/notifications") @RequiredArgsConstructor
public class NotificationController {
    private final NotificationService service;
    @GetMapping public List<NotificationDto> mine(Authentication auth) { return service.mine(auth); }
    @PutMapping("/{id}/read") public NotificationDto read(@PathVariable UUID id,Authentication auth) { return service.read(id,auth); }
}
