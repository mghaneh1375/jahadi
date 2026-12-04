package four.group.jahadi.Service.Area;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Enums.Insurance;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.Question.Question;
import four.group.jahadi.Models.Question.CheckListGroupQuestion;
import four.group.jahadi.Models.Question.MultiAnswerQuestion;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.FilterableRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Service.ExcelService;
import four.group.jahadi.Service.GroupReportService;
import four.group.jahadi.Utility.PairValue;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfSystemProperty(named = "backend.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PatientWorkflowMongoTest {
    private MongoClient client;
    private MongoTemplate template;
    private TripRepository trips;
    private PatientsInAreaRepository registrations;
    private PatientServiceInArea service;
    private final ObjectId owner = new ObjectId(), doctor = new ObjectId(), secretary = new ObjectId(), regularMember = new ObjectId();
    private final ObjectId areaId = new ObjectId(), otherAreaId = new ObjectId(), patientId = new ObjectId();
    private final ObjectId moduleId = new ObjectId(), subModuleId = new ObjectId(), questionId = new ObjectId();
    private Area area, otherArea;
    private Trip trip;

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("backend.mongoUri"));
        SimpleMongoClientDatabaseFactory factory = new SimpleMongoClientDatabaseFactory(client,
                "patient_workflow_test_" + UUID.randomUUID().toString().replace("-", ""));
        MappingMongoConverter converter = new MappingMongoConverter(factory, new MongoMappingContext());
        converter.setCustomConversions(new MongoConfig().customConversions());
        converter.afterPropertiesSet();
        template = new MongoTemplate(factory, converter);
        MongoRepositoryFactory repositories = new MongoRepositoryFactory(template);
        trips = repositories.getRepository(TripRepository.class, mock(FilterableRepository.class));
        registrations = repositories.getRepository(PatientsInAreaRepository.class, mock(FilterableRepository.class));
        ModuleRepository modules = repositories.getRepository(ModuleRepository.class, mock(FilterableRepository.class));
        PatientRepository patients = repositories.getRepository(PatientRepository.class, mock(FilterableRepository.class));
        service = new PatientServiceInArea(registrations, null, modules, patients, trips, null, null, null);

        area = area(areaId);
        area.setOwnerId(owner);
        area.setMembers(List.of(doctor, secretary, regularMember));
        area.setModules(List.of(ModuleInArea.builder().id(new ObjectId()).moduleId(moduleId)
                .members(List.of(doctor)).secretaries(List.of(secretary)).build()));
        otherArea = area(otherAreaId);
        otherArea.setOwnerId(new ObjectId());
        trip = Trip.builder().areas(List.of(area, otherArea)).build();
        trips.save(trip);

        Module module = Module.builder().name("Synthetic module").subModules(List.of(SubModule.builder().id(subModuleId)
                .questions(List.of(SimpleQuestion.builder().id(questionId).questionType(QuestionType.SIMPLE)
                        .answerType(AnswerType.TEXT).required(true).build())).build())).build();
        module.setId(moduleId);
        modules.save(module);
        Patient patient = Patient.builder().name("Synthetic patient").ageType(AgeType.ADULT).build();
        patient.setId(patientId);
        patients.save(patient);
        registrations.save(PatientsInArea.builder().areaId(areaId).patientId(patientId)
                .referrals(List.of(PatientReferral.builder().moduleId(moduleId).recepted(false).build())).build());
        registrations.save(PatientsInArea.builder().areaId(otherAreaId).patientId(patientId)
                .referrals(List.of(PatientReferral.builder().moduleId(moduleId).recepted(false).build())).build());
    }

    @AfterEach
    void tearDown() {
        try {
            if (template != null) template.getDb().drop();
        } finally {
            if (client != null) client.close();
        }
    }

    @Test
    void receptionAndFormSubmissionPersistMappedFieldsWithoutChangingAnotherRegistration() {
        service.setReceptionStatusOfPatient(doctor, areaId, moduleId, patientId, true);
        submit(doctor);
        PatientsInArea stored = registration(areaId);
        PatientReferral referral = stored.getReferrals().get(0);
        assertTrue(referral.isRecepted());
        assertNotNull(referral.getReceptedAt());
        PatientForm form = referral.getForms().get(0);
        assertNotNull(form.getId());
        assertEquals(doctor, form.getDoctorId());
        assertEquals(subModuleId, form.getSubModuleId());
        assertEquals(questionId, form.getAnswers().get(0).getQuestionId());
        assertEquals("synthetic answer", form.getAnswers().get(0).getAnswer());
        assertFalse(registration(otherAreaId).getReferrals().get(0).isRecepted());
        assertNull(registration(otherAreaId).getReferrals().get(0).getForms());

        Document raw = template.getCollection("patients_in_area").find(new Document("area_id", areaId).append("patient_id", patientId)).first();
        assertNotNull(raw);
        Document rawReferral = raw.getList("referrals", Document.class).get(0);
        assertEquals(moduleId, rawReferral.getObjectId("module_id"));
        assertNotNull(rawReferral.getDate("recepted_at"));
        Document rawForm = rawReferral.getList("forms", Document.class).get(0);
        assertEquals(doctor, rawForm.getObjectId("doctor_id"));
        assertEquals(subModuleId, rawForm.getObjectId("sub_module_id"));
        assertEquals(questionId, rawForm.getList("answers", Document.class).get(0).getObjectId("question_id"));
    }

    @Test
    void secretaryCanReceivePatientsButCannotSubmitDoctorForms() {
        service.setReceptionStatusOfPatient(secretary, areaId, moduleId, patientId, true);
        assertTrue(registration(areaId).getReferrals().get(0).isRecepted());
        assertThrows(NotAccessException.class, () -> submit(secretary));
        assertNull(registration(areaId).getReferrals().get(0).getForms());
    }

    @Test
    void areaOwnerCanReceivePatientsAndSubmitFormsWithoutModuleMembership() {
        service.setReceptionStatusOfPatient(owner, areaId, moduleId, patientId, true);
        submit(owner);
        assertEquals(owner, registration(areaId).getReferrals().get(0).getForms().get(0).getDoctorId());
    }

    @Test
    void ordinaryAreaMembersHaveNoModuleReceptionOrDoctorAccess() {
        assertThrows(NotAccessException.class, () -> service.setReceptionStatusOfPatient(regularMember, areaId, moduleId, patientId, true));
        assertThrows(NotAccessException.class, () -> submit(regularMember));
        assertFalse(registration(areaId).getReferrals().get(0).isRecepted());
        assertNull(registration(areaId).getReferrals().get(0).getForms());
    }

    @Test
    void membershipInAnotherEmbeddedAreaDoesNotSatisfyTheRequestedAreasQuery() {
        area.setMembers(List.of());
        otherArea.setMembers(List.of(doctor));
        trips.save(trip);
        assertThrows(NotAccessException.class, () -> service.setReceptionStatusOfPatient(doctor, areaId, moduleId, patientId, true));
        assertThrows(NotAccessException.class, () -> submit(doctor));
        assertFalse(registration(areaId).getReferrals().get(0).isRecepted());
    }

    @Test
    void moduleAssignmentsInAnotherEmbeddedAreaDoNotGrantAccess() {
        otherArea.setModules(area.getModules());
        area.setModules(List.of());
        trips.save(trip);
        assertThrows(NotAccessException.class, () -> service.setReceptionStatusOfPatient(doctor, areaId, moduleId, patientId, true));
        assertThrows(NotAccessException.class, () -> submit(doctor));
        assertNull(registration(areaId).getReferrals().get(0).getForms());
    }

    @Test
    void existingRegistrationRemainsIdempotentWithRealRepositoryQueries() {
        PatientsInArea original = registration(areaId);
        original.setTrained(true);
        registrations.save(original);
        PatientJoinArea first = service.addPatientToRegion(owner, areaId, patientId).getBody();
        PatientJoinArea second = service.addPatientToRegion(owner, areaId, patientId).getBody();
        assertEquals(original.getId(), first.getId());
        assertEquals(first.getId(), second.getId());
        assertTrue(second.getTrained());
        assertEquals(2, registrations.count());
    }

    @Test
    void endedActivityCannotChangeReceptionOrAnswers() {
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
        trips.save(trip);
        assertThrows(InvalidFieldsException.class, () -> service.setReceptionStatusOfPatient(doctor, areaId, moduleId, patientId, true));
        assertThrows(InvalidFieldsException.class, () -> submit(doctor));
        assertFalse(registration(areaId).getReferrals().get(0).isRecepted());
        assertNull(registration(areaId).getReferrals().get(0).getForms());
    }

    @Test
    void laboratoryWorkbookUsesPersistedRequestMetadataAndExcludesAnotherAreasRequests() throws Exception {
        LocalDateTime requestedAt = LocalDateTime.of(2026, 3, 21, 10, 30);
        Patient patient = template.findById(patientId, Patient.class);
        patient.setBirthDate(LocalDateTime.of(2000, 1, 1, 0, 0));
        patient.setSex(Sex.FEMALE);
        template.save(patient);
        area.getModules().get(0).setModuleName("Synthetic module");
        trips.save(trip);
        Module module = template.findById(moduleId, Module.class);
        module.setSubModules(List.of());
        template.save(module);
        User user = new User();
        user.setId(doctor);
        user.setName("Synthetic doctor");
        template.save(user);

        for (ObjectId selectedAreaId : List.of(areaId, otherAreaId)) {
            PatientsInArea record = registration(selectedAreaId);
            ReflectionTestUtils.setField(record, "createdAt", requestedAt.minusDays(1));
            PatientExperiment request = PatientExperiment.builder().doctorId(doctor).experiment(Experiment.CBC)
                    .description(selectedAreaId.equals(areaId) ? "SELECTED_AREA_REQUEST" : "OTHER_AREA_REQUEST").build();
            ReflectionTestUtils.setField(request, "createdAt", requestedAt);
            record.getReferrals().get(0).setExperiments(List.of(request));
            registrations.save(record);
        }

        MongoRepositoryFactory repositories = new MongoRepositoryFactory(template);
        ReportServiceInArea reports = new ReportServiceInArea(trips,
                repositories.getRepository(ModuleRepository.class, mock(FilterableRepository.class)),
                repositories.getRepository(UserRepository.class, mock(FilterableRepository.class)),
                registrations, mock(PatientsDrugRepository.class), new ExcelService(),
                repositories.getRepository(PatientRepository.class, mock(FilterableRepository.class)),
                mock(GroupReportService.class));
        MockHttpServletResponse response = new MockHttpServletResponse();
        reports.getAreaReport(null, false, null, areaId, null, response);
        assertEquals(200, response.getStatus());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet("درخواست‌های آزمایشگاه");
            assertNotNull(sheet);
            assertEquals(2, sheet.getPhysicalNumberOfRows());
            assertEquals("CBC", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("Synthetic module", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("Synthetic doctor", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals("1405/1/1 - 10:30", sheet.getRow(1).getCell(7).getStringCellValue());
            assertEquals("SELECTED_AREA_REQUEST", sheet.getRow(1).getCell(8).getStringCellValue());
        }
        assertEquals("OTHER_AREA_REQUEST", registration(otherAreaId).getReferrals().get(0)
                .getExperiments().get(0).getDescription());
    }

    @Test
    void exportsAllPersistedMultiAnswerOccurrencesWithTranslatedOptions() throws Exception {
        ObjectId statusId = new ObjectId();
        SimpleQuestion action = SimpleQuestion.builder().id(questionId).questionType(QuestionType.SIMPLE)
                .question("نام اقدام").answerType(AnswerType.TEXT).required(true).build();
        SimpleQuestion status = SimpleQuestion.builder().id(statusId).questionType(QuestionType.SIMPLE)
                .question("وضعیت").answerType(AnswerType.TICK)
                .options(List.of(new PairValue("DONE", "انجام شده"), new PairValue("NOT_DONE", "انجام نشده"))).build();
        Module module = template.findById(moduleId, Module.class);
        module.getSubModules().get(0).setName("اقدامات");
        module.getSubModules().get(0).setQuestions(List.of(MultiAnswerQuestion.builder().id(new ObjectId())
                .questionType(QuestionType.MULTI_ANSWER).sectionTitle("").questions(List.of(action, status)).build()));
        template.save(module);
        area.getModules().get(0).setModuleName(module.getName());
        trips.save(trip);
        Patient patient = template.findById(patientId, Patient.class);
        patient.setBirthDate(LocalDateTime.of(2000, 1, 1, 0, 0));
        patient.setSex(Sex.FEMALE);
        patient.setInsurance(Insurance.NONE);
        template.save(patient);
        PatientsInArea record = registration(areaId);
        ReflectionTestUtils.setField(record, "createdAt", LocalDateTime.of(2026, 3, 21, 10, 30));
        registrations.save(record);
        User user = new User();
        user.setId(doctor);
        user.setName("Synthetic doctor");
        template.save(user);

        service.setPatientForm(doctor, areaId, moduleId, subModuleId, patientId, List.of(
                new PatientFormData(questionId, "First action", null, null, null, null, null, null),
                new PatientFormData(statusId, "DONE", null, null, null, null, null, null),
                new PatientFormData(questionId, "Second action", null, null, null, null, null, null),
                new PatientFormData(statusId, "NOT_DONE", null, null, null, null, null, null)), null, false);
        assertEquals(4, registration(areaId).getReferrals().get(0).getForms().get(0).getAnswers().size());

        MongoRepositoryFactory repositories = new MongoRepositoryFactory(template);
        ReportServiceInArea reports = new ReportServiceInArea(trips,
                repositories.getRepository(ModuleRepository.class, mock(FilterableRepository.class)),
                repositories.getRepository(UserRepository.class, mock(FilterableRepository.class)),
                registrations, mock(PatientsDrugRepository.class), new ExcelService(),
                repositories.getRepository(PatientRepository.class, mock(FilterableRepository.class)),
                mock(GroupReportService.class));
        MockHttpServletResponse response = new MockHttpServletResponse();
        reports.getAreaReport(null, false, null, areaId, null, response);
        assertEquals(200, response.getStatus());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            Sheet sheet = workbook.getSheet(module.getName());
            assertEquals("نام اقدام", sheet.getRow(1).getCell(11).getStringCellValue());
            assertEquals("وضعیت", sheet.getRow(1).getCell(12).getStringCellValue());
            assertEquals("1) First action\n2) Second action", sheet.getRow(2).getCell(11).getStringCellValue());
            assertEquals("1) انجام شده\n2) انجام نشده", sheet.getRow(2).getCell(12).getStringCellValue());
            assertEquals("Synthetic doctor", sheet.getRow(2).getCell(9).getStringCellValue());
            assertNotNull(workbook.getSheet("درخواست‌های آزمایشگاه"));
        }
        assertNull(registration(otherAreaId).getReferrals().get(0).getForms());
    }

    private void submit(ObjectId user) {
        service.setPatientForm(user, areaId, moduleId, subModuleId, patientId,
                List.of(new PatientFormData(questionId, "synthetic answer", null, null, null, null, null, null)), null, false);
    }

    private PatientsInArea registration(ObjectId id) {
        return registrations.findByAreaIdAndPatientId(id, patientId).orElseThrow();
    }

    private Area area(ObjectId id) {
        Area value = new Area();
        value.setId(id); value.setName("Synthetic area"); value.setFinished(true);
        value.setStartAt(LocalDateTime.now().minusDays(1)); value.setEndAt(LocalDateTime.now().plusDays(1));
        value.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        return value;
    }

    private void existingUpload(boolean required, boolean supplemental) {
        Module module=template.findById(moduleId,Module.class);
        Question question=supplemental
            ? CheckListGroupQuestion.builder().id(new ObjectId()).questionType(QuestionType.CHECK_LIST)
                .options(List.of(new four.group.jahadi.Utility.PairValue("yes","Yes")))
                .canUploadFile(true).questions(List.of(SimpleQuestion.builder().id(questionId)
                    .questionType(QuestionType.SIMPLE).answerType(AnswerType.TICK).required(required).build())).build()
            : SimpleQuestion.builder().id(questionId).questionType(QuestionType.SIMPLE)
                .answerType(AnswerType.UPLOAD).required(required).build();
        module.getSubModules().get(0).setQuestions(List.of(question));template.save(module);
        var registration=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow();
        var answer=PatientAnswer.builder().questionId(questionId).answer(supplemental?"yes":null)
            .uploadedFile(supplemental?null:"synthetic-original.pdf")
            .additionalUploadedFile(supplemental?"synthetic-additional.pdf":null).build();
        var form=(PatientForm)PatientForm.builder().subModuleId(subModuleId).doctorId(doctor)
            .answers(List.of(answer)).build().createId();
        registration.getReferrals().get(0).setForms(List.of(form));registrations.save(registration);
    }

    @Test void nativeFormCanRetainExistingRequiredUploadWithoutAcceptingAClientFilename() {
        existingUpload(true,false);
        PatientFormData data=new PatientFormData(questionId,null,null,null,null,null,null,null);
        data.setRetainExistingFile(true);
        service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(data),null,false);
        var saved=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow()
            .getReferrals().get(0).getForms().get(0).getAnswers();
        assertEquals("synthetic-original.pdf",saved.get(0).getUploadedFile());
    }

    @Test void nativeRetentionFlagDoesNotInventAMissingRequiredFile() {
        existingUpload(true,false);
        var registration=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow();
        registration.getReferrals().get(0).setForms(List.of());registrations.save(registration);
        PatientFormData data=new PatientFormData(questionId,null,null,null,null,null,null,null);data.setRetainExistingFile(true);
        assertThrows(RuntimeException.class,()->service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(data),null,false));
    }

    @Test void nativeFormRetainsSupplementalUploadButLegacyOmissionStillClearsIt() {
        existingUpload(false,true);
        PatientFormData data=new PatientFormData(questionId,"yes",null,null,null,null,null,null);data.setRetainExistingFile(true);
        service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(data),null,false);
        var registration=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow();
        assertEquals("synthetic-additional.pdf",registration.getReferrals().get(0).getForms().get(0).getAnswers().get(0).getAdditionalUploadedFile());
        data.setRetainExistingFile(false);service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(data),null,false);
        assertNull(registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow().getReferrals().get(0).getForms().get(0).getAnswers().get(0).getAdditionalUploadedFile());
    }

    @Test void repeatedFileRetentionUsesEachStoredAnswerToken() {
        existingUpload(true,false);
        Module module=template.findById(moduleId,Module.class);
        var child=module.getSubModules().get(0).getQuestions().get(0);
        module.getSubModules().get(0).setQuestions(List.of(MultiAnswerQuestion.builder()
            .id(new ObjectId()).questionType(QuestionType.MULTI_ANSWER).questions(List.of(child)).build()));template.save(module);
        var registration=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow();
        PatientAnswer first=registration.getReferrals().get(0).getForms().get(0).getAnswers().get(0);
        PatientAnswer second=PatientAnswer.builder().questionId(questionId).uploadedFile("synthetic-second.pdf").build();
        registration.getReferrals().get(0).getForms().get(0).setAnswers(List.of(first,second));registrations.save(registration);
        PatientFormData a=new PatientFormData(questionId,null,null,null,null,null,null,null);a.setRetainExistingFile(true);a.setExistingFileToken(first.getExistingFileToken());
        PatientFormData b=new PatientFormData(questionId,null,null,null,null,null,null,null);b.setRetainExistingFile(true);b.setExistingFileToken(second.getExistingFileToken());
        service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(a,b),null,false);
        var answers=registrations.findByAreaIdAndPatientId(areaId,patientId).orElseThrow().getReferrals().get(0).getForms().get(0).getAnswers();
        assertEquals("synthetic-original.pdf",answers.get(0).getUploadedFile());assertEquals("synthetic-second.pdf",answers.get(1).getUploadedFile());
        a.setExistingFileToken("foreign-file-token");
        assertThrows(RuntimeException.class,()->service.setPatientForm(doctor,areaId,moduleId,subModuleId,patientId,List.of(a),null,false));
    }
}
