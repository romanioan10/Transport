package org.transport.event;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

@Service @RequiredArgsConstructor @Slf4j
public class NotificationConsumer {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;
    public record Event(int schemaVersion,UUID eventId,Instant occurredAt,Long recipientId,String type,
                        String title,String message,String relatedEntityType,String relatedEntityId) {}
    @KafkaListener(topics="transport.notifications.v1",groupId="notification-inbox-v1")
    @Transactional public void accept(String payload) {
        Event e=json.readValue(payload,Event.class);
        if(e.schemaVersion()!=1 || e.eventId()==null || e.recipientId()==null || e.occurredAt()==null
                || e.type()==null || e.title()==null || e.message()==null) throw new IllegalArgumentException("Invalid notification event");
        // Serialize short inbox commits so SSE sequence cursors cannot skip an
        // earlier sequence allocated by an as-yet uncommitted consumer transaction.
        jdbc.execute("select pg_advisory_xact_lock(17001)");
        int inserted=jdbc.update("""
            insert into inbox(id,recipient_id,type,title,message,created_at,related_entity_type,related_entity_id)
            values (?,?,?,?,?,?,?,?) on conflict(id) do nothing
            """,e.eventId(),e.recipientId(),e.type(),e.title(),e.message(),java.sql.Timestamp.from(e.occurredAt()),e.relatedEntityType(),e.relatedEntityId());
        log.info("Consumed event {} inserted={}",e.eventId(),inserted);
    }
    @Configuration static class RetryConfiguration {
        @Bean DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String,String> template) {
            var recoverer=new DeadLetterPublishingRecoverer(template);
            recoverer.setFailIfSendResultIsError(true);
            return new DefaultErrorHandler(recoverer,new FixedBackOff(2000,4));
        }
    }
}
