package org.transport.event;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
class NotificationConsumerTest {
    @Test void rejectsUnsupportedOrIncompleteEventBeforeDatabaseWrite() {
        var jdbc=mock(JdbcTemplate.class);
        var consumer=new NotificationConsumer(jdbc,new JsonMapper());
        assertThatThrownBy(()->consumer.accept("{\"schemaVersion\":2}")).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(jdbc);
    }
    @Test void duplicateEventUsesDatabaseConflictDeduplication() {
        var jdbc=mock(JdbcTemplate.class);
        var consumer=new NotificationConsumer(jdbc,new JsonMapper());
        String payload="""
            {"schemaVersion":1,"eventId":"1f31a611-0e62-4643-ae67-bfca875cfa62",
             "occurredAt":"2026-11-30T00:00:00Z","recipientId":7,"type":"TRIP_CANCELLED",
             "title":"Trip cancelled","message":"Your trip was cancelled","relatedEntityType":"TRIP","relatedEntityId":"trip-1"}
            """;
        consumer.accept(payload);consumer.accept(payload);
        verify(jdbc,times(2)).update(contains("on conflict(id) do nothing"),any(Object[].class));
    }
}
