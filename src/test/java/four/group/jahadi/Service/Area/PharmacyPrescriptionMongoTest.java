package four.group.jahadi.Service.Area;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.Area.AdviceDrugData;
import four.group.jahadi.Enums.Drug.*;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.PatientDrug;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.*;
import four.group.jahadi.Repository.FilterableRepository;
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
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

@EnabledIfSystemProperty(named = "pharmacy.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PharmacyPrescriptionMongoTest {
    private MongoClient client;
    private MongoTemplate template;
    private DrugServiceInArea service;
    private PatientsDrugRepository prescriptions;
    private TripRepository trips;
    private AreaDrugsRepository stock;
    private final ObjectId manager = new ObjectId(), owner = new ObjectId(), patient = new ObjectId(), areaId = new ObjectId();
    private Area area;
    private Trip trip;
    private AreaDrugs areaDrug;

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("pharmacy.mongoUri"));
        SimpleMongoClientDatabaseFactory factory = new SimpleMongoClientDatabaseFactory(client,
                "pharmacy_test_" + UUID.randomUUID().toString().replace("-", ""));
        MappingMongoConverter converter = new MappingMongoConverter(factory, new MongoMappingContext());
        converter.setCustomConversions(new MongoConfig().customConversions()); converter.afterPropertiesSet();
        template = new MongoTemplate(factory, converter);
        MongoRepositoryFactory repositories = new MongoRepositoryFactory(template);
        trips = repositories.getRepository(TripRepository.class, mock(FilterableRepository.class));
        stock = repositories.getRepository(AreaDrugsRepository.class, mock(FilterableRepository.class));
        prescriptions = repositories.getRepository(PatientsDrugRepository.class, mock(FilterableRepository.class));
        PatientsInAreaRepository registrations = repositories.getRepository(PatientsInAreaRepository.class, mock(FilterableRepository.class));
        service = new DrugServiceInArea();
        ReflectionTestUtils.setField(service, "tripRepository", trips);
        ReflectionTestUtils.setField(service, "areaDrugsRepository", stock);
        ReflectionTestUtils.setField(service, "patientsDrugRepository", prescriptions);
        ReflectionTestUtils.setField(service, "patientsInAreaRepository", registrations);
        area = new Area(); area.setId(areaId); area.setName("منطقه نمونه"); area.setOwnerId(owner);
        area.setPharmacyManagers(List.of(manager)); area.setMembers(List.of(manager)); area.setFinished(true);
        area.setStartAt(LocalDateTime.now().minusDays(1)); area.setEndAt(LocalDateTime.now().plusDays(1));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        trip = Trip.builder().areas(List.of(area)).build(); trips.save(trip);
        areaDrug = AreaDrugs.builder().areaId(areaId).drugId(new ObjectId()).drugName("داروی نمونه").totalCount(10).reminder(10).build();
        stock.save(areaDrug);
        registrations.save(PatientsInArea.builder().areaId(areaId).patientId(patient).build());
        template.getCollection("patient").insertOne(new Document("_id", patient).append("name", "بیمار آزمایشی"));
    }

    @AfterEach
    void tearDown() {
        if (template != null) template.getDb().drop();
        if (client != null) client.close();
    }

    @Test
    void assignedManagerAndOwnerCanDispenseAndPersistTheExistingMongoFieldNames() {
        service.adviceByPharmacy(manager, patient, areaDrug.getId(), data());
        service.adviceByPharmacy(owner, patient, areaDrug.getId(), data());
        assertEquals(4, stock.findById(areaDrug.getId()).get().getReminder());
        assertEquals(2, prescriptions.count());
        Document stored = template.getCollection("patient_drug").find(new Document("doctor_id", manager)).first();
        assertNotNull(stored); assertEquals(manager, stored.getObjectId("giver_id"));
        assertEquals(3, stored.getInteger("give_count")); assertEquals(3, stored.getInteger("suggest_count"));
        assertEquals(Boolean.TRUE, stored.getBoolean("dedicated")); assertNotNull(stored.getDate("give_at"));
        assertNull(stored.get("module_id")); assertEquals("داروخانه", stored.getString("module_name"));
        assertEquals(2, prescriptions.findByFiltersGroupedByPatient(areaId, patient, null, null, true,
                null, null, null, null, null, null, null, null, 0, 100).get(0).getDrugs().size());
        assertTrue(prescriptions.findByFiltersGroupedByPatient(areaId, patient, null, null, false,
                null, null, null, null, null, null, null, null, 0, 100).isEmpty());
        assertEquals(2, prescriptions.findByPatientIdAndAreaIdIn(patient, List.of(areaId)).size());
    }

    @Test
    void regularMemberAndStaffAssignedToAnotherAreaCannotDispense() {
        ObjectId member = new ObjectId(), anotherManager = new ObjectId();
        area.setMembers(List.of(manager, member, anotherManager));
        Area other = new Area(); other.setId(new ObjectId()); other.setName("منطقه دیگر"); other.setOwnerId(new ObjectId());
        other.setFinished(true); other.setEndAt(LocalDateTime.now().plusDays(1)); other.setPharmacyManagers(List.of(anotherManager));
        trip.setAreas(List.of(area, other)); trips.save(trip);
        for (ObjectId denied : List.of(member, anotherManager, new ObjectId())) {
            assertThrows(NotAccessException.class, () -> service.adviceByPharmacy(denied, patient, areaDrug.getId(), data()));
        }
        assertEquals(0, prescriptions.count()); assertEquals(10, stock.findById(areaDrug.getId()).get().getReminder());
    }

    @Test
    void expiredStoppedAndNotStartedAreasAndUnregisteredPatientsCannotDispense() {
        area.setEndAt(LocalDateTime.now().minusDays(1)); trips.save(trip);
        assertThrows(NotAccessException.class, () -> service.adviceByPharmacy(manager, patient, areaDrug.getId(), data()));
        area.setEndAt(LocalDateTime.now().plusDays(1));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(2), LocalDateTime.now().minusHours(1)))); trips.save(trip);
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(manager, patient, areaDrug.getId(), data()));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().plusHours(1), null))); trips.save(trip);
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(manager, patient, areaDrug.getId(), data()));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null))); trips.save(trip);
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(manager, new ObjectId(), areaDrug.getId(), data()));
        assertEquals(0, prescriptions.count()); assertEquals(10, stock.findById(areaDrug.getId()).get().getReminder());
    }

    private AdviceDrugData data() {
        AdviceDrugData data = new AdviceDrugData(); data.setAmount(3); data.setAmountOfUse(AmountOfUse.ONE_TAB);
        data.setHowToUse(HowToUse.WITH_FOOD); data.setUseTime(UseTime.ONCE_A_DAY); return data;
    }
}
