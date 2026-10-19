package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Area.AdviceDrugData;
import four.group.jahadi.Enums.Drug.*;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.PatientDrug;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.*;
import four.group.jahadi.Repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PharmacyPrescriptionTest {
    private final ObjectId user = new ObjectId(), patient = new ObjectId(), areaId = new ObjectId(), areaDrugId = new ObjectId();
    private final AreaDrugsRepository stock = mock(AreaDrugsRepository.class);
    private final PatientsDrugRepository prescriptions = mock(PatientsDrugRepository.class);
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final DrugServiceInArea service = new DrugServiceInArea();
    private AreaDrugs areaDrug;
    private Area area;
    private Trip trip;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "areaDrugsRepository", stock);
        ReflectionTestUtils.setField(service, "patientsDrugRepository", prescriptions);
        ReflectionTestUtils.setField(service, "patientsInAreaRepository", registrations);
        ReflectionTestUtils.setField(service, "tripRepository", trips);
        areaDrug = AreaDrugs.builder().areaId(areaId).drugId(new ObjectId()).drugName("داروی نمونه").totalCount(10).reminder(10).build();
        areaDrug.setId(areaDrugId);
        area = new Area(); area.setId(areaId); area.setOwnerId(new ObjectId()); area.setPharmacyManagers(List.of(user));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        trip = Trip.builder().areas(List.of(area)).build();
        when(stock.findById(areaDrugId)).thenReturn(Optional.of(areaDrug));
        when(trips.findActiveByAreaIdAndPharmacyManager(eq(areaId), eq(user), any())).thenReturn(Optional.of(trip));
        when(registrations.existByAreaIdAndPatientId(areaId, patient)).thenReturn(true);
    }

    @Test
    void pharmacyPopulatesDeliveryAndUsageAndDeductsStockOnce() {
        LocalDateTime before = LocalDateTime.now();
        service.adviceByPharmacy(user, patient, areaDrugId, data(3));
        ArgumentCaptor<PatientDrug> saved = ArgumentCaptor.forClass(PatientDrug.class);
        verify(prescriptions).insert(saved.capture());
        PatientDrug drug = saved.getValue();
        assertEquals(user, drug.getDoctorId()); assertEquals(user, drug.getGiverId());
        assertEquals(patient, drug.getPatientId()); assertEquals(areaId, drug.getAreaId());
        assertEquals(areaDrug.getDrugId(), drug.getDrugId()); assertEquals(areaDrug.getDrugName(), drug.getDrugName());
        assertEquals(3, drug.getSuggestCount()); assertEquals(3, drug.getGiveCount()); assertTrue(drug.isDedicated());
        assertFalse(drug.getGiveAt().isBefore(before)); assertFalse(drug.getGiveAt().isAfter(LocalDateTime.now()));
        assertEquals("داروخانه", drug.getModuleName()); assertNull(drug.getModuleId());
        assertNull(drug.getGivenDrugId()); assertNull(drug.getGivenDrugName()); assertNull(drug.getGiveDescription());
        assertEquals(AmountOfUse.ONE_TAB, drug.getAmountOfUse()); assertEquals(HowToUse.WITH_FOOD, drug.getHowToUse());
        assertEquals(UseTime.ONCE_A_DAY, drug.getUseTime()); assertEquals("توضیح نمونه", drug.getDescription());
        assertEquals(7, areaDrug.getReminder()); verify(stock).save(areaDrug);
    }

    @Test
    void exactStockCanBeDelivered() {
        service.adviceByPharmacy(user, patient, areaDrugId, data(10));
        assertEquals(0, areaDrug.getReminder()); verify(prescriptions).insert(any(PatientDrug.class));
    }

    @Test
    void insufficientStockDoesNotWriteAndReleasesLock() {
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(11)));
        verify(stock, never()).save(any()); verifyNoInteractions(prescriptions);
        service.adviceByPharmacy(user, patient, areaDrugId, data(1)); assertEquals(9, areaDrug.getReminder());
    }

    @Test
    void missingPermissionOrExpiredAreaDoesNotWrite() {
        when(trips.findActiveByAreaIdAndPharmacyManager(eq(areaId), eq(user), any())).thenReturn(Optional.empty());
        assertThrows(NotAccessException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(1)));
        verify(stock, never()).save(any()); verifyNoInteractions(prescriptions, registrations);
    }

    @Test
    void anotherAreasStockChecksPermissionInThatArea() {
        areaDrug.setAreaId(new ObjectId());
        assertThrows(NotAccessException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(1)));
        verify(stock, never()).save(any()); verifyNoInteractions(prescriptions);
    }

    @Test
    void stoppedAreaAndPatientRegisteredElsewhereAreRejected() {
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(2), LocalDateTime.now().minusHours(1))));
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(1)));
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        when(registrations.existByAreaIdAndPatientId(areaId, patient)).thenReturn(false);
        assertThrows(InvalidFieldsException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(1)));
        verify(stock, never()).save(any()); verifyNoInteractions(prescriptions);
    }

    @Test
    void insertionFailureRestoresStockAndAllowsAnotherSave() {
        RuntimeException failure = new RuntimeException("synthetic insertion failure");
        when(prescriptions.insert(any(PatientDrug.class))).thenThrow(failure).thenAnswer(call -> call.getArgument(0));
        assertSame(failure, assertThrows(RuntimeException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(3))));
        assertEquals(10, areaDrug.getReminder());
        service.adviceByPharmacy(user, patient, areaDrugId, data(2));
        assertEquals(8, areaDrug.getReminder()); verify(stock, times(3)).save(areaDrug);
    }

    @Test
    void stockSaveFailureDoesNotInsertAndReleasesLock() {
        when(stock.save(any(AreaDrugs.class))).thenThrow(new RuntimeException("synthetic stock failure")).thenAnswer(call -> call.getArgument(0));
        assertThrows(RuntimeException.class, () -> service.adviceByPharmacy(user, patient, areaDrugId, data(3)));
        verifyNoInteractions(prescriptions);
        areaDrug.setReminder(10);
        service.adviceByPharmacy(user, patient, areaDrugId, data(2)); assertEquals(8, areaDrug.getReminder());
    }

    @Test
    void competingRequestsCannotOverdrawStockWithinServiceLock() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<Boolean> attempt = () -> {
                start.await();
                try { service.adviceByPharmacy(user, patient, areaDrugId, data(7)); return true; }
                catch (InvalidFieldsException insufficientStock) { return false; }
            };
            Future<Boolean> first = executor.submit(attempt), second = executor.submit(attempt);
            start.countDown();
            assertNotEquals(first.get(3, TimeUnit.SECONDS), second.get(3, TimeUnit.SECONDS));
            assertEquals(3, areaDrug.getReminder()); verify(prescriptions).insert(any(PatientDrug.class));
        } finally { executor.shutdownNow(); }
    }

    @Test
    void doctorsStillCreatePendingPrescriptionsWithoutChangingStock() {
        ObjectId module = new ObjectId();
        area.setModules(List.of(ModuleInArea.builder().moduleId(module).moduleName("پزشکی").members(List.of(user)).build()));
        when(trips.findByAreaIdAndResponsibleIdAndModuleId(areaId, user, module)).thenReturn(Optional.of(trip));
        service.advice(user, patient, module, areaDrugId, data(3));
        ArgumentCaptor<PatientDrug> saved = ArgumentCaptor.forClass(PatientDrug.class);
        verify(prescriptions).insert(saved.capture());
        assertEquals(module, saved.getValue().getModuleId()); assertFalse(saved.getValue().isDedicated());
        assertNull(saved.getValue().getGiverId()); assertNull(saved.getValue().getGiveAt()); assertNull(saved.getValue().getGiveCount());
        assertEquals(10, areaDrug.getReminder()); verify(stock, never()).save(any());
    }

    private AdviceDrugData data(int amount) {
        AdviceDrugData data = new AdviceDrugData(); data.setAmount(amount); data.setAmountOfUse(AmountOfUse.ONE_TAB);
        data.setHowToUse(HowToUse.WITH_FOOD); data.setUseTime(UseTime.ONCE_A_DAY); data.setDescription("توضیح نمونه"); return data;
    }
}
