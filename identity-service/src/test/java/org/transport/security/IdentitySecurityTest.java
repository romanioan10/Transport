package org.transport.security;
import jakarta.servlet.Filter;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.context.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.transport.config.*;
import org.transport.controller.*;
import org.transport.exception.GlobalExceptionHandler;
import org.transport.model.*;
import org.transport.repository.*;
import org.transport.service.*;
import tools.jackson.databind.json.JsonMapper;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class IdentitySecurityTest {
    org.springframework.web.context.support.AnnotationConfigWebApplicationContext context;
    UserRepository users;
    PasswordEncoder passwords;
    JwtService jwt;
    MockMvc mvc; User user; String token;
    @BeforeEach void setup() {
        context=new org.springframework.web.context.support.AnnotationConfigWebApplicationContext();
        context.setServletContext(new org.springframework.mock.web.MockServletContext());
        context.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("test",Map.of("app.service-token","test-service-token-at-least-32-characters")));
        context.register(Config.class);context.refresh();
        users=context.getBean(UserRepository.class);passwords=context.getBean(PasswordEncoder.class);jwt=context.getBean(JwtService.class);
        reset(users);
        mvc=MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain",Filter.class)).build();
        user=User.builder().id(1L).email("client@example.com").password(passwords.encode("test-password-123"))
            .role(UserRole.CLIENT).status(UserStatus.ACTIVE).build();
        when(users.findByEmail(user.getEmail())).thenAnswer(call->Optional.of(user));
        token=jwt.generateToken(user.getEmail());
    }
    @AfterEach void close(){if(context!=null)context.close();}
    MockHttpServletRequestBuilder api(MockHttpServletRequestBuilder request) {
        String uri=request.buildRequest(context.getServletContext()).getRequestURI();
        return request.contextPath("/api").servletPath(uri.substring(4));
    }
    @Test void protectedEndpointRejectsMissingBearer() throws Exception {
        mvc.perform(api(get("/api/users/me"))).andExpect(status().isUnauthorized());
    }
    @Test void adminLoginIsPublicEvenWhenBrowserSendsAnOldToken() throws Exception {
        user.setRole(UserRole.ADMIN);
        mvc.perform(api(post("/api/auth/login")).header("Authorization", "Bearer expired-token")
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"client@example.com","password":"test-password-123"}
                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
    }
    @Test void adminCreatedDriverCanLoginIndependentlyWithoutRevokingAdmin() throws Exception {
        user.setRole(UserRole.ADMIN);
        var driver = new java.util.concurrent.atomic.AtomicReference<User>();
        when(users.save(any(User.class))).thenAnswer(call -> {
            User saved = call.getArgument(0); saved.setId(2L); driver.set(saved); return saved;
        });
        when(users.findByEmail("driver@example.com")).thenAnswer(call -> Optional.ofNullable(driver.get()));
        mvc.perform(api(post("/api/users")).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"driver@example.com","password":"driver-password-123","firstName":"New","lastName":"Driver","role":"DRIVER","status":"ACTIVE"}
                """))
                .andExpect(status().isOk());
        // A separate browser has no existing bearer token or shared security context.
        var login = mvc.perform(api(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"driver@example.com","password":"driver-password-123"}
                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty()).andReturn();
        String driverToken = context.getBean(JsonMapper.class).readTree(login.getResponse().getContentAsString()).get("token").asText();
        mvc.perform(api(get("/api/users/me")).header("Authorization", "Bearer " + driverToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("DRIVER"));
        mvc.perform(api(get("/api/users/me")).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
    }
    @Test void wrongPasswordStillReturnsUnauthorized() throws Exception {
        mvc.perform(api(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON).content("""
                {"email":"client@example.com","password":"wrong-password"}
                """))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Invalid credentials"));
    }
    @Test void profileNeverExposesCredentialHash() throws Exception {
        mvc.perform(api(get("/api/users/me")).header("Authorization","Bearer "+token))
            .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1)).andExpect(jsonPath("$.password").doesNotExist());
    }
    @Test void disablingAccountRevokesAlreadyIssuedToken() throws Exception {
        user.setStatus(UserStatus.DISABLED);
        mvc.perform(api(get("/api/users/me")).header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void clientCannotManageUsers() throws Exception {
        mvc.perform(api(get("/api/users")).header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
    }
    @Test void internalDirectoryRejectsWrongServiceToken() throws Exception {
        mvc.perform(api(get("/api/internal/directory")).header("X-Service-Token","wrong")).andExpect(status().isForbidden());
        verify(users,never()).findAll();
    }
    @Test void registrationCannotSelectAdministratorRole() throws Exception {
        when(users.save(any(User.class))).thenAnswer(call->call.getArgument(0));
        mvc.perform(api(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"new@example.com","password":"new-password-123","firstName":"New","lastName":"Client","role":"ADMIN"}
            """)).andExpect(status().isOk());
        var saved=org.mockito.ArgumentCaptor.forClass(User.class);verify(users).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(UserRole.CLIENT);
        assertThat(passwords.matches("new-password-123",saved.getValue().getPassword())).isTrue();
    }
    @Test void concurrentDuplicateRegistrationReturnsConflictWithoutConstraintDetails() throws Exception {
        when(users.save(any(User.class))).thenThrow(new org.springframework.dao.DataIntegrityViolationException("private-constraint-detail"));
        mvc.perform(api(post("/api/auth/register")).contentType(MediaType.APPLICATION_JSON).content("""
            {"email":"race@example.com","password":"new-password-123","firstName":"New","lastName":"Client"}
            """)).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Operation conflicts with existing data"));
    }
    @Configuration @EnableWebMvc @EnableWebSecurity
    @Import({SecurityConfig.class,CorsConfig.class,PasswordConfig.class,JwtAuthenticationFilter.class,
        CustomUserDetailsService.class,SecurityErrorHandler.class,AuthController.class,UserController.class,
        DirectoryController.class,AuthService.class,UserService.class,GlobalExceptionHandler.class})
    static class Config {
        @Bean UserRepository users(){return mock(UserRepository.class);}
        @Bean DriverProfileRepository drivers(){return mock(DriverProfileRepository.class);}
        @Bean AccountProfileService profiles(){return mock(AccountProfileService.class);}
        @Bean JwtService jwt(){return new JwtService("test-signing-secret-at-least-32-characters",60000);}
        @Bean JsonMapper json(){return JsonMapper.builder().findAndAddModules().build();}
    }
}
