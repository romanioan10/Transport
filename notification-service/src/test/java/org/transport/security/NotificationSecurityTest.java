package org.transport.security;

import jakarta.servlet.Filter;
import jakarta.servlet.DispatcherType;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.transport.config.SecurityConfig;
import org.transport.config.SecurityContextConfig;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class NotificationSecurityTest {
    AnnotationConfigWebApplicationContext context;
    MockMvc mvc;
    MockRestServiceServer identity;
    StreamController controller;

    @BeforeEach void setup() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class);
        context.refresh();
        identity = context.getBean(Config.class).identity;
        controller = context.getBean(StreamController.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach void close() {
        SecurityContextHolder.clearContext();
        if (context != null) context.close();
    }

    @Test void adminStreamCompletionRetainsRequestAuthentication() throws Exception { verifyCompletion("ADMIN", 11); }
    @Test void driverStreamCompletionRetainsRequestAuthentication() throws Exception { verifyCompletion("DRIVER", 22); }
    @Test void clientStreamCompletionRetainsRequestAuthentication() throws Exception { verifyCompletion("CLIENT", 33); }

    @Test void streamCompletionWithoutRestoredContextDoesNotReauthorizeCommittedResponse() throws Exception {
        identity.expect(requestTo("http://identity.test/api/users/me"))
                .andRespond(withSuccess("{\"id\":33,\"email\":\"client@example.com\",\"role\":\"CLIENT\"}", MediaType.APPLICATION_JSON));
        var result = mvc.perform(get("/notifications/stream").header("Authorization", "Bearer valid-test-token"))
                .andExpect(request().asyncStarted()).andReturn();
        controller.emitter.send(SseEmitter.event().comment("keepalive"));
        assertTrue(result.getResponse().isCommitted());
        controller.emitter.complete();
        // Exercise container cleanup where the request context is no longer available.
        context.getBean(SecurityContextRepository.class).saveContext(
                SecurityContextHolder.createEmptyContext(), result.getRequest(), result.getResponse());
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        identity.verify();
        mvc.perform(get("/notifications/stream")).andExpect(status().isUnauthorized());
    }

    private void verifyCompletion(String role, long id) throws Exception {
        identity.expect(requestTo("http://identity.test/api/users/me"))
                .andExpect(header("Authorization", "Bearer valid-test-token"))
                .andRespond(withSuccess("{\"id\":" + id + ",\"email\":\"test@example.com\",\"role\":\"" + role + "\"}", MediaType.APPLICATION_JSON));
        var result = mvc.perform(get("/notifications/stream").header("Authorization", "Bearer valid-test-token"))
                .andExpect(status().isOk()).andExpect(request().asyncStarted()).andReturn();
        assertEquals(id, controller.userId);
        controller.emitter.send(SseEmitter.event().data(Map.of("ready", true)));
        assertTrue(result.getResponse().isCommitted());
        controller.emitter.complete();
        // The security filter chain runs again after the original thread cleared its context.
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        mvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        identity.verify(); // Exactly one initial introspection, no new session or token lookup on redispatch.
        mvc.perform(get("/notifications/stream")).andExpect(status().isUnauthorized());
    }

    @Test void anonymousStreamNeverStarts() throws Exception {
        mvc.perform(get("/notifications/stream")).andExpect(status().isUnauthorized());
        assertNull(controller.emitter);
    }

    @Test void unrelatedAsyncDispatchStillRequiresAuthentication() throws Exception {
        mvc.perform(get("/notifications").with(request -> {
            request.setDispatcherType(DispatcherType.ASYNC);
            return request;
        })).andExpect(status().isUnauthorized());
    }

    @Test void invalidTokenNeverStartsStream() throws Exception {
        identity.expect(requestTo("http://identity.test/api/users/me")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        mvc.perform(get("/notifications/stream").header("Authorization", "Bearer expired"))
                .andExpect(status().isUnauthorized());
        assertNull(controller.emitter);
    }

    @Configuration @EnableWebMvc @EnableWebSecurity
    @Import({SecurityConfig.class, SecurityContextConfig.class, JwtAuthenticationFilter.class,
            SecurityErrorHandler.class, StreamController.class})
    static class Config {
        MockRestServiceServer identity;
        @Bean RestClient identityClient() {
            var builder = RestClient.builder().baseUrl("http://identity.test/api");
            identity = MockRestServiceServer.bindTo(builder).build();
            return builder.build();
        }
        @Bean JsonMapper json() { return JsonMapper.builder().findAndAddModules().build(); }
    }

    @RestController static class StreamController {
        SseEmitter emitter;
        long userId;
        @GetMapping(value="/notifications/stream", produces=MediaType.TEXT_EVENT_STREAM_VALUE)
        SseEmitter stream(Authentication auth) {
            userId = ((JwtAuthenticationFilter.Identity) auth.getPrincipal()).id();
            return emitter = new SseEmitter(1000L);
        }
    }
}
