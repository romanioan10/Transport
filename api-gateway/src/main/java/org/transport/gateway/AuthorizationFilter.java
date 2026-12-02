package org.transport.gateway;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.*;
import reactor.core.publisher.Mono;

/** The gateway validates bearer tokens; services independently repeat authorization. */
@Component
public class AuthorizationFilter implements WebFilter {
    private final WebClient identity;
    public AuthorizationFilter(@Value("${app.identity}") String url) {
        identity=WebClient.builder().baseUrl(url).build();
    }
    @Override public Mono<Void> filter(ServerWebExchange exchange,WebFilterChain chain) {
        String path=exchange.getRequest().getPath().value();
        HttpMethod method=exchange.getRequest().getMethod();
        boolean publicRequest=!path.startsWith("/api/") || path.startsWith("/api/docs/")
            || method==HttpMethod.OPTIONS
            || (method==HttpMethod.POST && (path.equals("/api/auth/login") || path.equals("/api/auth/register")))
            || (method==HttpMethod.GET && (path.equals("/api/trips/available") || path.matches("/api/trips/available/[^/]+")));
        if(publicRequest)return chain.filter(exchange);
        String bearer=exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if(bearer==null || !bearer.startsWith("Bearer "))return reject(exchange,HttpStatus.UNAUTHORIZED);
        // Timeout only introspection, never the downstream SSE response.
        return identity.get().uri("/api/users/me").header(HttpHeaders.AUTHORIZATION,bearer)
            .exchangeToMono(response->Mono.just(response.statusCode()))
            .timeout(Duration.ofSeconds(5)).onErrorReturn(HttpStatus.SERVICE_UNAVAILABLE)
            .flatMap(status->status.is2xxSuccessful()?chain.filter(exchange):reject(exchange,
                status.value()==401 || status.value()==403 ? HttpStatus.UNAUTHORIZED : HttpStatus.SERVICE_UNAVAILABLE));
    }
    private Mono<Void> reject(ServerWebExchange exchange,HttpStatus status) {
        var response=exchange.getResponse();response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        if(status==HttpStatus.UNAUTHORIZED)response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE,"Bearer");
        String body="{\"status\":"+status.value()+",\"error\":\""+status.name()+"\",\"message\":\""+
            (status==HttpStatus.UNAUTHORIZED?"Authentication required":"Identity service unavailable")+"\"}";
        return response.writeWith(Mono.just(response.bufferFactory().wrap(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
    }
}
