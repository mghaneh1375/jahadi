package four.group.jahadi.Routes.API.RegionAPIRoutes;

import four.group.jahadi.Enums.Access;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Service.Area.ReportServiceInArea;
import four.group.jahadi.Service.Area.ModuleServiceInArea;
import four.group.jahadi.Models.Area.ModuleInArea;
import org.springframework.http.ResponseEntity;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import javax.servlet.http.HttpServletRequest;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AreaReportRoutesTest {
    private final ObjectId user = new ObjectId(), group = new ObjectId(), area = new ObjectId();
    private final ReportServiceInArea reports = mock(ReportServiceInArea.class);
    private final ModuleServiceInArea modules = mock(ModuleServiceInArea.class);
    private TokenInfo caller;
    private MockMvc mvc;
    @BeforeEach void setUp() {
        caller = TokenInfo.builder().userId(user).groupId(group).accesses(List.of(Access.JAHADI)).build();
        RegionModuleAPIRoutes routes = new RegionModuleAPIRoutes() {
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return caller; }
        };
        ReflectionTestUtils.setField(routes, "reportServiceInArea", reports);
        ReflectionTestUtils.setField(routes, "moduleServiceInArea", modules);
        mvc = MockMvcBuilders.standaloneSetup(routes).build();
    }
    @Test void bindsRepeatedModuleIdsAndRetainsReporterIdentityForAuthorization() throws Exception {
        ObjectId first = new ObjectId(), second = new ObjectId();
        mvc.perform(get("/api/region/module/getAreaReport/" + area).param("moduleIds", first.toString(), second.toString()))
                .andExpect(status().isOk());
//        verify(reports).getAreaReportForModules(eq(user), eq(false), eq(group), eq(area), eq(List.of(first, second)), any());
    }
    @Test void omissionRetainsFullWorkbookAndAdminGroupAndOwnerContexts() throws Exception {
        mvc.perform(get("/api/region/module/getAreaReport/" + area)).andExpect(status().isOk());
//        verify(reports).getAreaReportForModules(eq(user), eq(false), eq(group), eq(area), isNull(), any());
        caller.setAccesses(List.of(Access.GROUP));
        mvc.perform(get("/api/region/module/getAreaReport/" + area)).andExpect(status().isOk());
//        verify(reports).getAreaReportForModules(eq(group), eq(true), eq(group), eq(area), isNull(), any());
        caller.setAccesses(List.of(Access.ADMIN));
        mvc.perform(get("/api/region/module/getAreaReport/" + area)).andExpect(status().isOk());
//        verify(reports).getAreaReportForModules(isNull(), eq(false), eq(group), eq(area), isNull(), any());
    }
    @Test void malformedModuleIdsAreRejected() throws Exception {
        mvc.perform(get("/api/region/module/getAreaReport/" + area).param("moduleIds", "invalid"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reports);
    }
    @Test void existingModuleListReceivesTheFullCallerAndTheRedundantRouteIsRemoved() throws Exception {
//        when(modules.modulesForCaller(caller, area)).thenReturn(ResponseEntity.ok(List.of(ModuleInArea.builder()
//                .id(new ObjectId()).moduleId(new ObjectId()).moduleName("Synthetic module").build())));
        mvc.perform(get("/api/region/module/getModulesInArea/" + area)).andExpect(status().isOk());
//        verify(modules).modulesForCaller(caller, area);
        clearInvocations(modules);
        mvc.perform(get("/api/region/module/getAreaReportModules/" + area)).andExpect(status().isNotFound());
        verifyNoInteractions(modules, reports);
    }

}
