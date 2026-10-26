package four.group.jahadi.Repository;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "patients.report.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class AdminPatientsReportRepositoryTest {
    private MongoClient client;
    private MongoTemplate template;
    private AdminPatientsReportRepository repository;
    private final ObjectId trip = new ObjectId();
    private final ObjectId otherTrip = new ObjectId();
    private final ObjectId group = new ObjectId();
    private final ObjectId otherGroup = new ObjectId();
    private final ObjectId area = new ObjectId();
    private final ObjectId otherArea = new ObjectId();
    private final ObjectId module = new ObjectId();
    private final ObjectId otherModule = new ObjectId();
    private final ObjectId question = new ObjectId();

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("patients.report.mongoUri"));
        template = new MongoTemplate(client, "admin_patients_test_" + UUID.randomUUID().toString().replace("-", ""));
        repository = new AdminPatientsReportRepository(template);
        insertTrip(trip, area, group, "اردو_اول");
        insertTrip(otherTrip, otherArea, otherGroup, "اردو_دوم");
    }

    @AfterEach
    void tearDown() {
        if (template != null) template.getDb().drop();
        if (client != null) client.close();
    }

    @Test
    void globalTotalsIncludeAllPatientIdentitiesOnceWithOrWithoutReferralsOrRegistrations() {
        ObjectId male = patient("MALE", "ADULT");
        ObjectId female = patient("FEMALE", "CHILD");
        patient(null, null);
        register(male, area, referral(module));
        register(male, otherArea, referral(module));
        register(female, area);
        PatientStats stats = repository.statistics(null, null, null, null);
        assertEquals(3L, stats.getTotal());
        assertEquals(1L, stats.getMale());
        assertEquals(1L, stats.getFemale());
        assertEquals(1L, stats.getChild());
        assertEquals(1L, stats.getAdult());
    }

    @Test
    void filtersApplyBeforePatientDeduplicationAndCombineAreaTripAndModule() {
        ObjectId shared = patient("MALE", "ADULT");
        ObjectId screeningOnly = patient("FEMALE", "CHILD");
        ObjectId outside = patient("FEMALE", "ADULT");
        register(shared, area, referral(module), referral(otherModule));
        register(shared, otherArea, referral(module));
        register(screeningOnly, area);
        register(outside, otherArea, referral(otherModule));
        register(new ObjectId(), area, referral(module)); // Missing patient identities never inflate the cards.
        assertEquals(2L, repository.statistics(null, null, trip, null).getTotal());
        assertEquals(2L, repository.statistics(null, null, otherTrip, null).getTotal());
        assertEquals(2L, repository.statistics(null, area, null, null).getTotal());
        assertEquals(1L, repository.statistics(module, area, trip, null).getTotal());
        assertEquals(1L, repository.statistics(module, null, null, null).getTotal());
        assertEquals(2L, repository.statistics(otherModule, null, null, null).getTotal());
        assertEquals(0L, repository.statistics(module, otherArea, trip, null).getTotal());
    }

    @Test
    void filterMetadataUsesRealTripAreaAndModuleDefinitionIdsAcrossGroups() {
        List<AreaStat> options = repository.filterOptions(null);
        assertEquals(2, options.size());
        AreaStat first = options.stream().filter(option -> area.equals(option.getId())).findFirst().orElseThrow();
        assertEquals(trip, first.getTripId());
        assertEquals("اردو_اول", first.getTripName());
        assertEquals("منطقه_مشترک", first.getName());
        assertEquals(module, first.getModuleStats().get(0).getId());
        assertEquals("بخش_نمونه", first.getModuleStats().get(0).getName());
    }

    @Test
    void answerCountsStayInTheSelectedModuleAreaAndTripAndSkipMissingPatientRecords() {
        ObjectId shared = patient("MALE", "ADULT");
        register(shared, area, referral(module, "yes", "yes"), referral(otherModule, "no"));
        register(shared, otherArea, referral(module, "no"));
        register(new ObjectId(), area, referral(module, "yes"));
        List<Document> all = repository.answerCounts(module, null, null, null, Set.of(question));
        assertEquals(2, answerCount(all, "yes"));
        assertEquals(1, answerCount(all, "no"));
        List<Document> filtered = repository.answerCounts(module, area, trip, null, Set.of(question));
        assertEquals(2, answerCount(filtered, "yes"));
        assertEquals(0, answerCount(filtered, "no"));
        assertTrue(repository.answerCounts(module, otherArea, trip, null, Set.of(question)).isEmpty());
        assertTrue(repository.answerCounts(module, null, null, null, Set.of(new ObjectId())).isEmpty());
        assertTrue(repository.answerCounts(module, null, null, null, Set.of()).isEmpty());
    }

    @Test
    void emptyOrUnmatchedReportsReturnZeroCounts() {
        PatientStats empty = repository.statistics(null, null, null, null);
        assertEquals(0L, empty.getTotal());
        assertEquals(0L, empty.getMale());
        assertEquals(0L, empty.getFemale());
        assertEquals(0L, empty.getChild());
        assertEquals(0L, empty.getAdult());
        assertEquals(0L, repository.statistics(module, area, trip, null).getTotal());
    }

    @Test
    void selectedGroupScopesTotalsFilterMetadataAndAnswers() {
        ObjectId firstPatient = patient("MALE", "ADULT");
        ObjectId secondPatient = patient("FEMALE", "CHILD");
        register(firstPatient, area, referral(module, "yes", "yes"));
        register(secondPatient, otherArea, referral(module, "no"));

        PatientStats stats = repository.statistics(null, null, null, group);
        assertEquals(1L, stats.getTotal());
        assertEquals(1L, stats.getMale());
        assertEquals(0L, stats.getFemale());
        assertEquals(List.of(area), repository.filterOptions(group).stream().map(AreaStat::getId).collect(java.util.stream.Collectors.toList()));
        List<Document> answers = repository.answerCounts(module, null, null, group, Set.of(question));
        assertEquals(2, answerCount(answers, "yes"));
        assertEquals(0, answerCount(answers, "no"));
    }

    private void insertTrip(ObjectId tripId, ObjectId areaId, ObjectId groupId, String name) {
        Document assignment = new Document("_id", new ObjectId()).append("module_id", module).append("module_name", "بخش_نمونه");
        template.getCollection("trip").insertOne(new Document("_id", tripId).append("name", name)
                .append("groups_with_access", List.of(new Document("group_id", groupId)))
                .append("areas", List.of(new Document("_id", areaId).append("name", "منطقه_مشترک").append("modules", List.of(assignment)))));
    }

    private ObjectId patient(String sex, String age) {
        ObjectId id = new ObjectId();
        template.getCollection("patient").insertOne(new Document("_id", id).append("sex", sex).append("age_type", age));
        return id;
    }

    private void register(ObjectId patientId, ObjectId areaId, Document... referrals) {
        template.getCollection("patients_in_area").insertOne(new Document("_id", new ObjectId()).append("patient_id", patientId)
                .append("area_id", areaId).append("referrals", Arrays.asList(referrals)));
    }

    private Document referral(ObjectId moduleId, String... answers) {
        List<Document> forms = Arrays.stream(answers).map(answer -> new Document("answers", List.of(
                new Document("question_id", question).append("answer", answer)))).collect(java.util.stream.Collectors.toList());
        return new Document("module_id", moduleId).append("forms", forms);
    }

    private int answerCount(List<Document> counts, String answer) {
        return counts.stream().filter(row -> answer.equals(row.getString("answer"))).mapToInt(row -> ((Number) row.get("count")).intValue()).sum();
    }
}
