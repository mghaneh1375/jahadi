package four.group.jahadi.Service.dashboard;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.DTO.groupDashboard.PatientsAnswersDto;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.GroupQuestion;
import four.group.jahadi.Models.Question.MultiAnswerQuestion;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Repository.AdminPatientsReportRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.FilterableRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Utility.PairValue;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfSystemProperty(named = "patients.report.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PatientAnswerReportMongoTest {
    private MongoClient client;
    private MongoTemplate template;
    private GroupDashboardService groupService;
    private AdminPatientsDashboardService adminService;
    private final ObjectId moduleId = new ObjectId(), otherModuleId = new ObjectId(), groupId = new ObjectId(), otherGroupId = new ObjectId();
    private final ObjectId tripId = new ObjectId(), otherTripId = new ObjectId(), outsideTripId = new ObjectId();
    private final ObjectId areaId = new ObjectId(), secondAreaId = new ObjectId(), otherAreaId = new ObjectId(), outsideAreaId = new ObjectId();
    private final ObjectId choiceId = new ObjectId(), dropdownId = new ObjectId(), repeatedId = new ObjectId();

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("patients.report.mongoUri"));
        template = new MongoTemplate(client, "patient_answer_report_test_" + UUID.randomUUID().toString().replace("-", ""));
        MongoRepositoryFactory factory = new MongoRepositoryFactory(template);
        ModuleRepository modules = factory.getRepository(ModuleRepository.class, mock(FilterableRepository.class));
        PatientsInAreaRepository registrations = factory.getRepository(PatientsInAreaRepository.class, mock(FilterableRepository.class));
        groupService = new GroupDashboardService(null, registrations, null, null, modules, null, null);
        adminService = new AdminPatientsDashboardService(new AdminPatientsReportRepository(template), modules);
        Module module = Module.builder().name("Synthetic choices").subModules(List.of(SubModule.builder().questions(List.of(
                choice(choiceId, "عینک مطالعه", AnswerType.TICK),
                GroupQuestion.builder().questionType(QuestionType.GROUP).questions(List.of(choice(dropdownId, "R", AnswerType.SELECT))).build(),
                MultiAnswerQuestion.builder().questionType(QuestionType.MULTI_ANSWER).questions(List.of(choice(repeatedId, "وضعیت جلسه", AnswerType.TICK))).build()
        )).build())).build();
        module.setId(moduleId);
        modules.save(module);
        trip(tripId, groupId, areaId, secondAreaId);
        trip(otherTripId, groupId, otherAreaId);
        trip(outsideTripId, otherGroupId, outsideAreaId);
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
    void savedScalarArrayAndRepeatedSelectionsHaveTheSameCountsInBothDashboards() {
        Document registration = registration(areaId, referral(moduleId,
                answer(choiceId, "yes"), answer(choiceId, List.of("yes", "no")),
                answer(choiceId, 0), answer(choiceId, false), answer(choiceId, "removed-option"),
                answer(choiceId, null), answer(choiceId, Collections.emptyList()),
                answer(dropdownId, "no"), answer(repeatedId, "yes"), answer(repeatedId, "yes"),
                answer(new ObjectId(), "yes")),
                referral(otherModuleId, answer(choiceId, "yes")));
        // Stored forms in separate submodules also contribute; counting does not deduplicate the patient.
        registration.getList("referrals", Document.class).get(0).getList("forms", Document.class)
                .add(new Document("answers", List.of(answer(dropdownId, "yes"))));
        template.getCollection("patients_in_area").insertOne(registration);

        PatientsAnswersDto group = group(areaId, tripId, groupId);
        PatientsAnswersDto admin = adminService.answers(moduleId, areaId, tripId, null);
        for (PatientsAnswersDto report : List.of(group, admin)) {
            assertNotNull(report.getRefreshTime());
            assertEquals(3, report.getData().size());
            assertEquals(2, counter(report, "عینک مطالعه", "yes"));
            assertEquals(1, counter(report, "عینک مطالعه", "no"));
            assertEquals(1, counter(report, "عینک مطالعه", "0"));
            assertEquals(1, counter(report, "عینک مطالعه", "false"));
            assertEquals(1, counter(report, "R", "no"));
            assertEquals(1, counter(report, "R", "yes"));
            assertEquals(2, counter(report, "وضعیت جلسه", "yes"));
            assertEquals(0, counter(report, "وضعیت جلسه", "no"));
        }
    }

    @Test
    void groupAreaTripAndModuleFiltersRemainEffectiveWhileAdminCanAggregateAllGroups() {
        insert(areaId, 1);
        insert(secondAreaId, 2);
        insert(otherAreaId, 3);
        insert(outsideAreaId, 4);

        assertEquals(6, counter(group(null, null, groupId), "عینک مطالعه", "yes"));
        assertEquals(3, counter(group(null, tripId, groupId), "عینک مطالعه", "yes"));
        assertEquals(1, counter(group(areaId, null, groupId), "عینک مطالعه", "yes"));
        assertEquals(0, counter(group(otherAreaId, tripId, groupId), "عینک مطالعه", "yes"));
        assertEquals(0, counter(group(outsideAreaId, null, groupId), "عینک مطالعه", "yes"));
        assertEquals(4, counter(group(null, null, otherGroupId), "عینک مطالعه", "yes"));
        assertEquals(10, counter(adminService.answers(moduleId, null, null, null), "عینک مطالعه", "yes"));
        assertEquals(3, counter(adminService.answers(moduleId, null, tripId, null), "عینک مطالعه", "yes"));
        assertEquals(1, counter(adminService.answers(moduleId, areaId, tripId, null), "عینک مطالعه", "yes"));
        assertEquals(0, counter(adminService.answers(moduleId, otherAreaId, tripId, null), "عینک مطالعه", "yes"));
    }

    @Test
    void modulesWithNoSavedAnswersKeepAllConfiguredOptionsAtZero() {
        for (PatientsAnswersDto report : List.of(group(areaId, tripId, groupId), adminService.answers(moduleId, areaId, tripId, null))) {
            assertEquals(3, report.getData().size());
            assertNotNull(report.getRefreshTime());
            report.getData().forEach(question -> question.getOptionsDigest().forEach(option -> assertEquals(0, option.getCounter())));
        }
    }

    private PatientsAnswersDto group(ObjectId area, ObjectId trip, ObjectId group) {
        return groupService.getPatientsAnswers(moduleId, area, trip, group).getBody();
    }

    private SimpleQuestion choice(ObjectId id, String text, AnswerType type) {
        return SimpleQuestion.builder().id(id).questionType(QuestionType.SIMPLE).question(text).answerType(type)
                .options(List.of(new PairValue("yes", "بله"), new PairValue("no", "خیر"),
                        new PairValue(0, "صفر"), new PairValue(false, "گزینه خیر"))).build();
    }

    private void trip(ObjectId id, ObjectId group, ObjectId... areas) {
        template.getCollection("trip").insertOne(new Document("_id", id)
                .append("groups_with_access", List.of(new Document("group_id", group)))
                .append("areas", Arrays.stream(areas).map(area -> new Document("_id", area)).collect(java.util.stream.Collectors.toList())));
    }

    private void insert(ObjectId area, int count) {
        Document[] answers = new Document[count];
        Arrays.setAll(answers, index -> answer(choiceId, "yes"));
        template.getCollection("patients_in_area").insertOne(registration(area,
                referral(moduleId, answers), referral(otherModuleId, answer(choiceId, "yes"))));
    }

    private Document registration(ObjectId area, Document... referrals) {
        ObjectId patient = new ObjectId();
        template.getCollection("patient").insertOne(new Document("_id", patient).append("name", "Synthetic patient"));
        return new Document("_id", new ObjectId()).append("patient_id", patient).append("area_id", area).append("referrals", Arrays.asList(referrals));
    }

    private Document referral(ObjectId module, Document... answers) {
        return new Document("module_id", module).append("forms", new java.util.ArrayList<>(List.of(new Document("answers", Arrays.asList(answers)))));
    }

    private Document answer(ObjectId question, Object value) {
        return new Document("question_id", question).append("answer", value);
    }

    private int counter(PatientsAnswersDto report, String text, String key) {
        return report.getData().stream().filter(question -> text.equals(question.getText())).findFirst().orElseThrow()
                .getOptionsDigest().stream().filter(option -> key.equals(String.valueOf(option.getOption().getKey())))
                .findFirst().orElseThrow().getCounter();
    }
}
