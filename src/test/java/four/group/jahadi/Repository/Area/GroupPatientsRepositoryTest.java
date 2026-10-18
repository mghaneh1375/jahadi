package four.group.jahadi.Repository.Area;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.DTO.Patient.GroupPatientFilter;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.IdentifierType;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Repository.Area.impl.GroupPatientAreaOption;
import four.group.jahadi.Repository.Area.impl.PatientAreaReport;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "group.patient.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class GroupPatientsRepositoryTest {
    private MongoClient client;
    private MongoTemplate template;
    private GroupPatientsRepository repository;
    private final ObjectId group = new ObjectId();
    private final ObjectId otherGroup = new ObjectId();
    private final ObjectId area = new ObjectId();
    private final ObjectId secondArea = new ObjectId();
    private final ObjectId outsideArea = new ObjectId();
    private final ObjectId trip = new ObjectId();

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("group.patient.mongoUri"));
        template = new MongoTemplate(client, "group_patient_test_" + UUID.randomUUID().toString().replace("-", ""));
        repository = new GroupPatientsRepository(template);
        insertTrip(trip, group, Arrays.asList(area(area, "منطقه اول", "تهران"), area(secondArea, "منطقه دوم", "شیراز")));
        insertTrip(new ObjectId(), otherGroup, Collections.singletonList(area(outsideArea, "منطقه خارج گروه", "تهران")));
    }

    @AfterEach
    void tearDown() {
        if (template != null) template.getDb().drop();
        if (client != null) client.close();
    }

    @Test
    void refreshAndPagingAreStableWithEqualDatesAndMoreThanTenPatients() {
        List<ObjectId> expected = new ArrayList<>();
        for (int index = 23; index >= 1; index--) {
            ObjectId id = new ObjectId(String.format("%024x", index));
            expected.add(0, id);
            insertPatient(id, "بیمار " + index, "TEST-" + index, AgeType.ADULT, Sex.MALE);
            register(id, area, 1);
        }
        GroupPatientFilter filter = new GroupPatientFilter();
        GroupPatientsRepository.PatientPage first = repository.findPatients(group, filter, 0, 20, true);
        assertEquals(23L, first.getTotalElements());
        assertEquals(expected.subList(0, 20), ids(first));
        List<ObjectId> actual = new ArrayList<>(ids(first));
        actual.addAll(ids(repository.findPatients(group, filter, 20, 20, true)));
        assertEquals(expected, actual);
        for (int refresh = 0; refresh < 3; refresh++) {
            assertEquals(ids(first), ids(repository.findPatients(group, filter, 0, 20, true)));
        }
    }

    @Test
    void allSixFiltersAndTheCountUseTheSamePatientAndAreaScope() {
        ObjectId selected = new ObjectId();
        insertPatient(selected, "سیما احمدی", "TEST-123", AgeType.ADULT, Sex.FEMALE);
        register(selected, area, 2);
        register(selected, secondArea, 3);
        register(selected, outsideArea, 4);
        ObjectId child = new ObjectId();
        insertPatient(child, "سیما کودک", "TEST-123-CHILD", AgeType.CHILD, Sex.FEMALE);
        register(child, area, 1);
        ObjectId male = new ObjectId();
        insertPatient(male, "سیما مرد", "TEST-123-MALE", AgeType.ADULT, Sex.MALE);
        register(male, area, 1);
        GroupPatientFilter filter = new GroupPatientFilter();
        filter.setName("احمد");
        filter.setIdentifier("123");
        filter.setAgeType(AgeType.ADULT);
        filter.setSex(Sex.FEMALE);
        filter.setCity("تهران");
        filter.setAreaId(area);
        GroupPatientsRepository.PatientPage page = repository.findPatients(group, filter, 0, 10, true);
        assertEquals(1L, page.getTotalElements());
        assertEquals(Collections.singletonList(selected), ids(page));
        PatientAreaReport row = page.getPatients().get(0);
        assertEquals(2, row.getAcceptedSections());
        assertEquals(1, row.getTripInfo().size());
        assertEquals(area, row.getTripInfo().get(0).getAreaId());
        assertEquals(AgeType.ADULT, row.getPatientInfo().getAgeType());
        assertEquals(Sex.FEMALE, row.getPatientInfo().getSex());
    }

    @Test
    void cityAndAgeFiltersAlsoWorkIndependently() {
        ObjectId adult = new ObjectId();
        insertPatient(adult, "بزرگسال", "TEST-ADULT", AgeType.ADULT, Sex.MALE);
        register(adult, area, 1);
        ObjectId child = new ObjectId();
        insertPatient(child, "کودک", "TEST-CHILD", AgeType.CHILD, Sex.FEMALE);
        register(child, secondArea, 1);
        GroupPatientFilter cityFilter = new GroupPatientFilter();
        cityFilter.setCity("شیراز");
        assertEquals(Collections.singletonList(child), ids(repository.findPatients(group, cityFilter, 0, 10, true)));
        GroupPatientFilter ageFilter = new GroupPatientFilter();
        ageFilter.setAgeType(AgeType.ADULT);
        assertEquals(Collections.singletonList(adult), ids(repository.findPatients(group, ageFilter, 0, 10, true)));
    }

    @Test
    void namesAndIdentifiersAreLiteralSubstringFiltersRatherThanRegexInstructions() {
        ObjectId selected = new ObjectId();
        insertPatient(selected, "Name [literal]", "TEST-.*", AgeType.ADULT, Sex.MALE);
        register(selected, area, 0);
        ObjectId other = new ObjectId();
        insertPatient(other, "Name unrelated", "TEST-OTHER", AgeType.ADULT, Sex.MALE);
        register(other, area, 0);
        GroupPatientFilter filter = new GroupPatientFilter();
        filter.setName("[");
        filter.setIdentifier(".*");
        assertEquals(Collections.singletonList(selected), ids(repository.findPatients(group, filter, 0, 10, true)));
    }

    @Test
    void groupWideCountsAndAreaHistoryExcludeOtherGroupsAndHaveStableAreaOrder() {
        ObjectId patient = new ObjectId();
        insertPatient(patient, "بیمار مشترک", "TEST-SHARED", AgeType.ADULT, Sex.FEMALE);
        register(patient, secondArea, 2);
        register(patient, area, 1);
        register(patient, outsideArea, 9);
        PatientAreaReport row = repository.findPatients(group, new GroupPatientFilter(), 0, 10, true).getPatients().get(0);
        assertEquals(3, row.getAcceptedSections());
        assertEquals(Arrays.asList(area, secondArea), row.getTripInfo().stream().map(info -> info.getAreaId()).collect(Collectors.toList()));
        List<GroupPatientAreaOption> options = repository.findFilterAreas(group);
        assertEquals(2, options.size());
        assertFalse(options.stream().anyMatch(option -> outsideArea.equals(option.getAreaId())));
        assertTrue(options.stream().anyMatch(option -> "تهران".equals(option.getCity())));
    }

    @Test
    void emptyOrOutOfRangePagesReturnAccurateCountsAndCountIsOptional() {
        ObjectId patient = new ObjectId();
        insertPatient(patient, "بیمار", "TEST-ONE", AgeType.ADULT, Sex.MALE);
        register(patient, area, 0);
        GroupPatientFilter filter = new GroupPatientFilter();
        GroupPatientsRepository.PatientPage beyond = repository.findPatients(group, filter, 20, 10, true);
        assertTrue(beyond.getPatients().isEmpty());
        assertEquals(1L, beyond.getTotalElements());
        filter.setName("نام ناموجود");
        GroupPatientsRepository.PatientPage empty = repository.findPatients(group, filter, 0, 10, true);
        assertEquals(0L, empty.getTotalElements());
        assertTrue(empty.getPatients().isEmpty());
        assertNull(repository.findPatients(group, new GroupPatientFilter(), 0, 10, false).getTotalElements());
    }

    @Test
    void missingGroupIdentityDoesNotExposeAnyPatientOrAreaOptions() {
        assertTrue(repository.findPatients(null, new GroupPatientFilter(), 0, 10, true).getPatients().isEmpty());
        assertTrue(repository.findFilterAreas(null).isEmpty());
    }

    private List<ObjectId> ids(GroupPatientsRepository.PatientPage page) {
        return page.getPatients().stream().map(row -> row.getPatientInfo().getId()).collect(Collectors.toList());
    }

    private void insertPatient(ObjectId id, String name, String identifier, AgeType ageType, Sex sex) {
        Patient patient = Patient.builder().name(name).identifier(identifier).ageType(ageType).sex(sex)
                .identifierType(IdentifierType.NATIONAL_CODE).patientNo("TEST-" + id).build();
        patient.setId(id);
        template.insert(patient);
    }

    private Document area(ObjectId id, String name, String city) {
        return new Document("_id", id).append("name", name).append("city", city);
    }

    private void insertTrip(ObjectId id, ObjectId groupId, List<Document> areas) {
        template.insert(new Document("_id", id).append("name", "اردو آزمایشی")
                .append("groups_with_access", Collections.singletonList(new Document("group_id", groupId))).append("areas", areas), "trip");
    }

    private void register(ObjectId patient, ObjectId areaId, int accepted) {
        List<Document> referrals = new ArrayList<>();
        for (int index = 0; index < accepted; index++) referrals.add(new Document("recepted", true));
        referrals.add(new Document("recepted", false));
        template.insert(new Document("_id", new ObjectId()).append("patient_id", patient).append("area_id", areaId)
                .append("created_at", Date.from(Instant.parse("2026-10-12T12:00:00Z"))).append("referrals", referrals), "patients_in_area");
    }
}
