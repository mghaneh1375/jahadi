package four.group.jahadi.Security;

import four.group.jahadi.Enums.Access;
import four.group.jahadi.Service.GroupDeletionService;
import four.group.jahadi.Service.GroupService;
import four.group.jahadi.Service.GroupReportService;
import four.group.jahadi.Service.dashboard.GroupDashboardService;
import four.group.jahadi.Repository.ReportAccessForGroupRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Routes.API.GroupAPIRoutes.GroupDashboardAPIRoutes;
import four.group.jahadi.Service.UserService;
import four.group.jahadi.Routes.API.AdminAPIRoutes.AdminGroupAPIRoutes;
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
import org.springframework.test.util.ReflectionTestUtils;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
        context.register(Config.class, SecurityConfig.class, JwtTokenProvider.class, JwtTokenFilter.class, JwtTokenBlacklist.class);
        context.refresh();
        tokens = context.getBean(JwtTokenProvider.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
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
        tokens.removeTokenFromCache(valid);
        mvc.perform(get("/api/admin/probe").header("Authorization", "Bearer " + valid))
                .andExpect(status().isUnauthorized());
    }

    private String token(Access role) {
        ObjectId group = new ObjectId(), id = new ObjectId();
        return tokens.createToken("synthetic-user", List.of(role), group, id);
    }

    @Test
    void onlyAnAdministratorCanCallTheActualGroupDeletionRouteWithoutAConfirmationParameter() throws Exception {
        ObjectId group = new ObjectId();
        mvc.perform(delete("/api/admin/group/remove/" + group)).andExpect(status().isUnauthorized());
        for (Access role : List.of(Access.GROUP, Access.JAHADI, Access.REPORTER)) {
            mvc.perform(delete("/api/admin/group/remove/" + group).header("Authorization", "Bearer " + token(role)))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(delete("/api/admin/group/remove/" + group).header("Authorization", "Bearer " + token(Access.ADMIN)))
                .andExpect(status().isNoContent());
        verify(context.getBean(GroupDeletionService.class)).remove(group);
    }

    @Test
    void delegatedReporterReadsEveryDashboardTabOnlyForTheTokenGroupAndLosesAccessOnRevocation() throws Exception {
        ObjectId group = new ObjectId(), user = new ObjectId(), otherGroup = new ObjectId();
        ReportAccessForGroupRepository grants = context.getBean(ReportAccessForGroupRepository.class);
        GroupDashboardService dashboard = context.getBean(GroupDashboardService.class);
        reset(grants, dashboard);
        String token = tokens.createToken("synthetic-reporter", List.of(Access.JAHADI), group, user);
        String[] paths = {"", "/active-trips", "/all-trips", "/members-report", "/get-total-recepted-patients",
                "/get-trips-per-month?year=1405", "/per-province-trips?from=1405/01/01&to=1405/12/29",
                "/get-patients-stat", "/get-patients-answers?moduleId=" + new ObjectId()};
        for (String path : paths) mvc.perform(get("/api/group/dashboard" + path)
                .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        verifyNoInteractions(dashboard);
        when(grants.existsAccessByGroupIdAndUserId(group, user)).thenReturn(true);
        for (String path : paths) mvc.perform(get("/api/group/dashboard" + path)
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        // A caller-supplied groupId never overrides the signed token's group.
        mvc.perform(get("/api/group/dashboard/all-trips").param("groupId", otherGroup.toString())
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        verify(dashboard, atLeastOnce()).allTrips(group);
        verify(dashboard, never()).allTrips(otherGroup);
        verify(dashboard).cartable(group);
        verify(dashboard).activeTripsReport(group);
        verify(dashboard).membersReport(group);
        verify(dashboard).getTotalReceptedPatients(group);
        verify(dashboard).getTripsPerMonth(group, "1405");
        verify(dashboard).getPatientsStat(null, null, null, group);
        mvc.perform(get("/api/group/dashboard/projects-needed-action").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/group/probe").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        mvc.perform(delete("/api/group/dashboard").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        String otherToken = tokens.createToken("synthetic-reporter", List.of(Access.JAHADI), otherGroup, user);
        mvc.perform(get("/api/group/dashboard").header("Authorization", "Bearer " + otherToken)).andExpect(status().isForbidden());
        clearInvocations(dashboard);
        when(grants.existsAccessByGroupIdAndUserId(group, user)).thenReturn(false);
        for (String path : paths) mvc.perform(get("/api/group/dashboard" + path)
                .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        verifyNoInteractions(dashboard);
    }

    @Test
    void groupAndAdminRetainDashboardAccessButGlobalReporterAndMissingGroupDoNot() throws Exception {
        for (Access role : List.of(Access.GROUP, Access.ADMIN))
            mvc.perform(get("/api/group/dashboard").header("Authorization", "Bearer " + token(role))).andExpect(status().isOk());
        mvc.perform(get("/api/group/dashboard").header("Authorization", "Bearer " + token(Access.REPORTER)))
                .andExpect(status().isForbidden());
        String noGroup = tokens.createToken("synthetic-user", List.of(Access.JAHADI), null, new ObjectId());
        mvc.perform(get("/api/group/dashboard").header("Authorization", "Bearer " + noGroup)).andExpect(status().isForbidden());
    }

    @Configuration
    @EnableWebMvc
    static class Config {
        @Bean org.modelmapper.ModelMapper modelMapper() { return new org.modelmapper.ModelMapper(); }
        @Bean GroupService groupService() { return mock(GroupService.class); }
        @Bean GroupDeletionService deletionService() { return mock(GroupDeletionService.class); }
        @Bean UserService userService() { return mock(UserService.class); }
        @Bean AdminGroupAPIRoutes adminGroups() { return new AdminGroupAPIRoutes(); }
        @Bean MyUserDetails userDetails(JwtTokenBlacklist blacklist) {
            MyUserDetails details = new MyUserDetails() {
                @Override public String getSharedKeyBytes() { return JwtAuthenticationTest.KEY; }
            };
            ReflectionTestUtils.setField(details, "blacklist", blacklist);
            return details;
        }
        @Bean ReportAccessForGroupRepository reportGrants() { return mock(ReportAccessForGroupRepository.class); }
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean GroupReportService groupReports(ReportAccessForGroupRepository grants, UserRepository users) {
            return new GroupReportService(grants, users);
        }
        @Bean GroupDashboardService groupDashboard() { return mock(GroupDashboardService.class); }
        @Bean GroupDashboardAPIRoutes dashboardRoutes(GroupDashboardService dashboard, GroupReportService reports) {
            return new GroupDashboardAPIRoutes(dashboard, reports);
        }
        @Bean four.group.jahadi.Routes.API.ExceptionHandler errors() { return new four.group.jahadi.Routes.API.ExceptionHandler(); }
        @Bean ProbeController probeController() { return new ProbeController(); }
    }

    @RestController
    static class ProbeController {
        @RequestMapping({"/api/admin/probe", "/api/group/probe", "/api/area/probe", "/api/jahadgar/probe", "/api/report/probe",
                "/api/group/trip/myTrips/probe", "/api/region/probe", "/api/drugs/probe", "/api/user/signIn", "/api/signup/probe"})
        String probe() { return "ok"; }
    }
}
