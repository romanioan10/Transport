package org.transport.gateway;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.cloud.gateway.route.*;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.web.server.WebFilter;
@SpringBootApplication
public class GatewayApplication {
    public static void main(String[] args){SpringApplication.run(GatewayApplication.class,args);}
    @Bean RouteLocator routes(RouteLocatorBuilder b,
            @Value("${app.identity}")String identity,@Value("${app.operations}")String operations,
            @Value("${app.notifications}")String notifications) {
        return b.routes()
            .route("identity",r->r.path("/api/auth/**","/api/users/**","/api/driver-profiles/**").uri(identity))
            .route("notifications",r->r.path("/api/notifications/**").uri(notifications))
            .route("operations",r->r.path("/api/trips/**","/api/bookings/**","/api/package-requests/**","/api/vehicles/**","/api/trailers/**","/api/assignments/**","/api/drivers/**","/api/reports/**").uri(operations))
            .route("identity-docs",r->r.path("/api/docs/identity/**").filters(f->f.rewritePath("/api/docs/identity/(?<path>.*)","/api/${path}")).uri(identity))
            .route("operations-docs",r->r.path("/api/docs/operations/**").filters(f->f.rewritePath("/api/docs/operations/(?<path>.*)","/api/${path}")).uri(operations))
            .route("notification-docs",r->r.path("/api/docs/notifications/**").filters(f->f.rewritePath("/api/docs/notifications/(?<path>.*)","/api/${path}")).uri(notifications))
            .build();
    }
    @Bean WebFilter instanceHeader(@Value("${INSTANCE_ID:${HOSTNAME:local}}")String id) {
        return (exchange,chain)->{exchange.getResponse().getHeaders().set("X-Gateway-Instance",id);return chain.filter(exchange);};
    }
}
