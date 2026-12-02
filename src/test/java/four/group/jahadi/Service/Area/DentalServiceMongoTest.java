package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mongodb.client.*;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.DentalScreeningData;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDateTime;
import java.util.*;
import javax.imageio.ImageIO;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfSystemProperty(
    named = "backend.mongoUri",
    matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?"
)
class DentalServiceMongoTest {

    MongoClient client;
    MongoTemplate mongo;
    DentalService service;
    TripRepository trips;
    PatientsInAreaRepository registrations;
    ModuleRepository modules;
    ObjectId owner = new ObjectId(),
        doctor = new ObjectId(),
        secretary = new ObjectId(),
        areaId = new ObjectId(),
        patientId = new ObjectId(),
        moduleId;
    Area area;
    Trip trip;

    @BeforeEach
    void setup() {
        client = MongoClients.create(System.getProperty("backend.mongoUri"));
        var factory = new SimpleMongoClientDatabaseFactory(
            client,
            "dental_test_" + UUID.randomUUID().toString().replace("-", "")
        );
        var converter = new MappingMongoConverter(
            factory,
            new MongoMappingContext()
        );
        converter.setCustomConversions(new MongoConfig().customConversions());
        converter.afterPropertiesSet();
        mongo = new MongoTemplate(factory, converter);
        var repo = new MongoRepositoryFactory(mongo);
        trips = repo.getRepository(
            TripRepository.class,
            mock(FilterableRepository.class)
        );
        registrations = repo.getRepository(
            PatientsInAreaRepository.class,
            mock(FilterableRepository.class)
        );
        modules = repo.getRepository(
            ModuleRepository.class,
            mock(FilterableRepository.class)
        );
        var patients = repo.getRepository(
            PatientRepository.class,
            mock(FilterableRepository.class)
        );
        var users = repo.getRepository(
            UserRepository.class,
            mock(FilterableRepository.class)
        );
        service = new DentalService(
            mongo,
            trips,
            modules,
            patients,
            users,
            registrations,
            mock(PhpPdfConverter.class)
        );
        moduleId = service.setup().getId();
        area = Area.builder()
            .id(areaId)
            .name("Synthetic area")
            .ownerId(owner)
            .dates(
                List.of(
                    AreaDates.builder()
                        .start(LocalDateTime.now().minusHours(1))
                        .build()
                )
            )
            .modules(
                List.of(
                    ModuleInArea.builder()
                        .moduleId(moduleId)
                        .members(List.of(doctor))
                        .secretaries(List.of(secretary))
                        .build()
                )
            )
            .build();
        trip = Trip.builder().areas(List.of(area)).build();
        trips.save(trip);
        var patient = Patient.builder().name("Synthetic patient").build();
        patient.setId(patientId);
        patients.save(patient);
        var referral = PatientReferral.builder().moduleId(moduleId).build();
        referral.createId();
        registrations.save(
            PatientsInArea.builder()
                .areaId(areaId)
                .patientId(patientId)
                .referrals(List.of(referral))
                .build()
        );
    }

    @AfterEach
    void cleanup() {
        mongo.getDb().drop();
        client.close();
    }

    DentalRecord get() {
        return service.get(doctor, areaId, patientId, moduleId, false);
    }

    DentalScreeningData screening(long version, boolean consent) {
        var d = new DentalScreeningData();
        d.setVersion(version);
        d.setDentition("ADULT");
        d.setAcceptTerms(consent);
        return d;
    }

    DentalRecord.Action restoration(int tooth) {
        var a = new DentalRecord.Action();
        a.setType("RESTORATION");
        a.setTooth(tooth);
        a.setMaterial("COMPOSITE");
        a.setSurfaces(2);
        a.setDone(true);
        a.setClinicianId("spoofed");
        return a;
    }

    @Test
    void setupIsIdempotentAndReusesExternalReferralContract() {
        assertEquals(moduleId, service.setup().getId());
        assertEquals(2, modules.count());
        assertEquals(
            "ارجاع به مراکز درمانی",
            mongo
                .findOne(
                    org.springframework.data.mongodb.core.query.Query.query(
                        org.springframework.data.mongodb.core.query.Criteria.where(
                            "name"
                        ).is("غربالگری پایه")
                    ),
                    four.group.jahadi.Models.Module.class
                )
                .getSubModules()
                .get(1)
                .getName()
        );
    }

