package org.transport.config;

import java.net.BindException;
import java.util.Locale;

import org.apache.coyote.http11.Http11NioProtocol;
import org.apache.tomcat.util.net.NioEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class PortFallbackConfig {

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> portFallback() {
        return factory -> {
            if (factory.getPort() == 8080) {
                factory.setProtocol(SequentialPortProtocol.class.getName());
            }
        };
    }

    public static class SequentialPortProtocol extends Http11NioProtocol {
        public SequentialPortProtocol() {
            super(new SequentialPortEndpoint());
        }
    }

    static class SequentialPortEndpoint extends NioEndpoint {
        private static final Logger log = LoggerFactory.getLogger(SequentialPortEndpoint.class);

        @Override
        protected void initServerSocket() throws Exception {
            while (true) {
                try {
                    super.initServerSocket();
                    return;
                } catch (BindException ex) {
                    int port = getPortWithOffset();
                    if (port <= 0 || port >= 65535 || getUnixDomainSocketPath() != null
                            || ex.getMessage() == null
                            || !ex.getMessage().toLowerCase(Locale.ROOT).contains("address already in use")) {
                        throw ex;
                    }
                    doCloseServerSocket();
                    log.warn("Port {} is in use. Trying port {}.", port, port + 1);
                    setPort(getPort() + 1);
                }
            }
        }
    }
}
