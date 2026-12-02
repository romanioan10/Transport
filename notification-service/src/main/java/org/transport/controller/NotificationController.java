package org.transport.controller;
import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.transport.exception.NotFoundException;
import org.transport.security.JwtAuthenticationFilter.Identity;

@RestController @RequestMapping("/notifications") @RequiredArgsConstructor @EnableScheduling @Slf4j
public class NotificationController {
    private final JdbcTemplate jdbc;
    private final Map<SseEmitter,Connection> clients=new ConcurrentHashMap<>();
    public record Notice(UUID id,String type,String title,String message,boolean read,Instant createdAt,String relatedEntityType,String relatedEntityId) {}
    private static class Connection {
        final long userId; long sequence;
        Connection(long userId,long sequence){this.userId=userId;this.sequence=sequence;}
    }
    private long user(Authentication auth){return ((Identity)auth.getPrincipal()).id();}
    private Notice notice(java.sql.ResultSet r) throws java.sql.SQLException {
        return new Notice(r.getObject("id",UUID.class),r.getString("type"),r.getString("title"),r.getString("message"),r.getBoolean("is_read"),
            r.getTimestamp("created_at").toInstant(),r.getString("related_entity_type"),r.getString("related_entity_id"));
    }
    @GetMapping public List<Notice> mine(Authentication auth) {
        return jdbc.query("select * from inbox where recipient_id=? order by created_at desc",(r,i)->notice(r),user(auth));
    }
    @PutMapping("/{id}/read") public Notice read(@PathVariable UUID id,Authentication auth) {
        var rows=jdbc.query("update inbox set is_read=true where id=? and recipient_id=? returning *",(r,i)->notice(r),id,user(auth));
        if(rows.isEmpty()) throw new NotFoundException("Notification not found"); return rows.getFirst();
    }
    @GetMapping(value="/stream",produces=MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Authentication auth,@RequestHeader(value="Last-Event-ID",defaultValue="0") long cursor) {
        // Bounded lifetime forces account/token revalidation on reconnect.
        SseEmitter emitter=createEmitter();
        clients.put(emitter,new Connection(user(auth),Math.max(0,cursor)));
        emitter.onCompletion(()->clients.remove(emitter)); emitter.onTimeout(()->{clients.remove(emitter);emitter.complete();});
        emitter.onError(e->clients.remove(emitter)); return emitter;
    }
    SseEmitter createEmitter() { return new SseEmitter(55000L); }
    @Scheduled(fixedDelay=1500) public void deliver() {
        clients.forEach((emitter,c)->{
            try {
                var rows=jdbc.query("select * from inbox where recipient_id=? and sequence>? order by sequence limit 200",
                    (r,i)->Map.entry(r.getLong("sequence"),notice(r)),c.userId,c.sequence);
                for(var row:rows){emitter.send(SseEmitter.event().id(row.getKey().toString()).name("notification").data(row.getValue()));c.sequence=row.getKey();}
                emitter.send(SseEmitter.event().comment("keepalive"));
            } catch(IOException e) {
                // A failed write is completed by the servlet container's error callback.
                // Completing here would flush the unusable response a second time.
                clients.remove(emitter);
            } catch(IllegalStateException e) {
                // Completion or timeout can race with the scheduled sender.
                clients.remove(emitter);
            } catch(Exception e) {
                clients.remove(emitter);
                log.warn("Notification delivery failed for recipient {}",c.userId,e);
                emitter.completeWithError(e);
            }
        });
    }
}