    @Test
    void receptionAgeSuppliesDefaultAndScreeningOverridesWithinRegistration() {
        var patient = mongo.findById(
            patientId,
            four.group.jahadi.Models.Patient.class
        );
        patient.setAgeType(four.group.jahadi.Enums.AgeType.CHILD);
        mongo.save(patient);
        assertEquals("CHILD", get().getDentition());
        var registration = registrations
            .findByAreaIdAndPatientId(areaId, patientId)
            .orElseThrow();
        var basic = mongo.findOne(
            org.springframework.data.mongodb.core.query.Query.query(
                org.springframework.data.mongodb.core.query.Criteria.where(
                    "name"
                ).is("غربالگری پایه")
            ),
            four.group.jahadi.Models.Module.class
        );
        var screeningDefinition = basic.getSubModules().stream()
            .filter(four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening::isScreening)
            .findFirst().orElseThrow();
        var form = PatientForm.builder()
            .subModuleId(
                screeningDefinition.getId()
            )
            .answers(
                List.of(
                    PatientAnswer.builder()
                        .questionId(
                            four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening.dentitionQuestionId(screeningDefinition).orElseThrow()
                        )
                        .answer("ADULT")
                        .build()
                )
            )
            .build();
        var referrals = new java.util.ArrayList<>(registration.getReferrals());
        referrals.add(
            PatientReferral.builder()
                .moduleId(basic.getId())
                .forms(List.of(form))
                .build()
        );
        registration.setReferrals(referrals);
        registrations.save(registration);
        assertEquals("ADULT", get().getDentition());
    }

    @Test
    void savedScreeningIdsProtectDentitionAfterClinicalActions() {
        var basic = modules.findById(modules.findByName("غربالگری پایه").getId()).orElseThrow();
        var screening = basic.getSubModules().stream()
            .filter(four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening::isScreening)
            .findFirst().orElseThrow();
        ObjectId questionId = four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening
            .dentitionQuestionId(screening).orElseThrow();
        var assignments = new java.util.ArrayList<>(area.getModules());
        assignments.add(ModuleInArea.builder().moduleId(basic.getId()).members(List.of(doctor)).build());
        area.setModules(assignments);
        area.setFinished(true);
        area.setMembers(List.of(doctor));
        trips.save(trip);
        var registration = registrations.findByAreaIdAndPatientId(areaId, patientId).orElseThrow();
        var referrals = new java.util.ArrayList<>(registration.getReferrals());
        referrals.add((PatientReferral) PatientReferral.builder().moduleId(basic.getId()).recepted(true).build().createId());
        registration.setReferrals(referrals);
        registrations.save(registration);
        var record = get();
        record.getActions().add(new DentalRecord.Action());
        mongo.insert(record);
        var patients = new MongoRepositoryFactory(mongo).getRepository(PatientRepository.class, mock(FilterableRepository.class));
        var forms = new PatientServiceInArea(registrations, null, modules, patients, trips, null, null, null);
        org.springframework.test.util.ReflectionTestUtils.setField(forms, "dentalMongo", mongo);
        var child = new four.group.jahadi.DTO.ModuleForms.PatientFormData(questionId, "CHILD", null, null, null, null, null, null);
        RuntimeException failure = assertThrows(RuntimeException.class, () -> forms.setPatientForm(
            doctor, areaId, basic.getId(), screening.getId(), patientId, List.of(child), null, false));
        assertTrue(failure.getMessage().contains("دندان‌بندی"), failure.toString());
        var adult = new four.group.jahadi.DTO.ModuleForms.PatientFormData(questionId, "ADULT", null, null, null, null, null, null);
        assertDoesNotThrow(() -> forms.setPatientForm(
            doctor, areaId, basic.getId(), screening.getId(), patientId, List.of(adult), null, false));
        assertEquals("ADULT", get().getDentition());
    }

