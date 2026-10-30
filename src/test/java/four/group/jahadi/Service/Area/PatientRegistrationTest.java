package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Patient.PatientData;
import four.group.jahadi.Enums.*;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Service.SerialNumberService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PatientRegistrationTest {
    private final ObjectId user = new ObjectId(), areaId = new ObjectId(), patientId = new ObjectId();
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final PatientRepository patients = mock(PatientRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final SerialNumberService serials = mock(SerialNumberService.class);
    private final PatientServiceInArea service = new PatientServiceInArea(registrations, null, null, patients, trips, null, null, serials);
    private final Patient patient = Patient.builder().ageType(AgeType.ADULT).name("Synthetic patient").build();
    private final Area area = new Area();
    private final PatientData data = new PatientData();

    @BeforeEach
    void setUp() {
        area.setId(areaId); area.setOwnerId(user); area.setSerialPrefix("TEST");
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        when(trips.findActiveByAreaIdAndDispatcherId(eq(areaId), eq(user), any(LocalDateTime.class)))
                .thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        patient.setId(patientId);
        when(patients.findById(patientId)).thenReturn(Optional.of(patient));
        when(registrations.insert(any(PatientsInArea.class))).thenAnswer(invocation -> {
            PatientsInArea value = invocation.getArgument(0);
            value.createId(); return value;
        });
        when(patients.insert(any(Patient.class))).thenAnswer(invocation -> {
            Patient value = invocation.getArgument(0);
            value.createId(); return value;
        });
        when(serials.generate("TEST", areaId.toHexString(), 4)).thenReturn("TEST0001");
        data.setName("Synthetic patient"); data.setFatherName("Synthetic parent");
        data.setSex(Sex.FEMALE); data.setIdentifierType(IdentifierType.SRG);
        data.setIdentifier("123456789"); data.setPhone("09120000000"); data.setInsurance(Insurance.NONE);
        data.setBirthDate(946684800000L); data.setJob("Synthetic job");
    }

    @Test
    void creationDerivesCategoryWithoutAnAgeTypeInput() {
        assertEquals(AgeType.ADULT, service.createPatientAndAddToRegion(user, areaId, data).getBody().getPatientInfo().getAgeType());
    }

    @Test
    void repeatReceptionRefreshesStaleCategory() {
        patient.setBirthDate(java.time.LocalDate.of(2000, 1, 1).atStartOfDay());
        patient.setAgeType(AgeType.CHILD);
        assertEquals(AgeType.ADULT, service.addPatientToRegion(user, areaId, patientId).getBody().getPatientInfo().getAgeType());
        verify(patients).save(patient);
    }

    @Test
    void editDerivesCategoryFromBirthday() {
        data.setBirthDate(java.time.LocalDate.now(four.group.jahadi.Utility.Utility.tehranZoneId).minusYears(5)
                .atStartOfDay(four.group.jahadi.Utility.Utility.tehranZoneId).toInstant().toEpochMilli());
        assertSame(patient, service.updatePatient(patientId, user, areaId, data));
        assertEquals(AgeType.CHILD, patient.getAgeType());
        verify(patients).save(patient);
    }

    @Test
    void createsGlobalIdentityAndAnUntrainedRegistrationInTheRequestedArea() {
        PatientJoinArea response = service.createPatientAndAddToRegion(user, areaId, data).getBody();
        ArgumentCaptor<Patient> identity = ArgumentCaptor.forClass(Patient.class);
        verify(patients).insert(identity.capture());
        Patient created = identity.getValue();
        assertEquals(data.getName(), created.getName()); assertEquals(data.getFatherName(), created.getFatherName());
        assertEquals(data.getIdentifier(), created.getIdentifier()); assertEquals(data.getIdentifierType(), created.getIdentifierType());
        assertEquals(data.getSex(), created.getSex()); assertEquals(AgeType.ADULT, created.getAgeType());
        assertEquals(data.getInsurance(), created.getInsurance()); assertEquals(data.getPhone(), created.getPhone());
        assertEquals(data.getJob(), created.getJob()); assertNotNull(created.getBirthDate());
        assertEquals("TEST0001", created.getPatientNo());
        ArgumentCaptor<PatientsInArea> link = ArgumentCaptor.forClass(PatientsInArea.class);
        verify(registrations).insert(link.capture());
        assertEquals(areaId, link.getValue().getAreaId());
        assertEquals(created.getId(), link.getValue().getPatientId());
        assertFalse(link.getValue().getTrained());
        assertNotNull(response);
        assertEquals(link.getValue().getId(), response.getId());
        assertSame(created, response.getPatientInfo());
        assertFalse(response.getTrained());
    }

    @Test
    void existingIdentityGetsAnAreaRegistrationWithoutCreatingAnotherIdentity() {
        PatientJoinArea response = service.addPatientToRegion(user, areaId, patientId).getBody();
        ArgumentCaptor<PatientsInArea> link = ArgumentCaptor.forClass(PatientsInArea.class);
        verify(registrations).insert(link.capture());
        assertEquals(patientId, link.getValue().getPatientId());
        assertEquals(areaId, link.getValue().getAreaId());
        assertEquals(link.getValue().getId(), response.getId());
        assertSame(patient, response.getPatientInfo());
        verify(patients, never()).insert(any(Patient.class));
        verifyNoInteractions(serials);
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", "false", "legacy-null"})
    void repeatRegistrationPreservesTheExistingRecordAndTrainingState(String state) {
        PatientsInArea existing = PatientsInArea.builder().patientId(patientId).areaId(areaId)
                .trained(state.equals("legacy-null") ? null : Boolean.valueOf(state)).build();
        existing.createId();
        ReflectionTestUtils.setField(existing, "createdAt", LocalDateTime.of(2025, 1, 1, 10, 0));
        when(registrations.findByAreaIdAndPatientId(areaId, patientId)).thenReturn(Optional.of(existing));
        PatientJoinArea response = service.addPatientToRegion(user, areaId, patientId).getBody();
        assertEquals(existing.getId(), response.getId());
        assertEquals(existing.getCreatedAt(), response.getCreatedAt());
        assertEquals(state.equals("true"), response.getTrained());
        verify(registrations, never()).insert(any(PatientsInArea.class));
        verify(registrations, never()).save(any());
    }

    @Test
    void duplicateIdentityIsRejectedBeforeAllocatingASerialOrInserting() {
        when(patients.countByIdentifierAndIdentifierType(data.getIdentifier(), data.getIdentifierType())).thenReturn(1);
        assertThrows(InvalidFieldsException.class, () -> service.createPatientAndAddToRegion(user, areaId, data));
        verify(patients, never()).insert(any(Patient.class));
        verifyNoInteractions(registrations, serials);
    }

    @Test
    void stoppedReceptionRejectsNewIdentityCreation() {
        area.setStopReception(true);
        assertThrows(InvalidFieldsException.class, () -> service.createPatientAndAddToRegion(user, areaId, data));
        verifyNoInteractions(patients, registrations, serials);
    }

    @Test
    void unknownPatientCannotBeRegistered() {
        when(patients.findById(patientId)).thenReturn(Optional.empty());
        assertThrows(InvalidIdException.class, () -> service.addPatientToRegion(user, areaId, patientId));
        verifyNoInteractions(registrations);
    }

    @ParameterizedTest
    @ValueSource(strings = {"access", "ended", "future", "empty-history"})
    void bothRegistrationEntryPointsEnforceAccessAndAreaLifecycle(String failure) {
        Class<? extends RuntimeException> expected = InvalidFieldsException.class;
        if (failure.equals("access")) {
            when(trips.findActiveByAreaIdAndDispatcherId(eq(areaId), eq(user), any(LocalDateTime.class))).thenReturn(Optional.empty());
            expected = NotAccessException.class;
        } else if (failure.equals("empty-history")) area.setDates(List.of());
        else if (failure.equals("future")) area.setDates(List.of(new AreaDates(LocalDateTime.now().plusHours(1), null)));
        else area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now())));
        assertThrows(expected, () -> service.createPatientAndAddToRegion(user, areaId, data));
        assertThrows(expected, () -> service.addPatientToRegion(user, areaId, patientId));
        verifyNoInteractions(patients, registrations, serials);
    }
}
