package org.transport.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.filter.OncePerRequestFilter;
@Component @lombok.RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final RestClient identityClient;
    private final SecurityContextRepository contexts;
    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
    public record Identity(Long id,String email,String role) {}
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        String bearer=request.getHeader("Authorization");
        if(bearer!=null && bearer.startsWith("Bearer ")) {
            try {
                var user=identityClient.get().uri("/users/me")
                    .header("Authorization",bearer).retrieve().body(Identity.class);
                if(user!=null) {
                    var context=SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(new UsernamePasswordAuthenticationToken(
                        user,null,List.of(new SimpleGrantedAuthority("ROLE_"+user.role()))));
                    SecurityContextHolder.setContext(context);
                    contexts.saveContext(context,request,response);
                }
            } catch(HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
                SecurityContextHolder.clearContext();
            } catch(RestClientException e) {
                response.setStatus(503); response.setContentType("application/json");
                response.getWriter().write("{\"status\":503,\"message\":\"Identity service unavailable\"}"); return;
            }
        }
        chain.doFilter(request,response);
    }
}