    @Test
    void screeningPersistsConsentAndRejectsStaleEdits() {
        assertEquals(0, get().getVersion());
        var saved = service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(0, true)
        );
        assertEquals(1, saved.getVersion());
        assertEquals(
            1,
            mongo
                .find(
                    org.springframework.data.mongodb.core.query.Query.query(
                        org.springframework.data.mongodb.core.query.Criteria.where(
                            "registrationId"
                        ).is(saved.getRegistrationId())
                    ),
                    DentalRecord.class
                )
                .size()
        );
        assertNotNull(get().getConsentAt());
        assertEquals(doctor.toString(), get().getConsentBy());
        var e = assertThrows(ResponseStatusException.class, () ->
            service.screening(
                doctor,
                areaId,
                patientId,
                moduleId,
                screening(0, true)
            )
        );
        assertEquals(409, e.getStatus().value());
        var updated = service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(1, false)
        );
        assertEquals(2, updated.getVersion());
        assertNotNull(updated.getConsentAt());
    }

    @Test
    void treatmentRequiresConsentAndPreservesMultipleActions() {
        assertThrows(ResponseStatusException.class, () ->
            service.action(
                doctor,
                areaId,
                patientId,
                moduleId,
                0L,
                null,
                restoration(11),
                false
            )
        );
        service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(0, true)
        );
        var first = service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            1L,
            null,
            restoration(11),
            false
        );
        var a = new DentalRecord.Action();
        a.setType("ROOT_CANAL");
        a.setTooth(11);
        a.setCanals(2);
        a.setDone(false);
        var second = service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            first.getVersion(),
            null,
            a,
            false
        );
        assertEquals(2, get().getActions().size());
        assertEquals(
            doctor.toString(),
            second.getActions().get(0).getClinicianId()
        );
        var data = screening(second.getVersion(), true);
        data.setDentition("CHILD");
        second = service.screening(doctor, areaId, patientId, moduleId, data);
        assertEquals("ADULT", second.getDentition());
        var edited = restoration(12);
        var old = second.getActions().get(0);
        var update = service.action(
            owner,
            areaId,
            patientId,
            moduleId,
            second.getVersion(),
            old.getId(),
            edited,
            false
        );
        assertEquals(
            doctor.toString(),
            update.getActions().get(1).getClinicianId()
        );
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            update.getVersion(),
            old.getId(),
            null,
            true
        );
        assertEquals(1, get().getActions().size());
    }

    @Test
    void secretariesAndOtherUsersCannotReadClinicalRecords() {
        assertThrows(ResponseStatusException.class, () ->
            service.get(secretary, areaId, patientId, moduleId, false)
        );
        assertThrows(ResponseStatusException.class, () ->
            service.get(new ObjectId(), areaId, patientId, moduleId, false)
        );
        assertNotNull(service.get(owner, areaId, patientId, moduleId, false));
        assertNotNull(
            service.dashboard(secretary, areaId, moduleId, null, null)
        );
    }

    @Test
    void endedAreaRejectsWritesButAllowsHistory() {
        area.getDates().get(0).setEnd(LocalDateTime.now());
        trip.setAreas(List.of(area));
        trips.save(trip);
        assertNotNull(get());
        assertThrows(RuntimeException.class, () ->
            service.screening(
                doctor,
                areaId,
                patientId,
                moduleId,
                screening(0, true)
            )
        );
    }

    @Test
    void imagesAreToothScopedValidatedAndProtected() throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(
            new BufferedImage(5, 5, BufferedImage.TYPE_INT_RGB),
            "png",
            bytes
        );
        var r = service.upload(
            doctor,
            areaId,
            patientId,
            moduleId,
            0L,
            11,
            new MockMultipartFile(
                "file",
                "x.png",
                "image/png",
                bytes.toByteArray()
            )
        );
        assertEquals(1, r.getImages().size());
        assertNull(r.getConsentAt());
        String image = r.getImages().get(0).getId();
        assertArrayEquals(
            bytes.toByteArray(),
            service.image(owner, areaId, patientId, moduleId, image).getBytes()
        );
        assertThrows(ResponseStatusException.class, () ->
            service.image(secretary, areaId, patientId, moduleId, image)
        );
        assertThrows(ResponseStatusException.class, () ->
            service.upload(
                doctor,
                areaId,
                patientId,
                moduleId,
                r.getVersion(),
                11,
                new MockMultipartFile("file", "x.png", "image/png", new byte[] {
                    1,
                    2,
                    3,
                })
            )
        );
        service.deleteImage(
            doctor,
            areaId,
            patientId,
            moduleId,
            r.getVersion(),
            image
        );
        assertTrue(get().getImages().isEmpty());
        assertEquals(
            0,
            mongo.count(
                new org.springframework.data.mongodb.core.query.Query(),
                DentalImage.class
            )
        );
    }

    @Test
    void dashboardCountsCompletedActionsAndSharedReception() {
        service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(0, true)
        );
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            1L,
            null,
            restoration(11),
            false
        );
        var report = service.dashboard(owner, areaId, moduleId, null, null);
        assertEquals(1, report.get("waiting"));
        assertEquals(0, report.get("received"));
        assertEquals(
            1L,
            ((Map<?, ?>) report.get("actions")).get("RESTORATION")
        );
        assertTrue(
            (
                (Map<?, ?>) service
                    .dashboard(
                        owner,
                        areaId,
                        moduleId,
                        LocalDateTime.now().plusDays(1).toString(),
                        null
                    )
                    .get("actions")
            ).isEmpty()
        );
    }

    @Test
    void patientAndAreaIsolation() {
        assertThrows(ResponseStatusException.class, () ->
            service.get(doctor, areaId, new ObjectId(), moduleId, false)
        );
        assertThrows(ResponseStatusException.class, () ->
            service.get(doctor, new ObjectId(), patientId, moduleId, false)
        );
    }

    @Test
    void dashboardNumbersQueuesByReferralOrderWithoutStoredTurns() {
        var olderPatient = new ObjectId();
        var receivedPatient = new ObjectId();
        var olderReferral = PatientReferral.builder()
            .moduleId(moduleId)
            .build();
        olderReferral.createId();
        org.springframework.test.util.ReflectionTestUtils.setField(
            olderReferral,
            "createdAt",
            LocalDateTime.now().minusHours(2)
        );
        var receivedReferral = PatientReferral.builder()
            .moduleId(moduleId)
            .recepted(true)
            .build();
        receivedReferral.createId();
        org.springframework.test.util.ReflectionTestUtils.setField(
            receivedReferral,
            "createdAt",
            LocalDateTime.now().minusHours(3)
        );
        registrations.save(
            PatientsInArea.builder()
                .areaId(areaId)
                .patientId(olderPatient)
                .referrals(List.of(olderReferral))
                .build()
        );
        registrations.save(
            PatientsInArea.builder()
                .areaId(areaId)
                .patientId(receivedPatient)
                .referrals(List.of(receivedReferral))
                .build()
        );
        var report = service.dashboard(owner, areaId, moduleId, null, null);
        var rows = (List<Map<String, Object>>) report.get("patients");
        assertEquals(receivedPatient.toString(), rows.get(0).get("patientId"));
        assertEquals(1, rows.get(0).get("queuePosition"));
        assertEquals(olderPatient.toString(), rows.get(1).get("patientId"));
        assertEquals(1, rows.get(1).get("queuePosition"));
        assertEquals(patientId.toString(), rows.get(2).get("patientId"));
        assertEquals(2, rows.get(2).get("queuePosition"));
        assertTrue(rows.stream().allMatch(row -> row.get("turn") == null));
        assertNull(
            registrations
                .findByAreaIdAndPatientId(areaId, olderPatient)
                .orElseThrow()
                .getTurn()
        );
    }

    @Test
    void dashboardCountsUniquePatientsRatherThanTreatedTeeth() {
        service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(0, true)
        );
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            1L,
            null,
            restoration(11),
            false
        );
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            2L,
            null,
            restoration(12),
            false
        );
        var report = service.dashboard(owner, areaId, moduleId, null, null);
        assertEquals(
            2L,
            ((Map<?, ?>) report.get("actions")).get("RESTORATION")
        );
        assertEquals(
            1,
            ((Map<?, ?>) report.get("patientsByAction")).get("RESTORATION")
        );
        var clinician = (Map<?, ?>) ((Map<?, ?>) report.get("clinicians")).get(
            doctor.toString()
        );
        assertEquals(1, clinician.get("patientCount"));
        assertEquals(
            1,
            ((Map<?, ?>) clinician.get("patientsByAction")).get("RESTORATION")
        );
        assertEquals(1, report.get("total"));
    }

    @Test
    void dashboardKeepsZeroCliniciansAndSeparatesClinicianPatients() {
        var empty = service.dashboard(owner, areaId, moduleId, null, null);
        assertEquals(
            0,
            (
                (Map<?, ?>) ((Map<?, ?>) empty.get("clinicians")).get(
                    doctor.toString()
                )
            ).get("patientCount")
        );
        service.screening(
            doctor,
            areaId,
            patientId,
            moduleId,
            screening(0, true)
        );
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            1L,
            null,
            restoration(11),
            false
        );
        service.action(
            owner,
            areaId,
            patientId,
            moduleId,
            2L,
            null,
            restoration(12),
            false
        );
        var pending = restoration(13);
        pending.setDone(false);
        service.action(
            doctor,
            areaId,
            patientId,
            moduleId,
            3L,
            null,
            pending,
            false
        );
        var report = service.dashboard(owner, areaId, moduleId, null, null);
        assertEquals(
            1,
            ((Map<?, ?>) report.get("patientsByAction")).get("RESTORATION")
        );
        assertEquals(
            2L,
            ((Map<?, ?>) report.get("actions")).get("RESTORATION")
        );
        for (var id : List.of(owner, doctor))
            assertEquals(
                1,
                (
                    (Map<?, ?>) ((Map<?, ?>) report.get("clinicians")).get(
                        id.toString()
                    )
                ).get("patientCount")
            );
    }
}
