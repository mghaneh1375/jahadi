package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Patient.TrainFormData;
import four.group.jahadi.Enums.Module.Shepesh;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PatientScreeningTest {
    private final ObjectId user = new ObjectId(), areaId = new ObjectId(), patientId = new ObjectId();
    private final ObjectId basic = new ObjectId(), mental = new ObjectId(), unrelated = new ObjectId();
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final PatientServiceInArea service = new PatientServiceInArea(registrations, null, modules, null, trips, null, null, null);
    private final Area area = new Area();
    private final PatientsInArea registration = PatientsInArea.builder().areaId(areaId).patientId(patientId).trained(false).build();
    private final TrainFormData data = new TrainFormData(160, 64, Shepesh.NORMAL, true, false, "Synthetic note");

    @BeforeEach
    void setUp() {
        area.setId(areaId); area.setOwnerId(new ObjectId()); area.setTrainers(List.of(user));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        area.setModules(List.of(assignment(basic, "غربالگری پایه"), assignment(mental, "غربالگری روان"), assignment(unrelated, "Other")));
        when(trips.findActiveByAreaIdAndTrainerId(eq(areaId), eq(user), any(LocalDateTime.class)))
                .thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.of(registration));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ownerAndAssignedTrainerCanSaveMeasurementsWithoutMarkingTrainingComplete(boolean owner) {
        if (owner) { area.setOwnerId(user); area.setTrainers(List.of()); }
        service.setPatientTrainFrom(user, areaId, patientId, data);
        TrainForm saved = registration.getTrainForm();
        assertEquals(160, saved.getHeight()); assertEquals(64, saved.getWeight());
        assertEquals(25.0, saved.getBMI(), 0.0001);
        assertEquals(Shepesh.NORMAL, saved.getShepesh());
        assertTrue(saved.getRecvCulturePackage()); assertFalse(saved.getRecvShampoo());
        assertEquals("Synthetic note", saved.getDescription());
        assertFalse(registration.getTrained());
        assertNull(registration.getReferrals());
        verify(registrations).save(registration);
    }

    @Test
    void completingTrainingRefersOnlyToAssignedScreeningModulesWithoutDuplicatingPendingReferrals() {
        PatientReferral pending = PatientReferral.builder().moduleId(basic).recepted(false).desc("Keep note").build();
        registration.setReferrals(new ArrayList<>(List.of(pending)));
        service.setPatientTrainStatus(user, areaId, patientId, true);
        service.setPatientTrainStatus(user, areaId, patientId, true);
        assertTrue(registration.getTrained());
        assertEquals(List.of(basic, mental), registration.getReferrals().stream().map(PatientReferral::getModuleId).collect(Collectors.toList()));
        assertSame(pending, registration.getReferrals().get(0));
        assertEquals("Keep note", pending.getDesc());
        assertFalse(registration.getReferrals().get(1).isRecepted());
    }

    @Test
    void clearingTrainingStatusKeepsExistingClinicalMeasurementsAndReferrals() {
        service.setPatientTrainFrom(user, areaId, patientId, data);
        service.setPatientTrainStatus(user, areaId, patientId, true);
        TrainForm previous = registration.getTrainForm();
        List<PatientReferral> history = registration.getReferrals();
        service.setPatientTrainStatus(user, areaId, patientId, false);
        assertFalse(registration.getTrained());
        assertSame(previous, registration.getTrainForm());
        assertSame(history, registration.getReferrals());
    }

    @ParameterizedTest
    @ValueSource(strings = {"access", "trainer", "legacy-null-trainers", "ended", "registration"})
    void screeningUpdatesRequireTheCorrectAreaAssignmentLifecycleAndRegistration(String failure) {
        Class<? extends RuntimeException> expected = NotAccessException.class;
        switch (failure) {
            case "access": when(trips.findActiveByAreaIdAndTrainerId(eq(areaId), eq(user), any(LocalDateTime.class))).thenReturn(Optional.empty()); break;
            case "trainer": area.setTrainers(List.of()); break;
            case "legacy-null-trainers": area.setTrainers(null); break;
            case "ended": area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
                expected = InvalidFieldsException.class; break;
            default: when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.empty());
                expected = InvalidIdException.class;
        }
        assertThrows(expected, () -> service.setPatientTrainFrom(user, areaId, patientId, data));
        assertThrows(expected, () -> service.setPatientTrainStatus(user, areaId, patientId, true));
        verify(registrations, never()).save(any());
        assertNull(registration.getTrainForm());
        assertFalse(registration.getTrained());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void dentalReferralPreservesPendingAndReceivedHistoryAcrossRecompletion(boolean received) {
        ObjectId dental = new ObjectId();
        area.setModules(List.of(assignment(basic, "غربالگری پایه"), assignment(mental, "غربالگری روان"), assignment(dental, "غربالگری دندانپزشکی")));
        service.setPatientTrainStatus(user, areaId, patientId, true);
        PatientReferral referral = registration.getReferrals().get(2);
        assertFalse(referral.isRecepted());
        referral.setRecepted(received);
        service.setPatientTrainStatus(user, areaId, patientId, true);
        service.setPatientTrainStatus(user, areaId, patientId, false);
        service.setPatientTrainStatus(user, areaId, patientId, true);
        assertEquals(3, registration.getReferrals().size());
        assertSame(referral, registration.getReferrals().get(2));
        assertEquals(received, referral.isRecepted());
        verifyNoInteractions(modules);
    }

    @Test
    void unassignedDentalDefinitionIsNeverReferred() {
        service.setPatientTrainStatus(user, areaId, patientId, true);
        assertEquals(2, registration.getReferrals().size());
        verifyNoInteractions(modules);
    }

    private ModuleInArea assignment(ObjectId id, String name) {
        return ModuleInArea.builder().moduleId(id).moduleName(name).build();
    }
}
