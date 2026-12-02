package org.transport.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.transport.dto.UserDto;
/** JWT verification and current account authorization are delegated to the issuer. */
@Component @RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final IdentityDirectory directory;
    private final RestClient identityClient;
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            try {
                UserDto user = identityClient.get().uri("/users/me")
                        .header("Authorization",header).retrieve().body(UserDto.class);
                if (user != null) {
                    // Mutations need current driver availability and admin recipients.
                    boolean force=!request.getMethod().equals("GET");
                    try {
                        directory.refresh(user,force);
                    } catch(RestClientException e) {
                        response.setStatus(503); response.setContentType("application/json");
                        response.getWriter().write("{\"status\":503,\"message\":\"Identity directory unavailable\"}"); return;
                    }
                    SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                            user.email(), null, java.util.List.of(new SimpleGrantedAuthority("ROLE_"+user.role()))));
                }
            } catch (HttpClientErrorException.Unauthorized | HttpClientErrorException.Forbidden e) {
                SecurityContextHolder.clearContext();
            } catch (RestClientException e) {
                response.setStatus(503); response.setContentType("application/json");
                response.getWriter().write("{\"status\":503,\"message\":\"Identity service unavailable\"}"); return;
            }
        }
        chain.doFilter(request,response);
    }
}
