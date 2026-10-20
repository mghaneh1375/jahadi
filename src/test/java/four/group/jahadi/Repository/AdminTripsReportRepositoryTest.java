package four.group.jahadi.Repository;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.dashboard.PerProvinceData;
import four.group.jahadi.DTO.dashboard.ProvinceGroupTrips;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Repository.Area.impl.GroupStatistics;
import four.group.jahadi.Repository.Area.impl.MonthlyTripCount;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "trips.report.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class AdminTripsReportRepositoryTest {
    private MongoClient client;
    private MongoTemplate template;
    private AdminTripsReportRepository repository;

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("trips.report.mongoUri"));
        SimpleMongoClientDatabaseFactory factory = new SimpleMongoClientDatabaseFactory(client,
                "admin_trips_test_" + UUID.randomUUID().toString().replace("-", ""));
        MappingMongoConverter converter = new MappingMongoConverter(factory, new MongoMappingContext());
        converter.setCustomConversions(new MongoConfig().customConversions());
        converter.afterPropertiesSet();
        template = new MongoTemplate(factory, converter);
        repository = new AdminTripsReportRepository(template);
    }

    @AfterEach
    void tearDown() {
        if (template != null) template.getDb().drop();
        if (client != null) client.close();
    }

    @Test
    void totalsSpanAllGroupsWithoutDuplicatingSharedTripsAndIncludeTripsWithoutAreas() {
        insertTrip("2026-10-18T12:00:00", area("تهران", "تهران"), area("تهران", "ری"), area("فارس", "شیراز"));
        insertTrip("2026-10-18T12:00:00", area("تهران", "تهران"));
        insertTrip(null);
        template.getCollection("trip").insertOne(new Document("_id", new ObjectId())
                .append("areas", List.of(area(null, ""))));
        GroupStatistics totals = repository.allTrips();
        assertEquals(4L, totals.getTripCount());
        assertEquals(5L, totals.getAreaCount());
        assertEquals(2L, totals.getStateCount());
        assertEquals(3L, totals.getCityCount());
    }

    @Test
    void monthlyCountsUseActualJalaliMonthAndYearBoundariesWithZeroMonths() {
        for (String date : List.of("2026-03-20T23:59:59", "2026-03-21T00:00:00", "2026-04-20T23:59:59",
                "2026-04-21T00:00:00", "2027-02-20T00:00:00", "2027-03-20T23:59:59", "2027-03-21T00:00:00")) {
            insertTrip(date);
        }
        insertTrip(null);
        List<MonthlyTripCount> months = repository.tripsPerMonth("1405");
        assertEquals(12, months.size());
        assertEquals(2L, months.get(0).getCount());
        assertEquals(1L, months.get(1).getCount());
        assertEquals(2L, months.get(11).getCount());
        assertEquals(2L, repository.tripsPerMonth("۱۴۰۵").get(0).getCount());
        for (int i = 2; i < 11; i++) assertEquals(0L, months.get(i).getCount());
        for (int i = 0; i < 12; i++) assertEquals(i + 1, months.get(i).getMonth());
        insertTrip("2025-03-20T23:59:59"); // 1403 has a thirtieth day in Esfand.
        assertEquals(1L, repository.tripsPerMonth("1403").get(11).getCount());
    }

    @Test
    void provinceMapCountsDistinctTripsAndOverlappingAreasAcrossTheWholeSelectedDay() {
        Document covering = datedArea("تهران", "2026-10-01T00:00:00", "2026-11-01T00:00:00");
        Document sameTrip = datedArea("تهران", "2026-10-18T23:59:59", "2026-10-19T00:00:00");
        Document secondProvince = datedArea("فارس", "2026-10-18T00:00:00", "2026-10-18T23:59:59");
        insertTrip(null, covering, sameTrip, secondProvince);
        insertTrip(null, datedArea("تهران", "2026-10-17T00:00:00", "2026-10-18T00:00:00"));
        insertTrip(null, datedArea("خراسان رضوی", "2026-10-19T00:00:00", "2026-10-20T00:00:00"));
        insertTrip(null, datedArea(null, "2026-10-18T00:00:00", "2026-10-18T23:59:59"),
                datedArea("", "2026-10-18T00:00:00", "2026-10-18T23:59:59"), area("اصفهان", "اصفهان"));
        List<PerProvinceData> provinces = repository.perProvinceTrips("1405-07-26", "1405-07-26");
        assertEquals(2, provinces.size());
        assertEquals(2, provinceCount(provinces, "تهران"));
        assertEquals(1, provinceCount(provinces, "فارس"));
        assertEquals(0, provinceCount(provinces, "خراسان رضوی"));
        assertEquals(2, provinceCount(repository.perProvinceTrips("۱۴۰۵-۰۷-۲۶", "١٤٠٥-٠٧-٢٦"), "تهران"));
    }

    @Test
    void emptyDatabaseHasZeroTotalsTwelveEmptyMonthsAndNoProvinceRows() {
        GroupStatistics totals = repository.allTrips();
        assertEquals(0L, totals.getTripCount());
        assertEquals(0L, totals.getAreaCount());
        assertEquals(0L, totals.getStateCount());
        assertEquals(0L, totals.getCityCount());
        assertEquals(12, repository.tripsPerMonth("1405").size());
        assertTrue(repository.tripsPerMonth("1405").stream().allMatch(month -> month.getCount() == 0L));
        assertTrue(repository.perProvinceTrips("1405-01-01", "1405-12-29").isEmpty());
    }

    @Test
    void invalidYearsDatesAndReversedRangesAreRejected() {
        for (String year : Arrays.asList(null, "14050", "2026", "invalid")) {
            assertThrows(InvalidFieldsException.class, () -> repository.tripsPerMonth(year));
        }
        for (String date : Arrays.asList(null, "1405-13-01", "1405-07-31", "invalid")) {
            assertThrows(InvalidFieldsException.class, () -> repository.perProvinceTrips(date, "1405-12-29"));
        }
        assertThrows(InvalidFieldsException.class, () -> repository.perProvinceTrips("1405-07-27", "1405-07-26"));
        assertThrows(InvalidFieldsException.class, () -> repository.provinceGroupTrips("تهران", "1405-07-27", "1405-07-26"));
        assertThrows(InvalidFieldsException.class, () -> repository.provinceGroupTrips(" ", "1405-07-26", "1405-07-26"));
        assertThrows(InvalidFieldsException.class, () -> repository.provinceGroupTrips("تهران", "1405-07-31", "1405-07-31"));
    }

    @Test
    void provinceGroupsCountDistinctTripsAcrossSharedGroupsAndMatchingAreas() {
        ObjectId first = new ObjectId();
        ObjectId second = new ObjectId();
        ObjectId dangling = new ObjectId();
        template.getCollection("group").insertMany(List.of(
                new Document("_id", first).append("name", "گروه اول"),
                new Document("_id", second).append("name", "گروه دوم").append("is_active", false)));
        List<Document> access = List.of(new Document("group_id", first), new Document("group_id", first),
                new Document("group_id", second).append("write_access", false), new Document("group_id", dangling));
        template.getCollection("trip").insertOne(groupTrip(access,
                datedArea("تهران", "2026-10-01T00:00:00", "2026-11-01T00:00:00"),
                datedArea("تهران", "2026-10-18T23:59:59", "2026-10-19T00:00:00"),
                datedArea("فارس", "2026-10-18T00:00:00", "2026-10-18T23:59:59")));
        template.getCollection("trip").insertOne(groupTrip(List.of(new Document("group_id", first)),
                datedArea("تهران", "2026-10-17T00:00:00", "2026-10-18T00:00:00")));
        // A matching area alone must not bring a trip outside the map's trip date scope into the list.
        Document oldTrip = groupTrip(access, datedArea("تهران", "2026-10-18T00:00:00", "2026-10-18T23:59:59"))
                .append("start_at", stored("2026-09-01T00:00:00")).append("end_at", stored("2026-09-02T00:00:00"));
        template.getCollection("trip").insertOne(oldTrip);
        template.getCollection("trip").insertOne(groupTrip(access,
                datedArea("تهران", "2026-10-19T00:00:00", "2026-10-20T00:00:00")));

        List<ProvinceGroupTrips> rows = repository.provinceGroupTrips("تهران", "۱۴۰۵-۰۷-۲۶", "١٤٠٥-٠٧-٢٦");
        assertEquals(2, rows.size());
        assertEquals(first, rows.get(0).getGroupId());
        assertEquals("گروه اول", rows.get(0).getGroupName());
        assertEquals(2L, rows.get(0).getTripCount());
        assertEquals(second, rows.get(1).getGroupId());
        assertEquals(1L, rows.get(1).getTripCount());
        assertTrue(repository.provinceGroupTrips("اصفهان", "1405-07-26", "1405-07-26").isEmpty());
        assertEquals(2, repository.provinceGroupTrips("فارس", "1405-07-26", "1405-07-26").size());
    }

    @Test
    void globalActiveTripQueryIncludesEveryGroupOnceAndUsesAnActiveAreaInterval() {
        Document active = groupTrip(List.of(new Document("group_id", new ObjectId()), new Document("group_id", new ObjectId())),
                datedArea("تهران", "2026-10-17T00:00:00", "2026-10-19T00:00:00"));
        template.getCollection("trip").insertOne(active);
        template.getCollection("trip").insertOne(groupTrip(List.of(),
                datedArea("فارس", "2026-10-19T00:00:00", "2026-10-20T00:00:00")));
        template.getCollection("trip").insertOne(groupTrip(List.of(),
                datedArea("فارس", "2026-10-16T00:00:00", "2026-10-17T00:00:00")));
        TripRepository trips = new MongoRepositoryFactory(template).getRepository(TripRepository.class, org.mockito.Mockito.mock(FilterableRepository.class));
        assertEquals(List.of(active.getObjectId("_id")), trips.findActiveTripsFull(LocalDateTime.parse("2026-10-18T12:00:00"))
                .stream().map(four.group.jahadi.Models.Trip::getId).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void historicalProvinceReportKeepsTheOriginalNameOfASoftDeletedGroup() {
        ObjectId archived = new ObjectId();
        template.getCollection("group").insertOne(new Document("_id", archived).append("name", "deleted-group-" + archived)
                .append("deleted_name", "Historical group name").append("remove_at", stored("2026-10-19T00:00:00")));
        template.getCollection("trip").insertOne(groupTrip(List.of(new Document("group_id", archived)),
                datedArea("تهران", "2026-10-01T00:00:00", "2026-11-01T00:00:00")));
        List<ProvinceGroupTrips> rows = repository.provinceGroupTrips("تهران", "1405-07-26", "1405-07-26");
        assertEquals(1, rows.size());
        assertEquals(archived, rows.get(0).getGroupId());
        assertEquals("Historical group name", rows.get(0).getGroupName());
        assertEquals(1L, rows.get(0).getTripCount());
    }

    private Document groupTrip(List<Document> groups, Document... areas) {
        return new Document("_id", new ObjectId()).append("groups_with_access", groups)
                .append("start_at", stored("2026-10-01T00:00:00")).append("end_at", stored("2026-11-01T00:00:00"))
                .append("areas", Arrays.asList(areas));
    }

    private void insertTrip(String start, Document... areas) {
        Document trip = new Document("_id", new ObjectId()).append("areas", Arrays.asList(areas))
                .append("groups_with_access", List.of(new Document("group_id", new ObjectId()), new Document("group_id", new ObjectId())));
        if (start != null) trip.append("start_at", stored(start));
        template.getCollection("trip").insertOne(trip);
    }

    private Document area(String state, String city) {
        return new Document("_id", new ObjectId()).append("state", state).append("city", city);
    }

    private Document datedArea(String state, String start, String end) {
        return area(state, "شهر نمونه").append("start_at", stored(start)).append("end_at", stored(end));
    }

    private Object stored(String date) {
        return template.getConverter().convertToMongoType(LocalDateTime.parse(date));
    }

    private int provinceCount(List<PerProvinceData> provinces, String name) {
        return provinces.stream().filter(row -> name.equals(row.getProvince())).mapToInt(PerProvinceData::getCount).sum();
    }
}
