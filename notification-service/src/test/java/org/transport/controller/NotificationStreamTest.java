package org.transport.controller;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.transport.security.JwtAuthenticationFilter.Identity;
import static org.junit.jupiter.api.Assertions.*;

class NotificationStreamTest {
    @Test void disconnectedClientIsRemovedWithoutFlushingAndOtherClientsContinue() {
        verifyDisconnect(new IOException("Connection aborted"));
    }

    @Test void unusableResponseIsRemovedWithoutFlushing() {
        verifyDisconnect(new AsyncRequestNotUsableException("Response not usable after response errors"));
    }

    @Test void completedStreamRaceIsRemovedWithoutCompletingAgain() {
        verifyDisconnect(new IllegalStateException("ResponseBodyEmitter has already completed"));
    }

    private void verifyDisconnect(Exception failure) {
        var jdbc = new Inbox();
        var disconnected = new TrackingEmitter(failure);
        var healthy = new TrackingEmitter(null);
        var controller = controller(jdbc, disconnected, healthy);
        var auth = new UsernamePasswordAuthenticationToken(new Identity(17L, "client@example.com", "CLIENT"), null);
        controller.stream(auth, 0);
        controller.stream(auth, 0);

        assertDoesNotThrow(controller::deliver);
        assertDoesNotThrow(controller::deliver);

        assertEquals(1, disconnected.sends);
        assertEquals(0, disconnected.completions);
        assertNull(disconnected.error);
        assertEquals(2, healthy.sends);
        assertEquals(3, jdbc.queries);
    }

    @Test void databaseFailureCompletesWithOriginalErrorAndRemovesStream() {
        var jdbc = new Inbox();
        jdbc.failure = new DataAccessResourceFailureException("Database unavailable");
        var emitter = new TrackingEmitter(null);
        var controller = controller(jdbc, emitter);
        controller.stream(new UsernamePasswordAuthenticationToken(
                new Identity(17L, "client@example.com", "CLIENT"), null), 0);
        controller.deliver();
        controller.deliver();
        assertSame(jdbc.failure, emitter.error);
        assertEquals(1, jdbc.queries);
    }

    private NotificationController controller(Inbox jdbc, TrackingEmitter... emitters) {
        var pending = new ArrayDeque<SseEmitter>(List.of(emitters));
        return new NotificationController(jdbc) {
            @Override SseEmitter createEmitter() { return pending.remove(); }
        };
    }

    static class Inbox extends JdbcTemplate {
        int queries;
        RuntimeException failure;
        @Override public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
            queries++;
            if (failure != null) throw failure;
            return List.of();
        }
    }

    static class TrackingEmitter extends SseEmitter {
        final Exception failure;
        int sends, completions;
        Throwable error;
        TrackingEmitter(Exception failure) { this.failure = failure; }
        @Override public void send(SseEventBuilder event) throws IOException {
            sends++;
            if (failure instanceof IOException io) throw io;
            if (failure instanceof RuntimeException runtime) throw runtime;
        }
        @Override public void complete() { completions++; }
        @Override public void completeWithError(Throwable error) { this.error = error; }
    }
}
