package four.group.jahadi.Repository.Area;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import four.group.jahadi.Repository.FilterableRepository;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfSystemProperty(named = "patients.report.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PatientStatisticsMongoTest {
    private MongoClient client;
    private MongoTemplate mongo;
    private PatientsInAreaRepository repository;
    private String legacyPipeline;
    private final ObjectId group = new ObjectId(), otherGroup = new ObjectId();
    private final ObjectId trip = new ObjectId(), otherTrip = new ObjectId(), sharedTrip = new ObjectId();
    private final ObjectId area = new ObjectId(), secondArea = new ObjectId(), outsideArea = new ObjectId(), sharedArea = new ObjectId();
    private final ObjectId module = new ObjectId(), otherModule = new ObjectId();

    @BeforeEach
    void setUp() throws Exception {
        client = MongoClients.create(System.getProperty("patients.report.mongoUri"));
        mongo = new MongoTemplate(client, "patient_statistics_test_" + UUID.randomUUID().toString().replace("-", ""));
        repository = new MongoRepositoryFactory(mongo).getRepository(PatientsInAreaRepository.class, mock(FilterableRepository.class));
        // Frozen Mongo pipeline from 2bc5434, including Spring's areaId -> area_id alias mapping.
        try (InputStream input = getClass().getResourceAsStream("/mongo/group-patient-statistics-legacy.json")) {
            assertNotNull(input);
            legacyPipeline = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        insertTrip(trip, List.of(group), area, secondArea);
        insertTrip(otherTrip, List.of(otherGroup), outsideArea);
        insertTrip(sharedTrip, List.of(group, otherGroup), sharedArea);
    }

    @AfterEach
    void tearDown() {
        try {
            if (mongo != null) mongo.getDb().drop();
        } finally {
            if (client != null) client.close();
        }
    }

    @Test
    void preservesDemographicsDeduplicationAndReferralExclusions() {
        ObjectId male = patient("MALE", "ADULT"), female = patient("FEMALE", "CHILD");
        register(male, area, List.of(referral(module), referral(module), referral(otherModule)));
        register(male, secondArea, List.of(referral(module)));
        register(female, area, List.of(referral(module)));
        register(patient(null, null), area, List.of(referral(otherModule)));
        register(patient("UNKNOWN", "UNKNOWN"), area, List.of(new Document()));
        register(patient("MALE", "ADULT"), area, Collections.emptyList());
        register(patient("FEMALE", "CHILD"), area, null);
        Document noReferrals = new Document("patient_id", patient("MALE", "CHILD")).append("area_id", area);
        mongo.getCollection("patients_in_area").insertOne(noReferrals);
        register(new ObjectId(), area, List.of(referral(module))); // A dangling identity does not count.
        register(patient("FEMALE", "ADULT"), outsideArea, List.of(referral(module)));

        PatientStats stats = sameAsLegacy(null, null, null, group);
        assertEquals(new PatientStats(4L, 1L, 1L, 1L, 1L, null), stats);
        assertEquals(2L, sameAsLegacy(module, null, null, group).getTotal());
        assertEquals(2L, sameAsLegacy(otherModule, area, trip, group).getTotal());
    }

    @Test
    void preservesFirstMatchingRegistrationBeforeGroupAndTripFiltering() {
        ObjectId outsideFirst = patient("MALE", "ADULT");
        register(outsideFirst, outsideArea, List.of(referral(otherModule)));
        register(outsideFirst, area, List.of(referral(module)));
        ObjectId insideFirst = patient("FEMALE", "CHILD");
        register(insideFirst, area, List.of(referral(module)));
        register(insideFirst, outsideArea, List.of(referral(otherModule)));
        ObjectId differentTripFirst = patient("MALE", "CHILD");
        register(differentTripFirst, sharedArea, List.of(referral(module)));
        register(differentTripFirst, area, List.of(referral(module)));

        // Preserve the existing undercount; applying group/trip scope before $first changes these results.
        assertEquals(2L, sameAsLegacy(null, null, null, group).getTotal());
        assertEquals(2L, sameAsLegacy(null, null, null, otherGroup).getTotal());
        assertEquals(1L, sameAsLegacy(null, null, trip, group).getTotal());
        assertEquals(3L, sameAsLegacy(module, null, null, group).getTotal());
        assertEquals(3L, sameAsLegacy(null, area, trip, group).getTotal());
        assertEquals(0L, sameAsLegacy(null, outsideArea, trip, group).getTotal());
    }

    @Test
    void emptyUnknownAndUnauthorizedScopesReturnTheSameZeroCounters() {
        register(patient("MALE", "ADULT"), outsideArea, List.of(referral(module)));
        PatientStats zero = new PatientStats(0L, 0L, 0L, 0L, 0L, null);
        assertEquals(zero, sameAsLegacy(null, null, null, group));
        assertEquals(zero, sameAsLegacy(null, outsideArea, null, group));
        assertEquals(zero, sameAsLegacy(null, null, otherTrip, group));
        assertEquals(zero, sameAsLegacy(null, null, null, new ObjectId()));
        assertEquals(zero, sameAsLegacy(null, new ObjectId(), null, otherGroup));
        assertEquals(zero, sameAsLegacy(null, null, new ObjectId(), otherGroup));
        assertEquals(zero, sameAsLegacy(new ObjectId(), null, null, otherGroup));
        mongo.getCollection("patients_in_area").deleteMany(new Document());
        assertEquals(zero, sameAsLegacy(null, null, null, otherGroup));
    }

    @Test
    void preservesLegacyNullEntriesAndSparseEmbeddedAreas() {
        List<Document> sparseTrips = new ArrayList<>();
        sparseTrips.add(new Document("groups_with_access", List.of(new Document("group_id", group))));
        sparseTrips.add(new Document("groups_with_access", List.of(new Document("group_id", group))).append("areas", null));
        sparseTrips.add(new Document("groups_with_access", List.of(new Document("group_id", group))).append("areas", List.of()));
        sparseTrips.add(new Document("groups_with_access", List.of(new Document("group_id", group)))
                .append("areas", Arrays.asList(null, new Document(), new Document("_id", area), new Document("_id", area))));
        mongo.getCollection("trip").insertMany(sparseTrips);
        register(patient("MALE", "ADULT"), area, Arrays.asList(null, new Document()));
        register(patient("FEMALE", "CHILD"), null, List.of(referral(module)));
        mongo.getCollection("patients_in_area").insertOne(new Document("patient_id", patient(null, null))
                .append("referrals", List.of(referral(module))));
        assertEquals(1L, sameAsLegacy(null, null, null, group).getTotal());
        assertEquals(0L, sameAsLegacy(module, null, null, group).getTotal());
        mongo.getCollection("trip").insertOne(new Document("groups_with_access", List.of(new Document("group_id", group)))
                .append("areas", List.of(new Document("_id", null))));
        assertEquals(3L, sameAsLegacy(null, null, null, group).getTotal());
        sameAsLegacy(module, null, null, group);
    }

    @Test
    void allOptionalFilterCombinationsMatchLegacyWithAndWithoutIndexes() {
        Random random = new Random(20261204);
        List<ObjectId> areas = List.of(area, secondArea, outsideArea, sharedArea);
        List<ObjectId> modules = List.of(module, otherModule);
        for (int p = 0; p < 70; p++) {
            ObjectId id = patient(p % 3 == 0 ? null : p % 2 == 0 ? "MALE" : "FEMALE",
                    p % 4 == 0 ? null : p % 2 == 0 ? "ADULT" : "CHILD");
            for (int visit = 0, count = 1 + random.nextInt(5); visit < count; visit++) {
                List<Document> referrals = new ArrayList<>();
                for (int r = 0, countRefs = random.nextInt(4); r < countRefs; r++) {
                    referrals.add(referral(modules.get(random.nextInt(modules.size()))));
                }
                register(id, areas.get(random.nextInt(areas.size())), referrals);
            }
        }
        compareFilterMatrix();
        mongo.getCollection("trip").createIndex(new Document("groups_with_access.group_id", 1));
        mongo.getCollection("trip").createIndex(new Document("areas._id", 1));
        mongo.getCollection("patients_in_area").createIndex(new Document("area_id", 1).append("patient_id", 1));
        mongo.getCollection("patients_in_area").createIndex(new Document("referrals.module_id", 1));
        compareFilterMatrix();
    }

    private void compareFilterMatrix() {
        for (ObjectId wantedGroup : List.of(group, otherGroup)) {
            for (ObjectId wantedModule : Arrays.asList(null, module, otherModule)) {
                for (ObjectId wantedArea : Arrays.asList(null, area, secondArea, outsideArea, sharedArea)) {
                    for (ObjectId wantedTrip : Arrays.asList(null, trip, otherTrip, sharedTrip)) {
                        sameAsLegacy(wantedModule, wantedArea, wantedTrip, wantedGroup);
                    }
                }
            }
        }
    }

    private PatientStats sameAsLegacy(ObjectId wantedModule, ObjectId wantedArea, ObjectId wantedTrip, ObjectId wantedGroup) {
        String json = legacyPipeline;
        ObjectId[] values = {wantedModule, wantedArea, wantedTrip, wantedGroup};
        for (int i = 0; i < values.length; i++) {
            String value = values[i] == null ? "null" : "{\"$oid\":\"" + values[i].toHexString() + "\"}";
            json = json.replace("\"?" + i + "\"", value);
        }
        List<AggregationOperation> stages = Document.parse(json).getList("pipeline", Document.class).stream()
                .map(stage -> (AggregationOperation) context -> stage).collect(Collectors.toList());
        PatientStats expected = mongo.aggregate(Aggregation.newAggregation(stages), "patients_in_area", PatientStats.class).getUniqueMappedResult();
        PatientStats actual = repository.getPatientStatistics(wantedModule, wantedArea, wantedTrip, wantedGroup);
        assertEquals(expected, actual, () -> "module=" + wantedModule + ", area=" + wantedArea + ", trip=" + wantedTrip + ", group=" + wantedGroup);
        return actual;
    }

    private ObjectId patient(String sex, String age) {
        ObjectId id = new ObjectId();
        mongo.getCollection("patient").insertOne(new Document("_id", id).append("sex", sex).append("age_type", age));
        return id;
    }

    private void register(ObjectId patient, ObjectId registrationArea, List<Document> referrals) {
        mongo.getCollection("patients_in_area").insertOne(new Document("patient_id", patient)
                .append("area_id", registrationArea).append("referrals", referrals));
    }

    private Document referral(ObjectId id) {
        return new Document("module_id", id);
    }

    private void insertTrip(ObjectId id, List<ObjectId> groups, ObjectId... areas) {
        mongo.getCollection("trip").insertOne(new Document("_id", id)
                .append("groups_with_access", groups.stream().map(g -> new Document("group_id", g)).collect(Collectors.toList()))
                .append("areas", Arrays.stream(areas).map(a -> new Document("_id", a)).collect(Collectors.toList())));
    }
}
