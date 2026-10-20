package four.group.jahadi.Service.Area;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.FilterableRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;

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
}
