package four.group.jahadi.Routes.API.GroupAPIRoutes;

import four.group.jahadi.DTO.Patient.GroupPatientFilter;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Service.Area.PatientServiceInArea;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.servlet.http.HttpServletRequest;
import java.util.HashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GroupPatientAPIRoutesTest {
    private final ObjectId group = new ObjectId();
    private PatientServiceInArea service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(PatientServiceInArea.class);
        when(service.getGroupPatients(any(), any(), anyInt(), anyInt(), anyBoolean())).thenReturn(ResponseEntity.ok(new HashMap<>()));
        GroupPatientAPIRoutes routes = new GroupPatientAPIRoutes(service) {
            @Override protected ObjectId getGroup(HttpServletRequest request) { return group; }
        };
        mvc = MockMvcBuilders.standaloneSetup(routes).build();
    }

    @Test
    void bindsAllSixFiltersAndDefaultsTotalCountToTrue() throws Exception {
        ObjectId area = new ObjectId();
        mvc.perform(get("/api/group/patient/list").param("pageIndex", "1").param("pageSize", "20")
                .param("city", "تهران").param("ageType", "ADULT").param("sex", "FEMALE")
                .param("areaId", area.toString()).param("name", "احمد").param("identifier", "TEST-123"))
                .andExpect(status().isOk());
        ArgumentCaptor<GroupPatientFilter> filter = ArgumentCaptor.forClass(GroupPatientFilter.class);
        verify(service).getGroupPatients(eq(group), filter.capture(), eq(1), eq(20), eq(true));
        assertEquals(area, filter.getValue().getAreaId());
        assertEquals("تهران", filter.getValue().getCity());
        assertEquals(AgeType.ADULT, filter.getValue().getAgeType());
        assertEquals(Sex.FEMALE, filter.getValue().getSex());
        assertEquals("احمد", filter.getValue().getName());
        assertEquals("TEST-123", filter.getValue().getIdentifier());
    }

    @Test
    void retainsLegacyAreaParameterSupport() throws Exception {
        ObjectId area = new ObjectId();
        mvc.perform(get("/api/group/patient/list").param("pageIndex", "0").param("pageSize", "10")
                .param("areaid", area.toString()).param("needTotalElements", "false")).andExpect(status().isOk());
        ArgumentCaptor<GroupPatientFilter> filter = ArgumentCaptor.forClass(GroupPatientFilter.class);
        verify(service).getGroupPatients(eq(group), filter.capture(), eq(0), eq(10), eq(false));
        assertEquals(area, filter.getValue().getAreaId());
    }

    @Test
    void invalidAgeAndGenderValuesAreRejected() throws Exception {
        mvc.perform(get("/api/group/patient/list").param("pageIndex", "0").param("pageSize", "10")
                .param("ageType", "UNKNOWN")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/group/patient/list").param("pageIndex", "0").param("pageSize", "10")
                .param("sex", "UNKNOWN")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }
}
