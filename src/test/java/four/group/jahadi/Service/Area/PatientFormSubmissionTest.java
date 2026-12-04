package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.*;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Utility.PairValue;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PatientFormSubmissionTest {
    private final ObjectId user = new ObjectId(), areaId = new ObjectId(), moduleId = new ObjectId();
    private final ObjectId subModuleId = new ObjectId(), patient = new ObjectId(), questionId = new ObjectId();
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final PatientServiceInArea service = new PatientServiceInArea(registrations, null, modules, null, trips, null, null, null);
    private final SimpleQuestion question = SimpleQuestion.builder().id(questionId).questionType(QuestionType.SIMPLE)
            .answerType(AnswerType.TEXT).required(true).build();
    private final SubModule subModule = SubModule.builder().id(subModuleId).questions(List.of(question)).build();
    private final Module module = Module.builder().subModules(List.of(subModule)).build();
    private final Area area = new Area();
    private final PatientReferral referral = PatientReferral.builder().moduleId(moduleId).recepted(true).build();
    private PatientsInArea registration;

    @BeforeEach
    void setUp() {
        area.setId(areaId);
        area.setOwnerId(new ObjectId());
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        area.setModules(List.of(ModuleInArea.builder().moduleId(moduleId).members(List.of(user)).build()));
        when(modules.findById(moduleId)).thenReturn(Optional.of(module));
        when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId, user, moduleId))
                .thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        registration = PatientsInArea.builder().areaId(areaId).patientId(patient).referrals(List.of(referral)).build();
        when(registrations.findByAreaIdAndPatientId(areaId, patient)).thenReturn(Optional.of(registration));
    }

    @Test
    void savesAnswersWithTheAuthenticatedDoctorAndGeneratedFormId() {
        PatientFormData data = answer(questionId, "synthetic answer");
        data.setDesc("not permitted");
        data.setReason("not permitted");
        data.setReport("not permitted");
        data.setTime("not permitted");
        data.setSampleInfoDesc("not permitted");
        submit(List.of(data));
        PatientForm form = savedForm();
        assertNotNull(form.getId());
        assertEquals(user, form.getDoctorId());
        assertEquals(subModuleId, form.getSubModuleId());
        PatientAnswer saved = form.getAnswers().get(0);
        assertEquals(questionId, saved.getQuestionId());
        assertEquals("synthetic answer", saved.getAnswer());
        assertNull(saved.getDesc());
        assertNull(saved.getReason());
        assertNull(saved.getReport());
        assertNull(saved.getTime());
        assertNull(saved.getSampleInfoDesc());
        verify(registrations).save(registration);
    }

    @Test
    void editingAnExistingSubModulePreservesItsIdentityDoctorAndOtherForms() {
        PatientForm existing = PatientForm.builder().subModuleId(subModuleId).doctorId(new ObjectId()).build();
        existing.createId();
        ObjectId existingId = existing.getId(), originalDoctor = existing.getDoctorId();
        PatientForm other = PatientForm.builder().subModuleId(new ObjectId()).answers(List.of()).build();
        referral.setForms(new ArrayList<>(List.of(existing, other)));
        submit(List.of(answer(questionId, "replacement")));
        assertEquals(2, referral.getForms().size());
        assertSame(existing, savedForm());
        assertEquals(existingId, existing.getId());
        assertEquals(originalDoctor, existing.getDoctorId());
        assertEquals("replacement", existing.getAnswers().get(0).getAnswer());
        assertSame(other, referral.getForms().get(1));
    }

    @Test
    void writesOnlyToTheLatestReferralForThisModule() {
        PatientReferral historical = PatientReferral.builder().moduleId(moduleId).forms(List.of()).build();
        PatientReferral unrelated = PatientReferral.builder().moduleId(new ObjectId()).forms(List.of()).build();
        registration.setReferrals(List.of(historical, referral, unrelated));
        submit(List.of(answer(questionId, "latest")));
        assertTrue(historical.getForms().isEmpty());
        assertTrue(unrelated.getForms().isEmpty());
        assertEquals("latest", savedForm().getAnswers().get(0).getAnswer());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "null", "empty", "unknown"})
    void invalidOrMissingRequiredAnswersNeverSave(String state) {
        List<PatientFormData> answers = state.equals("missing") ? List.of() : List.of(answer(
                state.equals("unknown") ? new ObjectId() : questionId, state.equals("null") ? null : ""));
        assertRejected(answers);
    }

    @Test
    void optionalBlankAnswersAreOmittedAndAllowedDescriptionsAreSaved() {
        SimpleQuestion optional = SimpleQuestion.builder().id(new ObjectId()).questionType(QuestionType.SIMPLE)
                .answerType(AnswerType.TEXT).build();
        subModule.setQuestions(List.of(question, optional));
        question.setCanWriteDesc(true);
        PatientFormData data = answer(questionId, "answer");
        data.setDesc("allowed note");
        submit(List.of(data, answer(optional.getId(), "")));
        assertEquals(1, savedForm().getAnswers().size());
        assertEquals("allowed note", savedForm().getAnswers().get(0).getDesc());
    }

    @ParameterizedTest
    @CsvSource({"TEXT,100", "LONG_TEXT,1000"})
    void textLimitsAcceptTheBoundaryAndRejectLongerAnswers(AnswerType type, int limit) {
        question.setAnswerType(type);
        submit(List.of(answer(questionId, "x".repeat(limit))));
        assertEquals(limit, savedForm().getAnswers().get(0).getAnswer().toString().length());
        clearInvocations(registrations);
        assertRejected(List.of(answer(questionId, "x".repeat(limit + 1))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"12", "0", "123456"})
    void numericQuestionsAcceptNumericStrings(String value) {
        question.setAnswerType(AnswerType.NUMBER);
        submit(List.of(answer(questionId, value)));
        assertEquals(value, savedForm().getAnswers().get(0).getAnswer());
    }

    @Test
    void numericQuestionsRejectNonNumbers() {
        question.setAnswerType(AnswerType.NUMBER);
        assertRejected(List.of(answer(questionId, "abc")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GROUP", "MULTI_ANSWER", "CHECK_LIST"})
    void nestedRequiredQuestionsCannotBeOmitted(String type) {
        Question parent;
        if (type.equals("GROUP")) parent = GroupQuestion.builder().id(new ObjectId()).questionType(QuestionType.GROUP)
                .questions(List.of(question)).build();
        else if (type.equals("MULTI_ANSWER")) parent = MultiAnswerQuestion.builder().id(new ObjectId()).questionType(QuestionType.MULTI_ANSWER)
                .questions(List.of(question)).build();
        else parent = CheckListGroupQuestion.builder().id(new ObjectId()).questionType(QuestionType.CHECK_LIST)
                .questions(List.of(question)).options(List.of(new PairValue("yes", "Yes"))).build();
        subModule.setQuestions(List.of(parent));
        assertRejected(List.of());
        submit(List.of(answer(questionId, type.equals("CHECK_LIST") ? "yes" : "value")));
        assertEquals(questionId, savedForm().getAnswers().get(0).getQuestionId());
    }

    @Test
    void checklistOptionsAreValidatedAndMarksAndEnabledMetadataAreStored() {
        HashMap<String, Integer> marks = new HashMap<>();
        marks.put("yes", 2);
        SimpleQuestion second = SimpleQuestion.builder().id(new ObjectId()).questionType(QuestionType.SIMPLE)
                .answerType(AnswerType.TEXT).build();
        CheckListGroupQuestion checklist = CheckListGroupQuestion.builder().id(new ObjectId()).questionType(QuestionType.CHECK_LIST)
                .questions(List.of(question, second)).options(List.of(new PairValue("yes", "Yes"), new PairValue("no", "No")))
                .markable(true).marks(marks).canWriteDesc(true).canWriteReason(true).canWriteReport(true)
                .canWriteTime(true).canWriteSampleInfoDesc(true).build();
        subModule.setQuestions(List.of(checklist));
        assertRejected(List.of(answer(questionId, "removed-option")));
        PatientFormData data = answer(questionId, "yes");
        data.setDesc("description"); data.setReason("reason"); data.setReport("report");
        data.setTime("time"); data.setSampleInfoDesc("sample");
        submit(List.of(data, answer(second.getId(), "yes")));
        assertEquals(4, savedForm().getMark().get(checklist.getId()));
        PatientAnswer saved = savedForm().getAnswers().get(0);
        assertEquals("description", saved.getDesc()); assertEquals("reason", saved.getReason());
        assertEquals("report", saved.getReport()); assertEquals("time", saved.getTime());
        assertEquals("sample", saved.getSampleInfoDesc());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void tablesValidateCellCountAndNumericValuesIncludingFixedFirstColumns(boolean fixedFirstColumn) {
        TableQuestion table = TableQuestion.builder().id(questionId).questionType(QuestionType.TABLE).required(true)
                .answerType(AnswerType.NUMBER).rowsCount(2).headers(fixedFirstColumn ? List.of("Label", "A", "B") : List.of("A", "B"))
                .firstColumn(fixedFirstColumn ? List.of("row 1", "row 2") : null).build();
        subModule.setQuestions(List.of(table));
        assertRejected(List.of(answer(questionId, "1__2__3")));
        assertRejected(List.of(answer(questionId, "1__bad__3__4")));
        submit(List.of(answer(questionId, "1__2__3__4")));
        assertEquals("1__2__3__4", savedForm().getAnswers().get(0).getAnswer());
    }

    @ParameterizedTest
    @ValueSource(strings = {"access", "membership", "ended", "registration", "referral", "module", "submodule"})
    void failedScopeLifecycleOrIdentityChecksNeverSave(String failure) {
        Class<? extends RuntimeException> expected = RuntimeException.class;
        switch (failure) {
            case "access":
                when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId, user, moduleId)).thenReturn(Optional.empty());
                expected = NotAccessException.class; break;
            case "membership": area.getModules().get(0).setMembers(List.of()); expected = NotAccessException.class; break;
            case "ended": area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
                expected = InvalidFieldsException.class; break;
            case "registration": when(registrations.findByAreaIdAndPatientId(areaId, patient)).thenReturn(Optional.empty());
                expected = InvalidIdException.class; break;
            case "referral": registration.setReferrals(List.of()); break;
            case "module": when(modules.findById(moduleId)).thenReturn(Optional.empty()); expected = InvalidIdException.class; break;
            default: module.setSubModules(List.of()); expected = InvalidIdException.class;
        }
        assertThrows(expected, () -> submit(List.of(answer(questionId, "valid"))));
        verify(registrations, never()).save(any());
        assertNull(referral.getForms());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "negative", "forbidden-question", "oversized", "extension"})
    void invalidUploadsAreRejectedBeforeAnyPersistence(String failure) {
        question.setAnswerType(AnswerType.UPLOAD);
        PatientFormData data = answer(questionId, null);
        data.setFileIndex(failure.equals("negative") ? -2 : 0);
        MockMultipartFile[] files = null;
        if (failure.equals("forbidden-question")) {
            question.setAnswerType(AnswerType.TEXT);
            data.setAnswer("valid text");
        }
        if (failure.equals("oversized")) files = new MockMultipartFile[]{new MockMultipartFile("files", "large.pdf", "application/pdf", new byte[5 * 1024 * 1024 + 1])};
        if (failure.equals("extension")) files = new MockMultipartFile[]{new MockMultipartFile("files", "payload.exe", "application/octet-stream", new byte[]{1})};
        MockMultipartFile[] uploads = files;
        assertThrows(RuntimeException.class, () -> service.setPatientForm(user, areaId, moduleId, subModuleId, patient, List.of(data), uploads, false));
        verify(registrations, never()).save(any());
        verify(trips, never()).save(any());
        if (failure.equals("oversized") || failure.equals("extension")) verifyNoInteractions(registrations, trips);
    }

    @Test
    void unauthorizedUploadIsRejectedBeforeOpeningOrWritingFileContents() throws Exception {
        when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId,user,moduleId)).thenReturn(Optional.empty());
        question.setAnswerType(AnswerType.UPLOAD);
        org.springframework.web.multipart.MultipartFile file=mock(org.springframework.web.multipart.MultipartFile.class);
        when(file.getOriginalFilename()).thenReturn("fixture.pdf");when(file.getSize()).thenReturn(10L);
        PatientFormData data=answer(questionId,null);data.setFileIndex(0);
        assertThrows(four.group.jahadi.Exception.NotAccessException.class,()->service.setPatientForm(user,areaId,moduleId,subModuleId,patient,List.of(data),new org.springframework.web.multipart.MultipartFile[]{file},false));
        verify(file,never()).getInputStream();verify(file,never()).getBytes();verify(file,never()).transferTo(any(java.io.File.class));
        verify(registrations,never()).save(any());
    }

    private PatientFormData answer(ObjectId id, Object value) {
        return new PatientFormData(id, value, null, null, null, null, null, null);
    }

    private void submit(List<PatientFormData> data) {
        service.setPatientForm(user, areaId, moduleId, subModuleId, patient, data, null, false);
    }

    private void assertRejected(List<PatientFormData> data) {
        RuntimeException error = assertThrows(RuntimeException.class, () -> submit(data));
        assertEquals(RuntimeException.class, error.getClass(), "Expected form validation, not an incidental implementation error");
        verify(registrations, never()).save(any());
    }

    private PatientForm savedForm() { return referral.getForms().get(0); }
}
