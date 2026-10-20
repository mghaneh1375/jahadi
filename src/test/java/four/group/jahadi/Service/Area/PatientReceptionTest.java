package four.group.jahadi.Service.Area;

import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Trip;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PatientReceptionTest {
    private final ObjectId user = new ObjectId(), areaId = new ObjectId(), moduleId = new ObjectId(), patient = new ObjectId();
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final PatientServiceInArea service = new PatientServiceInArea(registrations, null, null, null, trips, null, null, null);
    private final Area area = new Area();
    private final ModuleInArea assignment = ModuleInArea.builder().moduleId(moduleId).members(List.of(user)).build();
    private final PatientReferral current = PatientReferral.builder().moduleId(moduleId).recepted(false).build();
    private PatientsInArea registration;

    @BeforeEach
    void setUp() {
        area.setId(areaId);
        area.setOwnerId(new ObjectId());
        area.setModules(List.of(assignment));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId, user, moduleId))
                .thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        registration = PatientsInArea.builder().areaId(areaId).patientId(patient)
                .referrals(new ArrayList<>(List.of(current))).build();
        when(registrations.findByAreaIdAndPatientId(areaId, patient)).thenReturn(Optional.of(registration));
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "doctor", "secretary"})
    void permittedUsersCanReceiveThePatientWithAServerTimestamp(String role) {
        if (role.equals("owner")) area.setOwnerId(user);
        if (role.equals("secretary")) {
            assignment.setMembers(List.of());
            assignment.setSecretaries(List.of(user));
        }
        LocalDateTime before = LocalDateTime.now();
        receive(true);
        assertTrue(current.isRecepted());
        assertFalse(current.getReceptedAt().isBefore(before));
        assertFalse(current.getReceptedAt().isAfter(LocalDateTime.now()));
        verify(registrations).save(registration);
    }

    @Test
    void receptionAndStatusUseTheLatestReferralForTheRequestedModule() {
        PatientReferral historical = PatientReferral.builder().moduleId(moduleId).recepted(true).build();
        PatientReferral otherModule = PatientReferral.builder().moduleId(new ObjectId()).recepted(false).build();
        registration.setReferrals(List.of(historical, current, otherModule));
        assertFalse(service.getReceptionStatusOfPatient(areaId, moduleId, patient));
        receive(true);
        assertTrue(service.getReceptionStatusOfPatient(areaId, moduleId, patient));
        assertTrue(historical.isRecepted());
        assertNull(historical.getReceptedAt());
        assertFalse(otherModule.isRecepted());
        assertNull(otherModule.getReceptedAt());
    }

    @Test
    void cancellingReceptionKeepsTheRecordedReceptionTime() {
        LocalDateTime previous = LocalDateTime.of(2026, 1, 1, 12, 0);
        current.setRecepted(true);
        current.setReceptedAt(previous);
        receive(false);
        assertFalse(current.isRecepted());
        assertEquals(previous, current.getReceptedAt());
        verify(registrations).save(registration);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-referrals", "empty-referrals", "other-module"})
    void absentReferralsReadAsFalseAndCannotBeReceived(String state) {
        registration.setReferrals(state.equals("no-referrals") ? null : state.equals("empty-referrals") ? List.of()
                : List.of(PatientReferral.builder().moduleId(new ObjectId()).build()));
        assertFalse(service.getReceptionStatusOfPatient(areaId, moduleId, patient));
        assertThrows(InvalidIdException.class, () -> receive(true));
        verify(registrations, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"access", "membership", "ended", "registration"})
    void failedAccessLifecycleAndRegistrationChecksNeverSave(String failure) {
        Class<? extends RuntimeException> expected;
        switch (failure) {
            case "access":
                when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId, user, moduleId)).thenReturn(Optional.empty());
                expected = NotAccessException.class; break;
            case "membership": assignment.setMembers(List.of()); expected = NotAccessException.class; break;
            case "ended":
                area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
                expected = InvalidFieldsException.class; break;
            default:
                when(registrations.findByAreaIdAndPatientId(areaId, patient)).thenReturn(Optional.empty());
                expected = InvalidIdException.class;
        }
        assertThrows(expected, () -> receive(true));
        assertFalse(current.isRecepted());
        verify(registrations, never()).save(any());
    }

    private void receive(boolean received) {
        service.setReceptionStatusOfPatient(user, areaId, moduleId, patient, received);
    }
}
