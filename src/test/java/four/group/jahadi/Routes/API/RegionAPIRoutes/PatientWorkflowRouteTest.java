package four.group.jahadi.Routes.API.RegionAPIRoutes;

import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.Enums.Access;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Service.Area.PatientServiceInArea;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PatientWorkflowRouteTest {
    private final ObjectId user = new ObjectId(), group = new ObjectId(), area = new ObjectId();
    private final ObjectId module = new ObjectId(), subModule = new ObjectId(), patient = new ObjectId(), question = new ObjectId();
    private final PatientServiceInArea service = mock(PatientServiceInArea.class);
    private MockMvc mvc;
    private TokenInfo identity;

    @BeforeEach
    void setUp() {
        identity = TokenInfo.builder().userId(user).groupId(group).accesses(List.of(Access.JAHADI)).build();
        RegionPatientAPIRoutes controller = new RegionPatientAPIRoutes() {
            @Override protected ObjectId getId(HttpServletRequest request) { return user; }
            @Override protected TokenInfo getFullTokenInfo(HttpServletRequest request) { return identity; }
        };
        ReflectionTestUtils.setField(controller, "patientServiceInArea", service);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new four.group.jahadi.Routes.API.ExceptionHandler()).build();
    }

    @Test
    void patientEditAcceptsNoAgeTypeAndReturnsTheSavedServerClassification() throws Exception {
        four.group.jahadi.Models.Patient saved = four.group.jahadi.Models.Patient.builder()
                .name("Synthetic patient").ageType(four.group.jahadi.Enums.AgeType.ADULT).build();
        when(service.updatePatient(eq(patient), eq(user), eq(area), any())).thenReturn(saved);
        String body = "{\"name\":\"Synthetic patient\",\"fatherName\":\"Synthetic parent\",\"sex\":\"FEMALE\","
                + "\"birthDate\":946684800000,\"phone\":\"09120000000\",\"identifier\":\"1234567890\","
                + "\"identifierType\":\"NATIONAL_CODE\",\"insurance\":\"NONE\"}";
        mvc.perform(put("/api/region/patient/updatePatient/" + patient + "/" + area)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ageType").value("ADULT"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void receptionBindsTheAuthenticatedUserAreaModulePatientAndRequestedStatus(boolean received) throws Exception {
        mvc.perform(put(receptionPath()).param("isRecepted", Boolean.toString(received))).andExpect(status().isOk());
        verify(service).setReceptionStatusOfPatient(user, area, module, patient, received);
    }

    @Test
    void missingStatusAndMalformedIdsUseTheExistingValidationResponse() throws Exception {
        mvc.perform(put(receptionPath())).andExpect(status().isNotAcceptable()).andExpect(jsonPath("$.status").value("nok"));
        mvc.perform(put("/api/region/patient/setReceptionStatusOfPatient/invalid/" + module + "/" + patient)
                .param("isRecepted", "true")).andExpect(status().isNotAcceptable());
        verifyNoInteractions(service);
    }

    @Test
    void receptionPreservesForbiddenAndMissingRegistrationResponses() throws Exception {
        doThrow(new NotAccessException()).when(service).setReceptionStatusOfPatient(user, area, module, patient, true);
        mvc.perform(put(receptionPath()).param("isRecepted", "true")).andExpect(status().isForbidden());
        doThrow(new InvalidIdException()).when(service).setReceptionStatusOfPatient(user, area, module, patient, true);
        mvc.perform(put(receptionPath()).param("isRecepted", "true")).andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @SuppressWarnings("unchecked")
    void multipartFormsBindAnswersFilesAndTheCorrectUserOrGroupIdentity(boolean groupMode) throws Exception {
        if (groupMode) identity.setAccesses(List.of(Access.GROUP));
        MockMultipartFile file = new MockMultipartFile("files", "synthetic.pdf", "application/pdf", new byte[]{1, 2, 3});
        String forms = "[{\"questionId\":\"" + question + "\",\"answer\":\"synthetic answer\",\"fileIndex\":0}]";
        mvc.perform(formRequest().file(file).param("forms", forms)).andExpect(status().isOk());
        ArgumentCaptor<List<PatientFormData>> data = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<MultipartFile[]> files = ArgumentCaptor.forClass(MultipartFile[].class);
        verify(service).setPatientForm(eq(groupMode ? group : user), eq(area), eq(module), eq(subModule), eq(patient),
                data.capture(), files.capture(), eq(groupMode));
        assertEquals(1, data.getValue().size());
        assertEquals(question, data.getValue().get(0).getQuestionId());
        assertEquals("synthetic answer", data.getValue().get(0).getAnswer());
        assertEquals(0, data.getValue().get(0).getFileIndex());
        assertEquals(1, files.getValue().length);
        assertArrayEquals(new byte[]{1, 2, 3}, files.getValue()[0].getBytes());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "invalid-json", "{}", "[{\"questionId\":\"invalid\"}]"})
    void emptyOrMalformedFormPayloadsNeverReachTheService(String forms) throws Exception {
        mvc.perform(formRequest().param("forms", forms)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("nok"));
        verifyNoInteractions(service);
    }

    @Test
    @SuppressWarnings("unchecked")
    void nativeRetentionFlagsBindWithoutChangingLegacyFields() throws Exception {
        String forms="[{\"questionId\":\""+question+"\",\"retainExistingFile\":true,\"existingFileToken\":\"scoped-token\"}]";
        mvc.perform(formRequest().param("forms",forms)).andExpect(status().isOk());
        ArgumentCaptor<List<PatientFormData>> data=ArgumentCaptor.forClass(List.class);
        verify(service).setPatientForm(eq(user),eq(area),eq(module),eq(subModule),eq(patient),data.capture(),any(),eq(false));
        assertTrue(data.getValue().get(0).isRetainExistingFile());assertEquals("scoped-token",data.getValue().get(0).getExistingFileToken());
    }

    @Test
    @SuppressWarnings("unchecked")
    void nativeMultipartScalarFormsPartBindsWithoutPuttingAnswersInTheUrl() throws Exception {
        String forms="[{\"questionId\":\""+question+"\",\"answer\":\"multipart-body-answer\"}]";
        mvc.perform(formRequest().part(new org.springframework.mock.web.MockPart("forms",forms.getBytes(java.nio.charset.StandardCharsets.UTF_8))))
            .andExpect(status().isOk());
        ArgumentCaptor<List<PatientFormData>> data=ArgumentCaptor.forClass(List.class);
        verify(service).setPatientForm(eq(user),eq(area),eq(module),eq(subModule),eq(patient),data.capture(),any(),eq(false));
        assertEquals("multipart-body-answer",data.getValue().get(0).getAnswer());
    }

    private String receptionPath() {
        return "/api/region/patient/setReceptionStatusOfPatient/" + area + "/" + module + "/" + patient;
    }

    private MockMultipartHttpServletRequestBuilder formRequest() {
        MockMultipartHttpServletRequestBuilder builder = multipart("/api/region/patient/setPatientForm/" + area + "/" + module + "/" + subModule + "/" + patient);
        builder.with(request -> { request.setMethod("PUT"); return request; });
        return builder;
    }
}
