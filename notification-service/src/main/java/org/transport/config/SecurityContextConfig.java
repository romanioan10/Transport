package org.transport.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

@Configuration
public class SecurityContextConfig {
    @Bean
    public SecurityContextRepository securityContextRepository() {
        // Keep bearer authentication across SSE completion/error redispatches,
        // without creating an HTTP session or sharing it with another request.
        return new RequestAttributeSecurityContextRepository();
    }
}
