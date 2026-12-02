package org.transport.service;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.transport.model.User;
import org.transport.repository.UserRepository;
import tools.jackson.databind.json.JsonMapper;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.mockito.ArgumentCaptor;
class NotificationOutboxTest {
    @Test void writesCredentialFreeEventIntoBusinessDatabase() {
        var jdbc=mock(JdbcTemplate.class);
        var service=new NotificationService(jdbc,new JsonMapper(),mock(UserRepository.class));
        UUID trip=UUID.randomUUID();
        service.send(User.builder().id(17L).build(),"BOOKING_CONFIRMED","Seats reserved",trip);
        var payload=ArgumentCaptor.forClass(String.class);
        verify(jdbc).update(eq("insert into event_outbox(id,partition_key,payload) values (?,?,?)"),any(UUID.class),eq("17"),payload.capture());
        var event=new JsonMapper().readTree(payload.getValue());
        assertThat(event.get("recipientId").asLong()).isEqualTo(17);
        assertThat(event.get("relatedEntityId").asText()).isEqualTo(trip.toString());
        assertThat(event.get("eventId").asText()).isNotBlank();
        assertThat(payload.getValue()).doesNotContain("must-not-leak");
    }
    @Test void absentRecipientDoesNotPublish() {
        var jdbc=mock(JdbcTemplate.class);
        new NotificationService(jdbc,new JsonMapper(),mock(UserRepository.class)).send(null,"TYPE","message",UUID.randomUUID());
        verifyNoInteractions(jdbc);
    }
}
