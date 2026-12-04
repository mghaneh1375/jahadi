package four.group.jahadi.Service.Area;

import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Area.PatientExperiment;
import four.group.jahadi.Models.Area.PatientForm;
import four.group.jahadi.Models.Area.PatientJoinArea;
import four.group.jahadi.Models.Area.PatientReferral;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Service.ExcelService;
import four.group.jahadi.Service.GroupReportService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AreaLaboratoryReportTest {
    private static final String LAB_SHEET = "درخواست‌های آزمایشگاه";
    private final ObjectId areaId = new ObjectId();
    private final ObjectId ownerId = new ObjectId();
    private final ObjectId groupId = new ObjectId();
    private final ObjectId moduleId = new ObjectId();
    private final ObjectId otherModuleId = new ObjectId();
    private final ObjectId doctorId = new ObjectId();
    private final ObjectId otherDoctorId = new ObjectId();
    private final TripRepository trips = mock(TripRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final GroupReportService groups = mock(GroupReportService.class);
    private final ReportServiceInArea service = new ReportServiceInArea(trips, modules, users, registrations,
            mock(PatientsDrugRepository.class), new ExcelService(), mock(PatientRepository.class), groups);
    private Area area;
    private Trip trip;

    @BeforeEach
    void setUp() {
        area = new Area();
        area.setId(areaId);
        area.setOwnerId(ownerId);
        area.setModules(List.of(assignment(moduleId, "پزشک عمومی"), assignment(otherModuleId, "مامایی")));
        trip = Trip.builder().areas(List.of(area)).build();
        when(trips.findByAreaId(areaId)).thenReturn(Optional.of(trip));
        when(modules.findById(any())).thenAnswer(call -> {
            Module module = new Module();
            module.setId(call.getArgument(0));
            module.setSubModules(List.of());
            module.setCanSuggestExperiment(true);
            return Optional.of(module);
        });
        when(users.findJustNameByIdsIn(anyList())).thenReturn(List.of(
                doctor(doctorId, "پزشک آزمایشی اول"), doctor(otherDoctorId, "پزشک آزمایشی دوم")));
    }

    @Test
    void aggregatesEveryRecordedRequestWithoutRequiringFormsOrReception() throws Exception {
        PatientExperiment first = request(doctorId, Experiment.CBC, "علت آزمایشی اول");
        PatientExperiment repeated = request(otherDoctorId, Experiment.CBC, "درخواست مجدد");
        PatientReferral oldReferral = referral(moduleId, first);
        oldReferral.setRecepted(true);
        PatientReferral currentReferral = referral(moduleId, repeated);
        PatientReferral otherModule = referral(otherModuleId, request(otherDoctorId, Experiment.TSH, "بررسی دوم"));
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(
                registration("بیمار آزمایشی اول", oldReferral, currentReferral, otherModule),
                registration("بیمار آزمایشی دوم", referral(otherModuleId, request(doctorId, Experiment.UA, "بررسی سوم")))));

        try (Workbook workbook = export(null)) {
            assertEquals(5, workbook.getNumberOfSheets());
            assertEquals("پذیرش", workbook.getSheetName(0));
            assertEquals("آموزش کودکان", workbook.getSheetName(1));
            assertEquals("پزشک عمومی", workbook.getSheetName(2));
            assertEquals("مامایی", workbook.getSheetName(3));
            assertEquals(LAB_SHEET, workbook.getSheetName(4));
            Sheet sheet = workbook.getSheet(LAB_SHEET);
            assertTrue(sheet.isRightToLeft());
            assertEquals(5, sheet.getPhysicalNumberOfRows());
            assertRow(sheet.getRow(0), "نام بیمار", "کدملی/اتباع بیمار", "شماره پرونده", "شماره همراه",
                    "نام آزمایش", "بخش درخواست‌کننده", "پزشک درخواست‌کننده", "زمان درخواست", "علت درخواست");
            assertTrue(workbook.getFontAt(sheet.getRow(0).getCell(0).getCellStyle().getFontIndex()).getBold());
            assertRow(sheet.getRow(1), "بیمار آزمایشی اول", "0000123456", "TEST-001", "00000000000", "CBC",
                    "پزشک عمومی", "پزشک آزمایشی اول", "1405/1/1 - 10:30", "علت آزمایشی اول");
            assertEquals("CBC", value(sheet, 2, 4));
            assertEquals("پزشک آزمایشی دوم", value(sheet, 2, 6));
            assertEquals("مامایی", value(sheet, 3, 5));
            assertEquals("TSH", value(sheet, 3, 4));
            assertEquals("بیمار آزمایشی دوم", value(sheet, 4, 0));
            assertEquals("UA", value(sheet, 4, 4));
        }
        verify(users).findJustNameByIdsIn(argThat(ids -> new HashSet<>(ids).equals(
                new HashSet<>(List.of(doctorId, otherDoctorId)))));
        verify(modules, never()).findByIds(anyList());
        verify(registrations).findPatientsByAreaId(areaId);
        verifyNoMoreInteractions(registrations);
    }

    @Test
    void sharesTheBatchedDoctorLookupWithExistingForms() throws Exception {
        ObjectId formDoctorId = new ObjectId();
        PatientReferral referral = referral(moduleId, request(doctorId, Experiment.FBS, "بررسی"));
        referral.setForms(List.of(PatientForm.builder().doctorId(formDoctorId).build()));
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(registration("بیمار آزمایشی", referral)));
        try (Workbook workbook = export(null)) {
            assertEquals(2, workbook.getSheet(LAB_SHEET).getPhysicalNumberOfRows());
        }
        verify(users).findJustNameByIdsIn(argThat(ids -> new HashSet<>(ids).equals(
                new HashSet<>(List.of(doctorId, formDoctorId)))));
    }

    @Test
    void producesOnlyHeadersWhenNoRequestsAreRecorded() throws Exception {
        PatientReferral empty = referral(moduleId);
        PatientReferral absent = new PatientReferral();
        absent.setModuleId(otherModuleId);
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(
                registration("بیمار آزمایشی", empty, absent),
                PatientJoinArea.builder().patientInfo(patient("بدون ارجاع")).build()));
        try (Workbook workbook = export(null)) {
            assertEquals(1, workbook.getSheet(LAB_SHEET).getPhysicalNumberOfRows());
        }
        verifyNoInteractions(users);
        verify(modules, never()).findByIds(anyList());
    }

    @Test
    void producesTheSheetForAnAreaWithNoPatients() throws Exception {
        try (Workbook workbook = export(null)) {
            assertEquals(1, workbook.getSheet(LAB_SHEET).getPhysicalNumberOfRows());
        }
    }

    @Test
    void leavesMissingOptionalFieldsAndDanglingNamesBlankWithoutDroppingRequests() throws Exception {
        ObjectId missingModuleId = new ObjectId();
        PatientExperiment missingNames = request(new ObjectId(), Experiment.CBC, null);
        PatientExperiment legacy = new PatientExperiment();
        PatientJoinArea record = registration("بیمار آزمایشی", referral(missingModuleId, missingNames, legacy),
                referral(null, request(null, Experiment.UA, "بدون بخش")));
        record.getPatientInfo().setIdentifier(null);
        record.getPatientInfo().setPhone(null);
        record.getPatientInfo().setPatientNo(null);
        when(users.findJustNameByIdsIn(anyList())).thenReturn(List.of());
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(record));
        try (Workbook workbook = export(null)) {
            Sheet sheet = workbook.getSheet(LAB_SHEET);
            assertEquals(4, sheet.getPhysicalNumberOfRows());
            assertRow(sheet.getRow(1), "بیمار آزمایشی", "", "", "", "CBC", "", "", "1405/1/1 - 10:30", "");
            assertRow(sheet.getRow(2), "بیمار آزمایشی", "", "", "", "", "", "", "", "");
            assertRow(sheet.getRow(3), "بیمار آزمایشی", "", "", "", "UA", "", "", "1405/1/1 - 10:30", "بدون بخش");
        }
        verify(users).findJustNameByIdsIn(argThat(ids -> ids.size() == 1 && !ids.contains(null)));
        verify(modules).findByIds(List.of(missingModuleId));
    }

    @Test
    void resolvesHistoricalModulesInOneBatchEvenWhenTheyAreNoLongerAssignedToTheArea() throws Exception {
        ObjectId historicalModuleId = new ObjectId();
        ObjectId secondHistoricalModuleId = new ObjectId();
        Module historical = Module.builder().name("بخش سابق اول").build();
        historical.setId(historicalModuleId);
        Module secondHistorical = Module.builder().name("بخش سابق دوم").build();
        secondHistorical.setId(secondHistoricalModuleId);
        when(modules.findByIds(anyList())).thenReturn(List.of(historical, secondHistorical));
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(registration("بیمار آزمایشی",
                referral(historicalModuleId, request(doctorId, Experiment.CBC, "اول")),
                referral(secondHistoricalModuleId, request(doctorId, Experiment.TSH, "دوم")),
                referral(historicalModuleId, request(doctorId, Experiment.UA, "سوم")))));
        try (Workbook workbook = export(null)) {
            Sheet sheet = workbook.getSheet(LAB_SHEET);
            assertEquals("بخش سابق اول", value(sheet, 1, 5));
            assertEquals("بخش سابق دوم", value(sheet, 2, 5));
            assertEquals("بخش سابق اول", value(sheet, 3, 5));
        }
        verify(modules).findByIds(argThat(ids -> new HashSet<>(ids).equals(
                new HashSet<>(List.of(historicalModuleId, secondHistoricalModuleId)))));
    }

    @Test
    void appendsANumericSuffixWhenModuleSheetsAlreadyUseTheLaboratorySheetName() throws Exception {
        area.setModules(List.of(assignment(moduleId, LAB_SHEET), assignment(otherModuleId, LAB_SHEET + " (2)")));
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(
                registration("بیمار آزمایشی", referral(moduleId, request(doctorId, Experiment.CBC, "بررسی")))));
        try (Workbook workbook = export(null)) {
            assertEquals(5, workbook.getNumberOfSheets());
            assertEquals(LAB_SHEET + " (3)", workbook.getSheetName(4));
            assertEquals(2, workbook.getSheet(LAB_SHEET + " (3)").getPhysicalNumberOfRows());
            assertFalse(workbook.getSheet(LAB_SHEET).isRightToLeft());
            assertFalse(workbook.getSheet(LAB_SHEET + " (2)").isRightToLeft());
        }
    }

    @Test
    void keepsModuleOnlyExportsWithoutTheAggregateSheetOrLaboratoryDoctorLookup() throws Exception {
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(
                registration("بیمار آزمایشی", referral(moduleId, request(doctorId, Experiment.CBC, "بررسی")))));
        try (Workbook workbook = export(moduleId)) {
            assertEquals(1, workbook.getNumberOfSheets());
            assertEquals("پزشک عمومی", workbook.getSheetName(0));
            assertNull(workbook.getSheet(LAB_SHEET));
        }
        verifyNoInteractions(users);
        verify(modules, never()).findByIds(anyList());
    }

    @Test
    void retainsOwnerAndGroupAccessToTheFullWorkbook() throws Exception {
        when(trips.findByAreaIdAndOwnerId(areaId, ownerId)).thenReturn(Optional.of(trip));
        when(trips.findByGroupIdAndAreaId(groupId, areaId)).thenReturn(Optional.of(trip));
        for (boolean groupAccess : List.of(false, true)) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            service.getAreaReport(groupAccess ? groupId : ownerId, groupAccess, groupId, areaId, null, response);
            try (Workbook workbook = read(response)) {
                assertNotNull(workbook.getSheet(LAB_SHEET));
            }
        }
    }

    @Test
    void rejectsUsersWithoutAreaAccessBeforeReadingAnyPatientData() {
        assertThrows(NotAccessException.class, () -> service.getAreaReport(
                new ObjectId(), false, groupId, areaId, null, new MockHttpServletResponse()));
        assertThrows(NotAccessException.class, () -> service.getAreaReport(
                new ObjectId(), true, groupId, areaId, null, new MockHttpServletResponse()));
        verifyNoInteractions(registrations, modules, users);
    }

    @Test
    void selectedModulesProduceOneWorkbookInAreaOrderWithoutUnselectedOrGlobalSheets() throws Exception {
        ObjectId thirdId = new ObjectId();
        area.setModules(List.of(assignment(moduleId, "پزشک عمومی"), assignment(otherModuleId, "مامایی"), assignment(thirdId, "سوم")));
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.getAreaReportForModules(null, false, null, areaId, List.of(thirdId, moduleId, moduleId), response);
        try (Workbook workbook = read(response)) {
            assertEquals(2, workbook.getNumberOfSheets());
            assertEquals("پزشک عمومی", workbook.getSheetName(0));
            assertEquals("سوم", workbook.getSheetName(1));
            assertNull(workbook.getSheet(LAB_SHEET));
            assertNull(workbook.getSheet("پذیرش"));
        }
        verify(modules, never()).findById(otherModuleId);
    }

    @Test
    void emptySelectionMeansAllAndInvalidModulesFailBeforePatientReads() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.getAreaReportForModules(null, false, null, areaId, List.of(), response);
        try (Workbook workbook = read(response)) {
            assertEquals(5, workbook.getNumberOfSheets());
            assertNotNull(workbook.getSheet(LAB_SHEET));
        }
        clearInvocations(registrations, modules, users);
        assertThrows(four.group.jahadi.Exception.InvalidIdException.class, () ->
                service.getAreaReportForModules(null, false, null, areaId, List.of(moduleId, new ObjectId()), new MockHttpServletResponse()));
        verifyNoInteractions(registrations, modules, users);
    }

    @Test
    void reporterFilteredExportsUseTheGroupAreaBoundary() throws Exception {
        ObjectId reporter = new ObjectId();
        when(groups.getGroupReporterUsers(groupId)).thenReturn(List.of(reporter));
        when(trips.findByGroupIdAndAreaId(groupId, areaId)).thenReturn(Optional.of(trip));
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.getAreaReportForModules(reporter, false, groupId, areaId, List.of(otherModuleId), response);
        try (Workbook workbook = read(response)) {
            assertEquals(1, workbook.getNumberOfSheets());
            assertEquals("مامایی", workbook.getSheetName(0));
        }
        clearInvocations(registrations);
        ObjectId otherArea = new ObjectId();
        assertThrows(NotAccessException.class, () -> service.getAreaReportForModules(reporter, false, groupId,
                otherArea, List.of(moduleId), new MockHttpServletResponse()));
        assertThrows(NotAccessException.class, () -> service.getAreaReportForModules(new ObjectId(), false, groupId,
                areaId, List.of(moduleId), new MockHttpServletResponse()));
        verifyNoInteractions(registrations);
    }

    private Workbook export(ObjectId wantedModuleId) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.getAreaReport(null, false, null, areaId, wantedModuleId, response);
        return read(response);
    }

    private Workbook read(MockHttpServletResponse response) throws Exception {
        assertEquals(200, response.getStatus());
        assertTrue(response.getHeader("Content-Disposition").contains("moduleReport.xlsx"));
        return WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray()));
    }

    private PatientJoinArea registration(String name, PatientReferral... referrals) {
        return PatientJoinArea.builder().patientInfo(patient(name)).referrals(Arrays.asList(referrals)).build();
    }

    private Patient patient(String name) {
        return Patient.builder().name(name).sex(Sex.FEMALE).birthDate(LocalDateTime.of(2000, 1, 1, 0, 0))
                .identifier("0000123456").patientNo("TEST-001").phone("00000000000").build();
    }

    private PatientReferral referral(ObjectId sourceModuleId, PatientExperiment... experiments) {
        return PatientReferral.builder().moduleId(sourceModuleId).experiments(Arrays.asList(experiments)).build();
    }

    private PatientExperiment request(ObjectId requestingDoctorId, Experiment experiment, String description) {
        PatientExperiment request = PatientExperiment.builder().doctorId(requestingDoctorId)
                .experiment(experiment).description(description).build();
        ReflectionTestUtils.setField(request, "createdAt", LocalDateTime.of(2026, 3, 21, 10, 30));
        return request;
    }

    private ModuleInArea assignment(ObjectId assignedModuleId, String name) {
        return ModuleInArea.builder().moduleId(assignedModuleId).moduleName(name).build();
    }

    private User doctor(ObjectId id, String name) {
        User doctor = new User();
        doctor.setId(id);
        doctor.setName(name);
        return doctor;
    }

    private String value(Sheet sheet, int row, int column) {
        return sheet.getRow(row).getCell(column).getStringCellValue();
    }

    private void assertRow(Row row, String... values) {
        assertEquals(values.length, row.getLastCellNum());
        for (int i = 0; i < values.length; i++)
            assertEquals(values[i], row.getCell(i).getStringCellValue(), "column " + i);
    }
}
