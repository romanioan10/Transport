package org.transport.event;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
@Component @RequiredArgsConstructor @EnableScheduling @Slf4j
public class OutboxPublisher {
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String,String> kafka;
    @Scheduled(fixedDelay=1000) @Transactional public void publish() {
        var rows=jdbc.queryForList("select id,partition_key,payload from event_outbox where published_at is null order by created_at limit 50 for update skip locked");
        for (var row:rows) {
            try {
                kafka.send("transport.notifications.v1",row.get("partition_key").toString(),row.get("payload").toString()).get(10,TimeUnit.SECONDS);
                jdbc.update("update event_outbox set published_at=now() where id=?",row.get("id"));
                log.info("Published event {}",row.get("id"));
            } catch (Exception e) {
                if(e instanceof InterruptedException) Thread.currentThread().interrupt();
                log.warn("Event {} retained for retry: {}",row.get("id"),e.getClass().getSimpleName()); break;
            }
        }
    }
}
