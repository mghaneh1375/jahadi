package four.group.jahadi.Security;

import four.group.jahadi.Enums.Access;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.servlet.Filter;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SecurityAuthorizationTest {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private JwtTokenProvider tokens;

    @BeforeAll
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(Config.class, SecurityConfig.class, JwtTokenProvider.class, JwtTokenFilter.class);
        context.refresh();
        tokens = context.getBean(JwtTokenProvider.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
        JwtTokenFilter.blackListTokens.clear();
    }

    @AfterAll
    void tearDown() { if (context != null) context.close(); }

    @ParameterizedTest
    @CsvSource({
            "ADMIN,/api/admin/probe,200", "GROUP,/api/admin/probe,403", "JAHADI,/api/admin/probe,403", "REPORTER,/api/admin/probe,403",
            "ADMIN,/api/group/probe,200", "GROUP,/api/group/probe,200", "JAHADI,/api/group/probe,403",
            "ADMIN,/api/area/probe,200", "GROUP,/api/area/probe,200", "JAHADI,/api/area/probe,403",
            "ADMIN,/api/jahadgar/probe,200", "GROUP,/api/jahadgar/probe,200", "JAHADI,/api/jahadgar/probe,200", "REPORTER,/api/jahadgar/probe,403",
            "REPORTER,/api/report/probe,200", "ADMIN,/api/report/probe,403", "GROUP,/api/report/probe,403",
            "JAHADI,/api/group/trip/myTrips/probe,200", "GROUP,/api/group/trip/myTrips/probe,200", "REPORTER,/api/group/trip/myTrips/probe,403",
            "JAHADI,/api/region/probe,200", "GROUP,/api/region/probe,200", "ADMIN,/api/drugs/probe,200", "JAHADI,/api/drugs/probe,403"
    })
    void productionUrlRulesEnforceAuthoritiesUsingRealSignedTokens(Access role, String path, int expected) throws Exception {
        mvc.perform(get(path).header("Authorization", "Bearer " + token(role))).andExpect(status().is(expected));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/admin/probe", "/api/group/probe", "/api/area/probe", "/api/jahadgar/probe", "/api/report/probe", "/api/region/probe"})
    void anonymousRequestsToProtectedRoutesAreUnauthorized(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/user/signIn", "/api/signup/probe"})
    void publicAuthenticationRoutesRemainAccessible(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isOk());
    }

    @Test
    void malformedAndRevokedTokensReturnUnauthorizedAndAuthenticationDoesNotLeakToTheNextRequest() throws Exception {
        String valid = token(Access.ADMIN);
        mvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + valid))
                .andExpect(status().isOk()).andExpect(request().sessionAttributeDoesNotExist("SPRING_SECURITY_CONTEXT"));
        mvc.perform(get("/api/admin/probe")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/probe").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        JwtTokenFilter.removeTokenFromCache(valid);
        mvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + valid))
                .andExpect(status().isUnauthorized());
    }

    private String token(Access role) {
        return tokens.createToken("synthetic-user", List.of(role), new ObjectId(), new ObjectId());
    }

    @Configuration
    @EnableWebMvc
    static class Config {
        @Bean MyUserDetails userDetails() {
            return new MyUserDetails() {
                @Override public String getSharedKeyBytes() { return JwtAuthenticationTest.KEY; }
            };
        }
        @Bean ProbeController probeController() { return new ProbeController(); }
    }

    @RestController
    static class ProbeController {
        @RequestMapping({"/api/admin/probe", "/api/group/probe", "/api/area/probe", "/api/jahadgar/probe", "/api/report/probe",
                "/api/group/trip/myTrips/probe", "/api/region/probe", "/api/drugs/probe", "/api/user/signIn", "/api/signup/probe"})
        String probe() { return "ok"; }
    }
}
