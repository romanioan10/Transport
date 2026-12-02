package org.transport.service;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.transport.model.*;
import org.transport.repository.UserRepository;
import tools.jackson.databind.json.JsonMapper;
/** Facts are committed with the business transaction, then delivered by the outbox. */
@Service @RequiredArgsConstructor
public class NotificationService {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    private final UserRepository users;
    public record Event(int schemaVersion, UUID eventId, Instant occurredAt, Long recipientId,
                        String type, String title, String message, String relatedEntityType, String relatedEntityId) {}
    @Transactional public void send(User recipient,String type,String message,UUID tripId) {
        if (recipient == null) return;
        UUID id=UUID.randomUUID();
        Event event=new Event(1,id,Instant.now(),recipient.getId(),type,type.replace('_',' '),message,"TRIP",tripId.toString());
        jdbc.update("insert into event_outbox(id,partition_key,payload) values (?,?,?)",id,
                recipient.getId().toString(),json.writeValueAsString(event));
    }
    @Transactional public void admins(String type,String message,UUID tripId) {
        users.findByRole(UserRole.ADMIN).forEach(u -> send(u,type,message,tripId));
    }
}
