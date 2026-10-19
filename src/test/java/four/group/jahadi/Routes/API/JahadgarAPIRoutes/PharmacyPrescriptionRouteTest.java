package four.group.jahadi.Routes.API.JahadgarAPIRoutes;

import four.group.jahadi.DTO.Area.AdviceDrugData;
import four.group.jahadi.Service.Area.DrugServiceInArea;
import four.group.jahadi.Service.DrugService;
import four.group.jahadi.Service.JahadgarDrugService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import javax.servlet.http.HttpServletRequest;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PharmacyPrescriptionRouteTest {
    private final ObjectId user = new ObjectId(), patient = new ObjectId(), stock = new ObjectId();
    private final DrugServiceInArea service = mock(DrugServiceInArea.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new JahadgarDrugAPIRoutes(
                mock(JahadgarDrugService.class), service, mock(DrugService.class)) {
            @Override protected ObjectId getId(HttpServletRequest request) { return user; }
        }).build();
    }

    @Test
    void newRouteUsesAuthenticatedUserAndDoctorRouteRemainsAvailable() throws Exception {
        mvc.perform(post("/api/jahadgar/drug/advice/" + patient + "/" + stock)
                .contentType(MediaType.APPLICATION_JSON).content(body("3"))).andExpect(status().isOk());
        ArgumentCaptor<AdviceDrugData> data = ArgumentCaptor.forClass(AdviceDrugData.class);
        verify(service).adviceByPharmacy(eq(user), eq(patient), eq(stock), data.capture());
        assertEquals(3, data.getValue().getAmount());
        ObjectId module = new ObjectId();
        mvc.perform(post("/api/jahadgar/drug/advice/" + patient + "/" + module + "/" + stock)
                .contentType(MediaType.APPLICATION_JSON).content(body("2"))).andExpect(status().isOk());
        verify(service).advice(eq(user), eq(patient), eq(module), eq(stock), any());
    }

    @Test
    void invalidQuantitiesAndMissingUsageInstructionsAreRejected() throws Exception {
        for (String amount : new String[]{"0", "-1", "1000001", "null"}) {
            mvc.perform(post("/api/jahadgar/drug/advice/" + patient + "/" + stock)
                    .contentType(MediaType.APPLICATION_JSON).content(body(amount))).andExpect(status().isBadRequest());
        }
        mvc.perform(post("/api/jahadgar/drug/advice/" + patient + "/" + stock)
                .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1}")).andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    private String body(String amount) {
        return "{\"amount\":" + amount + ",\"amountOfUse\":\"ONE_TAB\",\"howToUse\":\"WITH_FOOD\",\"useTime\":\"ONCE_A_DAY\"}";
    }
}
