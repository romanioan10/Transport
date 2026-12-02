package org.transport.controller;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.transport.exception.GlobalExceptionHandler;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationStreamErrorTest {
    StreamController controller;
    MockMvc mvc;

    @BeforeEach void setup() {
        controller = new StreamController();
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test void disconnectOnCommittedStreamResolvesWithoutJsonConversion() throws Exception {
        var result = mvc.perform(get("/stream")).andExpect(request().asyncStarted()).andReturn();
        controller.emitter.send(SseEmitter.event().comment("keepalive"));
        assertTrue(result.getResponse().isCommitted());
        String before = result.getResponse().getContentAsString();
        var failure = new AsyncRequestNotUsableException("Servlet container error notification for disconnected client");
        controller.emitter.completeWithError(failure);

        var dispatched = mvc.perform(asyncDispatch(result)).andReturn();
        assertSame(failure, dispatched.getResolvedException());
        assertEquals(before, result.getResponse().getContentAsString());
    }

    @Test void unexpectedStreamFailureDoesNotAppendJsonToCommittedStream() throws Exception {
        var result = mvc.perform(get("/stream")).andExpect(request().asyncStarted()).andReturn();
        controller.emitter.send(SseEmitter.event().comment("keepalive"));
        String before = result.getResponse().getContentAsString();
        controller.emitter.completeWithError(new IllegalStateException("Database unavailable"));
        mvc.perform(asyncDispatch(result));
        assertEquals(before, result.getResponse().getContentAsString());
    }

    @Test void unexpectedFailureBeforeCommitReturnsJsonError() throws Exception {
        var result = mvc.perform(get("/stream")).andExpect(request().asyncStarted()).andReturn();
        controller.emitter.completeWithError(new IllegalStateException("Database unavailable"));
        mvc.perform(asyncDispatch(result)).andExpect(status().isInternalServerError())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
        assertTrue(result.getResponse().getContentAsString().contains("INTERNAL_ERROR"));
    }

    @RestController static class StreamController {
        SseEmitter emitter;
        @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
        SseEmitter stream() { return emitter = new SseEmitter(55000L); }
    }
}
