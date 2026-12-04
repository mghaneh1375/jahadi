package four.group.jahadi.Routes.API.JahadgarAPIRoutes;

import four.group.jahadi.Enums.Access;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Routes.API.GroupAPIRoutes.DrugAPIRoutes;
import four.group.jahadi.Routes.API.GroupAPIRoutes.EquipmentAPIRoutes;
import four.group.jahadi.Service.*;
import four.group.jahadi.Service.Area.DrugServiceInArea;
import javax.servlet.http.HttpServletRequest;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WarehouseImportRouteTest {
    @Test void nativeEquipmentDateFilterBindsWithoutChangingDelegatedAccess() throws Exception {
        EquipmentServiceInArea access = mock(EquipmentServiceInArea.class);
        EquipmentService catalog = mock(EquipmentService.class);
        when(access.checkAccessToWareHouse(group, user)).thenReturn(org.springframework.http.ResponseEntity.ok(true));
        JahadgarEquipmentAPIRoutes route = new JahadgarEquipmentAPIRoutes(access, catalog) {
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return identity; }
        };
        mvc(route).perform(get("/api/jahadgar/equipment/list").param("pageIndex", "0").param("pageSize", "20").param("fromBuyAt", "2026-12-03T00:00:00")).andExpect(status().isOk());
        verify(catalog).paginateList(0, 20, group, null, null, null, null, null, null, null, null, null, java.time.LocalDateTime.of(2026, 12, 3, 0, 0), null, null, null);
    }
    @Test void nativeWarehouseDateFilterBindsAsAnIsoLocalDateTime() throws Exception {
        DrugService catalog = mock(DrugService.class);
        JahadgarDrugService access = mock(JahadgarDrugService.class);
        when(access.checkAccessToWareHouse(group, user)).thenReturn(org.springframework.http.ResponseEntity.ok(true));
        JahadgarDrugAPIRoutes route = new JahadgarDrugAPIRoutes(access, mock(DrugServiceInArea.class), catalog) {
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return identity; }
        };
        mvc(route).perform(get("/api/jahadgar/drug/list").param("pageIndex", "0").param("pageSize", "20").param("fromExpireAt", "2026-12-03T00:00:00")).andExpect(status().isOk());
        verify(catalog).paginateList(0, 20, group, null, null, null, null, null, java.time.LocalDateTime.of(2026, 12, 3, 0, 0), null, null, null);
    }
    final ObjectId user = new ObjectId(), group = new ObjectId(), area = new ObjectId();
    final TokenInfo identity = TokenInfo.builder().userId(user).groupId(group).username("Synthetic staff").accesses(List.of(Access.JAHADI)).build();
    MockMultipartFile file() { return new MockMultipartFile("file", "synthetic.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", new byte[]{1, 2, 3}); }
    MockMvc mvc(Object route) { return MockMvcBuilders.standaloneSetup(route).setControllerAdvice(new four.group.jahadi.Routes.API.ExceptionHandler()).build(); }

    @Test void catalogDrugImportBindsTheFilePartAndAuthenticatedIdentity() throws Exception {
        DrugService service = mock(DrugService.class);
        DrugAPIRoutes route = new DrugAPIRoutes(service, mock(DrugServiceInArea.class), mock(JahadgarDrugService.class), mock(GroupReportService.class)) {
            @Override protected TokenInfo getTokenInfo(HttpServletRequest request) { return identity; }
        };
        MockMultipartFile file = file();
        mvc(route).perform(multipart("/api/drug/batchStore").file(file)).andExpect(status().isOk());
        verify(service).batchStore(file, user, group);
    }

    @Test void catalogEquipmentImportBindsTheFilePartAndDelegatedMode() throws Exception {
        EquipmentService service = mock(EquipmentService.class);
        EquipmentAPIRoutes route = new EquipmentAPIRoutes() {
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return identity; }
        };
        ReflectionTestUtils.setField(route, "equipmentService", service);
        MockMultipartFile file = file();
        mvc(route).perform(multipart("/api/equipment/batchStore").file(file)).andExpect(status().isOk());
        verify(service).batchStore(file, user, group, false);
    }

    @Test void areaDrugImportUsesPutAndTheSelectedArea() throws Exception {
        DrugServiceInArea service = mock(DrugServiceInArea.class);
        JahadgarDrugAPIRoutes route = new JahadgarDrugAPIRoutes(mock(JahadgarDrugService.class), service, mock(DrugService.class)) {
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return identity; }
        };
        MockMultipartFile file = file();
        mvc(route).perform(multipart("/api/jahadgar/drug/addBatchDrugsToList/" + area).file(file).with(request -> { request.setMethod("PUT"); return request; })).andExpect(status().isOk());
        verify(service).addBatchDrugsToList(user, group, "Synthetic staff", area, file, false);
    }
}
