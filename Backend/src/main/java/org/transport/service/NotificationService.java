package org.transport.service;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.core.Authentication;
import org.transport.dto.NotificationDto;
import org.transport.model.*;
import org.transport.repository.*;
import org.transport.exception.NotFoundException;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class NotificationService {
    private final NotificationRepository notifications;
    private final UserRepository users;
    private final UserService userService;
    @Transactional public void send(User recipient,String type,String message,UUID tripId) {
        if(recipient==null) return;
        Notification n=new Notification(); n.setRecipient(recipient); n.setType(type);
        n.setTitle(type.replace('_',' ')); n.setMessage(message); n.setRelatedEntityType("TRIP"); n.setRelatedEntityId(tripId.toString()); notifications.save(n);
    }
    @Transactional public void admins(String type,String message,UUID tripId) { users.findByRole(UserRole.ADMIN).forEach(u -> send(u,type,message,tripId)); }
    public List<NotificationDto> mine(Authentication auth) { return notifications.findByRecipientIdOrderByCreatedAtDesc(userService.getCurrentUserEntity(auth).getId()).stream().map(NotificationDto::from).toList(); }
    @Transactional public NotificationDto read(UUID id,Authentication auth) {
        Notification n=notifications.findByIdAndRecipientId(id,userService.getCurrentUserEntity(auth).getId()).orElseThrow(() -> new NotFoundException("Notification not found"));
        n.setRead(true); return NotificationDto.from(n);
    }
}
