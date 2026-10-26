package four.group.jahadi.Repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.Repository.Area.impl.GroupMembersReport;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "members.report.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class AdminMembersReportRepositoryTest {
    private MongoClient client;
    private MongoTemplate template;
    private AdminMembersReportRepository repository;
    private final LocalDateTime now = LocalDateTime.of(2026, 10, 18, 12, 0);
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("members.report.mongoUri"));
        SimpleMongoClientDatabaseFactory factory = new SimpleMongoClientDatabaseFactory(client,
                "admin_members_test_" + UUID.randomUUID().toString().replace("-", ""));
        MappingMongoConverter converter = new MappingMongoConverter(factory, new org.springframework.data.mongodb.core.mapping.MongoMappingContext());
        converter.setCustomConversions(new MongoConfig().customConversions());
        converter.afterPropertiesSet();
        template = new MongoTemplate(factory, converter);
        repository = new AdminMembersReportRepository(template);
    }

    @AfterEach
    void tearDown() {
        if (template != null) template.getDb().drop();
        if (client != null) client.close();
    }

    @Test
    void includesAllGroupsAndUngroupedVolunteersButExcludesRemovedUsersAndOtherRoles() {
        Document male = user("MALE", "1372/01/01", "پزشکی", 0).append("group_id", new ObjectId());
        Document female = user("FEMALE", "1382/01/01", "پرستاری", 1).append("group_id", new ObjectId()).append("status", "PENDING");
        Document unknownSex = user(null, null, null, null);
        insertUsers(male, female, unknownSex,
                user("MALE", "1360/01/01", "حذف شده", 9).append("remove_at", stored(now)),
                user("MALE", "1360/01/01", "مدیر", 9).append("accesses", Collections.singletonList("ADMIN")),
                user("FEMALE", "1360/01/01", "گروه", 9).append("accesses", Collections.singletonList("GROUP")));

        GroupMembersReport report = repository.membersReport(now, null);
        assertEquals(3, report.getMembers());
        assertEquals(1L, report.getMenMembers());
        assertEquals(1L, report.getWomenMembers());
        assertEquals(0L, report.getMembersInTrip());
        assertEquals(now, report.getRefreshAt());
        JsonNode charts = mapper.valueToTree(report.getGroupStatisticsResult());
        assertEquals(3, sum(charts.get("byFieldOfStudy")));
        assertEquals(2, sum(charts.get("byBirthDecade")));
        assertEquals(3, sum(charts.get("byTripBucket")));
        assertEquals(1, count(charts.get("byFieldOfStudy"), "fieldOfStudy", "نامشخص"));
    }

    @Test
    void countsActiveVolunteersOnceAcrossAreasAndGroupsAndKeepsHistoricalAttendanceBuckets() {
        Document volunteer = user("MALE", "1370/01/01", "پزشکی", 1);
        Document pastOnly = user("FEMALE", "1380/01/01", "پرستاری", 0);
        Document removed = user("MALE", "1370/01/01", "حذف شده", 0).append("remove_at", stored(now));
        Document admin = user("MALE", "1370/01/01", "مدیر", 0).append("accesses", Collections.singletonList("ADMIN"));
        insertUsers(volunteer, pastOnly, removed, admin);
        List<ObjectId> activeMembers = Arrays.asList(volunteer.getObjectId("_id"), volunteer.getObjectId("_id"),
                removed.getObjectId("_id"), admin.getObjectId("_id"), new ObjectId());
        insertTrip(area(activeMembers, now.minusDays(1), now.plusDays(1)),
                area(Collections.singletonList(volunteer.getObjectId("_id")), now, now),
                area(Collections.singletonList(pastOnly.getObjectId("_id")), now.minusDays(2), now.minusDays(1)),
                new Document("_id", new ObjectId()));
        insertTrip(area(Collections.singletonList(volunteer.getObjectId("_id")), now.minusDays(1), now.plusDays(1)),
                area(Collections.singletonList(pastOnly.getObjectId("_id")), now.plusDays(1), now.plusDays(2)));

        GroupMembersReport report = repository.membersReport(now, null);
        assertEquals(2, report.getMembers());
        assertEquals(1L, report.getMembersInTrip());
        JsonNode buckets = mapper.valueToTree(report.getGroupStatisticsResult()).get("byTripBucket");
        assertEquals(1, count(buckets, "label", "۱۰ دوره‌ای")); // Three areas plus one legacy attendance.
        assertEquals(1, count(buckets, "label", "۳ دوره‌ای"));
    }

    @Test
    void invalidOrMissingBirthDatesDoNotRemoveVolunteersFromOtherCharts() {
        insertUsers(user("MALE", "invalid", "پزشکی", "invalid"),
                user("FEMALE", "", "", 101), user(null, null, null, -2));
        GroupMembersReport report = repository.membersReport(now, null);
        JsonNode charts = mapper.valueToTree(report.getGroupStatisticsResult());
        assertEquals(3, report.getMembers());
        assertTrue(charts.get("byBirthDecade").isEmpty());
        assertEquals(3, sum(charts.get("byFieldOfStudy")));
        assertEquals(2, count(charts.get("byTripBucket"), "label", "۰ دوره‌ای"));
        assertEquals(1, count(charts.get("byTripBucket"), "label", "بیش از ۱۰۰ دوره"));
    }

    @Test
    void emptyDatabaseReturnsZeroCountsAndEmptyCharts() {
        GroupMembersReport report = repository.membersReport(now, null);
        assertEquals(0, report.getMembers());
        assertEquals(0L, report.getMenMembers());
        assertEquals(0L, report.getWomenMembers());
        assertEquals(0L, report.getMembersInTrip());
        JsonNode charts = mapper.valueToTree(report.getGroupStatisticsResult());
        assertTrue(charts.get("byFieldOfStudy").isEmpty());
        assertTrue(charts.get("byBirthDecade").isEmpty());
        assertTrue(charts.get("byTripBucket").isEmpty());
    }

    @Test
    void selectedGroupScopesAccountsAndAttendanceToThatGroupsTrips() {
        ObjectId firstGroup = new ObjectId();
        ObjectId secondGroup = new ObjectId();
        Document firstUser = user("MALE", "1370/01/01", "پزشکی", 0).append("group_id", firstGroup);
        Document secondUser = user("FEMALE", "1380/01/01", "پرستاری", 0).append("group_id", secondGroup);
        insertUsers(firstUser, secondUser);
        insertTrip(firstGroup, area(List.of(firstUser.getObjectId("_id"), secondUser.getObjectId("_id")), now.minusDays(1), now.plusDays(1)));
        insertTrip(secondGroup, area(List.of(firstUser.getObjectId("_id"), secondUser.getObjectId("_id")), now.minusDays(1), now.plusDays(1)));

        GroupMembersReport report = repository.membersReport(now, firstGroup);
        assertEquals(1, report.getMembers());
        assertEquals(1L, report.getMenMembers());
        assertEquals(0L, report.getWomenMembers());
        assertEquals(1L, report.getMembersInTrip());
        JsonNode charts = mapper.valueToTree(report.getGroupStatisticsResult());
        assertEquals(1, sum(charts.get("byFieldOfStudy")));
        assertEquals(1, sum(charts.get("byTripBucket")));
    }

    private Document user(String sex, String birthday, String field, Object oldTrips) {
        return new Document("_id", new ObjectId()).append("accesses", Collections.singletonList("JAHADI"))
                .append("sex", sex).append("birth_day", birthday).append("field", field).append("old_trips_count", oldTrips);
    }

    private void insertUsers(Document... users) {
        template.getCollection("user").insertMany(Arrays.asList(users));
    }

    private void insertTrip(Document... areas) {
        insertTrip(new ObjectId(), areas);
    }

    private void insertTrip(ObjectId groupId, Document... areas) {
        template.getCollection("trip").insertOne(new Document("_id", new ObjectId()).append("areas", Arrays.asList(areas))
                .append("groups_with_access", Collections.singletonList(new Document("group_id", groupId))));
    }

    private Document area(List<ObjectId> members, LocalDateTime start, LocalDateTime end) {
        return new Document("_id", new ObjectId()).append("members", members).append("start_at", stored(start)).append("end_at", stored(end));
    }

    private Object stored(LocalDateTime date) {
        return template.getConverter().convertToMongoType(date);
    }

    private int sum(JsonNode rows) {
        int total = 0;
        for (JsonNode row : rows) total += row.get("count").asInt();
        return total;
    }

    private int count(JsonNode rows, String key, String value) {
        for (JsonNode row : rows) if (value.equals(row.get(key).asText())) return row.get("count").asInt();
        return 0;
    }
}
