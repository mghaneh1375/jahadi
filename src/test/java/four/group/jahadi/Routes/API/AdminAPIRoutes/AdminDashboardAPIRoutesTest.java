package four.group.jahadi.Routes.API.AdminAPIRoutes;

import four.group.jahadi.Repository.Area.impl.GroupMembersReport;
import four.group.jahadi.Security.JwtTokenFilter;
import four.group.jahadi.Security.JwtTokenProvider;
import four.group.jahadi.Security.SecurityConfig;
import four.group.jahadi.Service.dashboard.AdminDashboardService;
import four.group.jahadi.Service.dashboard.ActiveTripsReportService;
import four.group.jahadi.Service.dashboard.AdminTripsDashboardService;
import four.group.jahadi.Service.dashboard.AdminPatientsDashboardService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import javax.servlet.Filter;
import javax.servlet.http.HttpServletRequest;
import java.util.Collections;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminDashboardAPIRoutesTest {
    private AnnotationConfigWebApplicationContext context;
    private AdminDashboardService service;
    private AdminTripsDashboardService tripsService;
    private AdminPatientsDashboardService patientsService;
    private ActiveTripsReportService activeTripsService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.addBeanFactoryPostProcessor(factory -> factory.registerSingleton("jwtTokenProvider", mock(JwtTokenProvider.class)));
        context.register(Config.class, SecurityConfig.class);
        context.refresh();
        service = context.getBean(AdminDashboardService.class);
        tripsService = context.getBean(AdminTripsDashboardService.class);
        patientsService = context.getBean(AdminPatientsDashboardService.class);
        activeTripsService = context.getBean(ActiveTripsReportService.class);
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (context != null) context.close();
    }

    @Test
    void adminCanReadAndForceRefreshTheGlobalReport() throws Exception {
        when(service.membersReport(null)).thenReturn(new GroupMembersReport());
        when(service.membersReportForceReload(null)).thenReturn(new GroupMembersReport());
        mvc.perform(get("/api/admin/dashboard/members-report").header("Test-Role", "ADMIN")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/members-report").header("Test-Role", "ADMIN")
                .param("forceReload", "true")).andExpect(status().isOk());
        verify(service).membersReport(null);
        verify(service).membersReportForceReload(null);
    }

    @Test
    void groupAndJahadgarAccountsCannotReadTheGlobalReport() throws Exception {
        for (String role : new String[] {"GROUP", "JAHADI"}) {
            mvc.perform(get("/api/admin/dashboard/members-report").header("Test-Role", role)).andExpect(status().isForbidden());
            for (String path : new String[] {"all-trips", "get-trips-per-month?year=1405", "per-province-trips?from=1405-01-01&to=1405-12-29",
                    "active-trips", "province-group-trips?province=test&from=1405-01-01&to=1405-12-29",
                    "group-filter-options", "patient-filter-options", "get-patients-stat", "get-patients-answers?moduleId=111111111111111111111111"}) {
                mvc.perform(get("/api/admin/dashboard/" + path).header("Test-Role", role)).andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(service, tripsService, patientsService, activeTripsService);
    }

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mvc.perform(get("/api/admin/dashboard/members-report")).andExpect(status().isUnauthorized());
        for (String path : new String[] {"all-trips", "get-trips-per-month?year=1405", "per-province-trips?from=1405-01-01&to=1405-12-29",
                "active-trips", "province-group-trips?province=test&from=1405-01-01&to=1405-12-29",
                    "group-filter-options", "patient-filter-options", "get-patients-stat", "get-patients-answers?moduleId=111111111111111111111111"}) {
            mvc.perform(get("/api/admin/dashboard/" + path)).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service, tripsService, patientsService, activeTripsService);
    }

    @Test
    void adminCanReadAndRefreshAllThreeTripReportsWithTheirFilters() throws Exception {
        mvc.perform(get("/api/admin/dashboard/all-trips").header("Test-Role", "ADMIN")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/all-trips").header("Test-Role", "ADMIN").param("forceRefresh", "true")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-trips-per-month").header("Test-Role", "ADMIN").param("year", "1405")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-trips-per-month").header("Test-Role", "ADMIN").param("year", "1404")
                .param("forceReload", "true")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/per-province-trips").header("Test-Role", "ADMIN")
                .param("from", "1405-01-01").param("to", "1405-12-29")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/per-province-trips").header("Test-Role", "ADMIN")
                .param("from", "1404-01-01").param("to", "1404-12-29").param("forceReload", "true")).andExpect(status().isOk());
        verify(tripsService).allTrips(null);
        verify(tripsService).allTripsForceReload(null);
        verify(tripsService).tripsPerMonth("1405", null);
        verify(tripsService).tripsPerMonthForceReload("1404", null);
        verify(tripsService).perProvinceTrips("1405-01-01", "1405-12-29", null);
        verify(tripsService).perProvinceTripsForceReload("1404-01-01", "1404-12-29", null);
    }

    @Test
    void adminPatientReportsBindAllFiltersAndRefreshIndependently() throws Exception {
        ObjectId module = new ObjectId();
        ObjectId area = new ObjectId();
        ObjectId trip = new ObjectId();
        mvc.perform(get("/api/admin/dashboard/patient-filter-options").header("Test-Role", "ADMIN")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-stat").header("Test-Role", "ADMIN")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-stat").header("Test-Role", "ADMIN")
                .param("moduleId", module.toString()).param("areaId", area.toString()).param("tripId", trip.toString())
                .param("forceReload", "true")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-answers").header("Test-Role", "ADMIN")
                .param("moduleId", module.toString()).param("areaId", area.toString()).param("tripId", trip.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-answers").header("Test-Role", "ADMIN")
                .param("moduleId", module.toString()).param("forceReload", "true")).andExpect(status().isOk());
        verify(patientsService).filterOptions(null);
        verify(patientsService).statistics(null, null, null, null);
        verify(patientsService).statisticsForceReload(module, area, trip, null);
        verify(patientsService).answers(module, area, trip, null);
        verify(patientsService).answersForceReload(module, null, null, null);
    }

    @Test
    void patientAnswersRequireAModuleAndInvalidFilterIdsAreRejected() throws Exception {
        mvc.perform(get("/api/admin/dashboard/get-patients-answers").header("Test-Role", "ADMIN")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/dashboard/get-patients-stat").header("Test-Role", "ADMIN")
                .param("tripId", "invalid")).andExpect(status().isBadRequest());
        verifyNoInteractions(patientsService);
    }

    @Test
    void provinceMetricsRetainTheirDateFiltersAndSupportForcedRefresh() throws Exception {
        String from = "1405-01-01";
        String to = "1405-07-27";
        for (String metric : new String[] {"areasPerProvince", "membersPerProvince", "patientsPerProvince",
                "drugsPerProvince", "externalServicesPerProvince", "finantialExternalServicesPerProvince"}) {
            mvc.perform(get("/api/admin/dashboard/" + metric).header("Test-Role", "ADMIN")
                    .param("from", from).param("to", to)).andExpect(status().isOk());
            mvc.perform(get("/api/admin/dashboard/" + metric).header("Test-Role", "ADMIN")
                    .param("from", from).param("to", to).param("forceReload", "true")).andExpect(status().isOk());
        }
        verify(service).areasPerProvince(from, to, null);
        verify(service).areasPerProvinceForceReload(from, to, null);
        verify(service).membersPerProvince(from, to, null);
        verify(service).membersPerProvinceForceReload(from, to, null);
        verify(service).patientsPerProvince(from, to, null);
        verify(service).patientsPerProvinceForceReload(from, to, null);
        verify(service).drugsPerProvince(from, to, null);
        verify(service).drugsPerProvinceForceReload(from, to, null);
        verify(service).externalServicesPerProvince(from, to, null);
        verify(service).externalServicesPerProvinceForceReload(from, to, null);
        verify(service).finantialExternalServicesPerProvince(from, to, null);
        verify(service).finantialExternalServicesPerProvinceForceReload(from, to, null);
    }

    @Test
    void adminCanReadCurrentTripsAndProvinceGroupCountsWithTheSelectedRange() throws Exception {
        when(activeTripsService.allActiveTrips()).thenReturn(new four.group.jahadi.DTO.profile.ActiveTripsCartable(java.util.List.of()));
        ObjectId group = new ObjectId();
        when(tripsService.provinceGroupTrips("تهران", "1405-01-01", "1405-07-27", null)).thenReturn(java.util.List.of(
                new four.group.jahadi.DTO.dashboard.ProvinceGroupTrips(group, "گروه نمونه", 3)));
        mvc.perform(get("/api/admin/dashboard/active-trips").header("Test-Role", "ADMIN").accept(org.springframework.http.MediaType.APPLICATION_JSON))
                .andExpect(status().isOk()).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.activeTrips").isArray());
        mvc.perform(get("/api/admin/dashboard/province-group-trips").header("Test-Role", "ADMIN").accept(org.springframework.http.MediaType.APPLICATION_JSON)
                .param("province", "تهران").param("from", "1405-01-01").param("to", "1405-07-27"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].groupId").value(group.toHexString()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$[0].tripCount").value(3));
        mvc.perform(get("/api/admin/dashboard/province-group-trips").header("Test-Role", "ADMIN")
                .param("from", "1405-01-01").param("to", "1405-07-27")).andExpect(status().isBadRequest());
        verify(activeTripsService).allActiveTrips();
        verify(tripsService).provinceGroupTrips("تهران", "1405-01-01", "1405-07-27", null);
    }

    @Test
    void selectedGroupIsBoundAcrossEveryDashboardReportFamily() throws Exception {
        ObjectId group = new ObjectId();
        ObjectId module = new ObjectId();
        when(activeTripsService.forGroup(group)).thenReturn(new four.group.jahadi.DTO.profile.ActiveTripsCartable(java.util.List.of()));
        when(service.groupFilterOptions()).thenReturn(java.util.List.of());

        mvc.perform(get("/api/admin/dashboard/group-filter-options").header("Test-Role", "ADMIN")).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/active-trips").header("Test-Role", "ADMIN").param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/all-trips").header("Test-Role", "ADMIN").param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-trips-per-month").header("Test-Role", "ADMIN")
                .param("year", "1405").param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/members-report").header("Test-Role", "ADMIN")
                .param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/patient-filter-options").header("Test-Role", "ADMIN")
                .param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-stat").header("Test-Role", "ADMIN")
                .param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/get-patients-answers").header("Test-Role", "ADMIN")
                .param("moduleId", module.toString()).param("groupId", group.toString())).andExpect(status().isOk());
        mvc.perform(get("/api/admin/dashboard/areasPerProvince").header("Test-Role", "ADMIN")
                .param("from", "1405-01-01").param("to", "1405-12-29").param("groupId", group.toString())).andExpect(status().isOk());

        verify(service).groupFilterOptions();
        verify(activeTripsService).forGroup(group);
        verify(tripsService).allTrips(group);
        verify(tripsService).tripsPerMonth("1405", group);
        verify(service).membersReport(group);
        verify(patientsService).filterOptions(group);
        verify(patientsService).statistics(null, null, null, group);
        verify(patientsService).answers(module, null, null, group);
        verify(service).areasPerProvince("1405-01-01", "1405-12-29", group);
    }

    @Configuration
    @EnableWebMvc
    static class Config {
        @Bean AdminDashboardService service() { return mock(AdminDashboardService.class); }
        @Bean AdminTripsDashboardService tripsService() { return mock(AdminTripsDashboardService.class); }
        @Bean AdminPatientsDashboardService patientsService() { return mock(AdminPatientsDashboardService.class); }
        @Bean ActiveTripsReportService activeTripsService() { return mock(ActiveTripsReportService.class); }
        @Bean AdminDashboardAPIRoutes routes(AdminDashboardService service, AdminTripsDashboardService tripsService, AdminPatientsDashboardService patientsService, ActiveTripsReportService activeTripsService) {
            return new AdminDashboardAPIRoutes(service, tripsService, patientsService, activeTripsService);
        }
        @Bean UserDetailsService userDetailsService() {
            return username -> { throw new UsernameNotFoundException(username); };
        }
        @Bean JwtTokenFilter jwtTokenFilter() {
            // Exercise the production URL rules with synthetic identities, without JWT/database access.
            return new JwtTokenFilter() {
                @Override
                public boolean isAuth(HttpServletRequest request) {
                    String role = request.getHeader("Test-Role");
                    if (role == null) return false;
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken("test", "", Collections.singletonList(new SimpleGrantedAuthority(role))));
                    return true;
                }
            };
        }
    }
}
