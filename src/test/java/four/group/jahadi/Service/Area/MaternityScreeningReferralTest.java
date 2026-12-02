package four.group.jahadi.Service.Area;

import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.AreaDates;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Area.PatientReferral;
import four.group.jahadi.Models.Area.PatientsInArea;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MaternityScreeningReferralTest {
    private final ObjectId userId = new ObjectId(), areaId = new ObjectId(), patientId = new ObjectId();
    private final ObjectId sourceId = new ObjectId(), subModuleId = new ObjectId();
    private final ObjectId maternityId = new ObjectId(), specialistId = new ObjectId();
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final PatientServiceInArea service = new PatientServiceInArea(
            registrations, null, modules, null, trips, null, null, null);
    private Module source;
    private SubModule screening;
    private Area area;
    private PatientsInArea registration;

    @BeforeEach
    void setUp() {
        screening = SubModule.builder().id(subModuleId).name("غربالگری مامایی")
                .isReferral(true).referTo(specialistId).build();
        source = Module.builder().name("غربالگری پایه").subModules(List.of(screening)).build();
        source.setId(sourceId);
        when(modules.findById(sourceId)).thenReturn(Optional.of(source));
        when(modules.findByName("مامایی")).thenReturn(module(maternityId));
        when(modules.findByName("متخصص زنان")).thenReturn(module(specialistId));

        area = new Area();
        area.setId(areaId);
        area.setOwnerId(new ObjectId());
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        area.setModules(List.of(assignment(sourceId), assignment(maternityId), assignment(specialistId)));
        when(trips.findByAreaIdAndResponsibleId(areaId, userId))
                .thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));

        registration = PatientsInArea.builder().areaId(areaId).patientId(patientId)
                .referrals(new ArrayList<>(List.of(referral(sourceId, false)))).build();
        when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.of(registration));
    }

    @Test
    void standaloneDentalScreeningTargetsAssignedDentistryAndKeepsItWaiting() {
        source.setSemanticKey("DENTAL_SCREENING");
        source.setName("غربالگری دندانپزشکی");
        screening.setName("غربالگری دندانپزشکی");
        refer();
        assertEquals(List.of(sourceId, specialistId), referralModuleIds());
        assertFalse(registration.getReferrals().get(1).isRecepted());
        refer();
        assertEquals(2, registration.getReferrals().size());
    }

    @Test
    void standaloneDentalReferralRejectsUnassignedDestination() {
        source.setSemanticKey("DENTAL_SCREENING");
        source.setName("غربالگری دندانپزشکی");
        area.setModules(List.of(assignment(sourceId)));
        assertThrows(InvalidFieldsException.class, this::refer);
        verify(registrations, never()).save(any());
    }

    @Test
    void createsBothReferralsWithServerMetadataAndSavesTheRegistrationOnce() {
        refer();

        assertEquals(List.of(sourceId, maternityId, specialistId), referralModuleIds());
        for (PatientReferral added : registration.getReferrals().subList(1, 3)) {
            assertNotNull(added.getId());
            assertEquals(userId, added.getReferBy());
            assertFalse(added.isRecepted());
            assertNull(added.getDesc());
        }
        verify(registrations).save(registration);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void refersOnlyToTheDestinationAssignedToThisArea(boolean maternityAvailable) {
        ObjectId available = maternityAvailable ? maternityId : specialistId;
        area.setModules(List.of(assignment(sourceId), assignment(available)));

        refer();

        assertEquals(List.of(sourceId, available), referralModuleIds());
        verify(registrations).save(registration);
    }

    @Test
    void doesNotSaveWhenNeitherDestinationIsAssigned() {
        area.setModules(List.of(assignment(sourceId)));

        refer();

        assertEquals(List.of(sourceId), referralModuleIds());
        verify(registrations, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void missingModuleDefinitionsDoNotPreventReferralToTheOtherDestination(boolean maternityMissing) {
        when(modules.findByName(maternityMissing ? "مامایی" : "متخصص زنان")).thenReturn(null);

        refer();

        assertEquals(List.of(sourceId, maternityMissing ? specialistId : maternityId), referralModuleIds());
        verify(registrations).save(registration);
    }

    @Test
    void missingDestinationDefinitionsRemainANoOp() {
        when(modules.findByName("مامایی")).thenReturn(null);
        when(modules.findByName("متخصص زنان")).thenReturn(null);

        refer();

        assertEquals(List.of(sourceId), referralModuleIds());
        verify(registrations, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void preservesAnOutstandingReferralAndCreatesOnlyTheMissingOne(boolean maternityPending) {
        PatientReferral pending = referral(maternityPending ? maternityId : specialistId, false);
        pending.setDesc("یادداشت قبلی");
        registration.getReferrals().add(pending);

        refer();

        assertEquals(3, registration.getReferrals().size());
        assertEquals(1, referralModuleIds().stream().filter(maternityId::equals).count());
        assertEquals(1, referralModuleIds().stream().filter(specialistId::equals).count());
        assertSame(pending, registration.getReferrals().get(1));
        assertEquals("یادداشت قبلی", pending.getDesc());
    }

    @Test
    void repeatedClicksDoNotDuplicateOutstandingReferrals() {
        refer();
        refer();

        assertEquals(List.of(sourceId, maternityId, specialistId), referralModuleIds());
    }

    @Test
    void permitsNewReferralsAfterReceptionWithoutReplacingHistory() {
        PatientReferral previousMaternity = referral(maternityId, true);
        PatientReferral previousSpecialist = referral(specialistId, true);
        registration.getReferrals().addAll(List.of(previousMaternity, previousSpecialist));

        refer();

        assertEquals(List.of(sourceId, maternityId, specialistId, maternityId, specialistId), referralModuleIds());
        assertSame(previousMaternity, registration.getReferrals().get(1));
        assertSame(previousSpecialist, registration.getReferrals().get(2));
        assertTrue(previousMaternity.isRecepted());
        assertTrue(previousSpecialist.isRecepted());
        assertFalse(registration.getReferrals().get(3).isRecepted());
        assertFalse(registration.getReferrals().get(4).isRecepted());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void otherModulesAndSubModulesKeepTheirConfiguredSingleDestination(boolean differentModule) {
        if (differentModule) source.setName("غربالگری دیگر");
        else screening.setName("غربالگری عمومی");

        refer();

        assertEquals(List.of(sourceId, specialistId), referralModuleIds());
        verify(modules, never()).findByName(anyString());
        verify(registrations).save(registration);
    }

    @Test
    void ordinaryReferralToAnUnassignedModuleRemainsANoOp() {
        screening.setName("غربالگری عمومی");
        area.setModules(List.of(assignment(sourceId), assignment(maternityId)));

        refer();

        assertEquals(List.of(sourceId), referralModuleIds());
        verify(registrations, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"trip-access", "module-access", "stopped-area", "registration", "source-referral", "referral-disabled"})
    void existingAccessRegistrationAndLifecycleChecksRunBeforeResolvingDestinations(String failure) {
        Class<? extends RuntimeException> expected;
        switch (failure) {
            case "trip-access":
                when(trips.findByAreaIdAndResponsibleId(areaId, userId)).thenReturn(Optional.empty());
                expected = NotAccessException.class;
                break;
            case "module-access":
                area.getModules().get(0).setMembers(List.of());
                expected = NotAccessException.class;
                break;
            case "stopped-area":
                area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
                expected = InvalidFieldsException.class;
                break;
            case "registration":
                when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.empty());
                expected = InvalidIdException.class;
                break;
            case "source-referral":
                registration.getReferrals().clear();
                expected = NotAccessException.class;
                break;
            default:
                screening.setReferral(false);
                expected = InvalidFieldsException.class;
        }

        assertThrows(expected, this::refer);
        verify(modules, never()).findByName(anyString());
        verify(registrations, never()).save(any());
    }

    private void refer() {
        service.addReferralForPatientBySubModule(userId, areaId, patientId, sourceId, subModuleId, false);
    }

    private List<ObjectId> referralModuleIds() {
        return registration.getReferrals().stream().map(PatientReferral::getModuleId).collect(Collectors.toList());
    }

    private Module module(ObjectId id) {
        Module module = new Module();
        module.setId(id);
        return module;
    }

    private ModuleInArea assignment(ObjectId moduleId) {
        return ModuleInArea.builder().id(new ObjectId()).moduleId(moduleId).members(List.of(userId)).build();
    }

    private PatientReferral referral(ObjectId moduleId, boolean recepted) {
        PatientReferral referral = PatientReferral.builder().moduleId(moduleId).recepted(recepted).build();
        referral.createId();
        return referral;
    }
}
