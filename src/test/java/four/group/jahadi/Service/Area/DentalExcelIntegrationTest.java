package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.*;
import four.group.jahadi.Service.*;
import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

class DentalExcelIntegrationTest {

    @Test
    void includesDedicatedDataInAreaAndModuleDownloadsWithoutDynamicForms()
        throws Exception {
        var areaId = new ObjectId();
        var moduleId = new ObjectId();
        var patientId = new ObjectId();
        var registrationId = new ObjectId();
        var trips = mock(TripRepository.class);
        var modules = mock(ModuleRepository.class);
        var users = mock(UserRepository.class);
        var registrations = mock(PatientsInAreaRepository.class);
        var drugs = mock(PatientsDrugRepository.class);
        var mongo = mock(MongoTemplate.class);
        var patients = mock(PatientRepository.class);
        var reports = new ReportServiceInArea(
            trips,
            modules,
            users,
            registrations,
            drugs,
            new ExcelService(),
            patients,
            mock(GroupReportService.class)
        );
        ReflectionTestUtils.setField(
            reports,
            "dentalExcelWriter",
            new DentalExcelWriter()
        );
        ReflectionTestUtils.setField(reports, "dentalMongo", mongo);
        var area = Area.builder()
            .id(areaId)
            .name("Synthetic area")
            .modules(
                List.of(
                    ModuleInArea.builder()
                        .moduleId(moduleId)
                        .moduleName("دندانپزشکی")
                        .build()
                )
            )
            .build();
        var trip = Trip.builder()
            .name("Synthetic trip")
            .areas(List.of(area))
            .build();
        when(trips.findByAreaId(areaId)).thenReturn(Optional.of(trip));
        var module = Module.builder()
            .name("دندانپزشکی")
            .kind("DENTAL")
            .subModules(Collections.emptyList())
            .build();
        module.setId(moduleId);
        when(modules.findById(moduleId)).thenReturn(Optional.of(module));
        var patient = Patient.builder()
            .name("Synthetic patient")
            .sex(four.group.jahadi.Enums.Sex.MALE)
            .insurance(four.group.jahadi.Enums.Insurance.NONE)
            .ageType(four.group.jahadi.Enums.AgeType.ADULT)
            .birthDate(java.time.LocalDateTime.of(1990, 1, 1, 0, 0))
            .build();
        patient.setId(patientId);
        var referral = PatientReferral.builder().moduleId(moduleId).build();
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(
            List.of(
                PatientJoinArea.builder()
                    .id(registrationId)
                    .patientInfo(patient)
                    .referrals(List.of(referral))
                    .build()
            )
        );
        var record = new DentalRecord();
        record.setRegistrationId(registrationId.toString());
        var action = new DentalRecord.Action();
        action.setType("SCALING");
        action.setDone(true);
        record.setActions(List.of(action));
        when(mongo.find(any(Query.class), eq(DentalRecord.class))).thenReturn(
            List.of(record)
        );
        for (ObjectId filter : Arrays.asList(null, moduleId)) {
            var response = new MockHttpServletResponse();
            reports.getAreaReport(null, false, null, areaId, filter, response);
            try (
                var workbook = WorkbookFactory.create(
                    new ByteArrayInputStream(response.getContentAsByteArray())
                )
            ) {
                assertEquals(
                    1,
                    workbook.getSheet("دندانپزشکی").getLastRowNum()
                );
                assertEquals(
                    1,
                    workbook.getSheet("اقدامات دندانپزشکی").getLastRowNum()
                );
                assertEquals(
                    "همه دندان‌ها",
                    workbook
                        .getSheet("اقدامات دندانپزشکی")
                        .getRow(1)
                        .getCell(3)
                        .getStringCellValue()
                );
            }
        }
        var registration = PatientsInArea.builder()
            .areaId(areaId)
            .patientId(patientId)
            .referrals(List.of(referral))
            .build();
        registration.setId(registrationId);
        when(registrations.findByPatientId(patientId)).thenReturn(
            List.of(registration)
        );
        when(patients.findById(patientId)).thenReturn(Optional.of(patient));
        when(modules.findAllById(anyList())).thenReturn(List.of(module));
        var service = new PatientServiceInArea(
            registrations,
            null,
            modules,
            patients,
            trips,
            new ExcelService(),
            reports,
            null
        );
        var caller = TokenInfo.builder()
            .userId(new ObjectId())
            .accesses(List.of(four.group.jahadi.Enums.Access.ADMIN))
            .build();
        var response = new MockHttpServletResponse();
        service.patientReport(patientId, null, response, caller);
        try (
            var workbook = WorkbookFactory.create(
                new ByteArrayInputStream(response.getContentAsByteArray())
            )
        ) {
            assertEquals(2, workbook.getNumberOfSheets());
            assertEquals(1, workbook.getSheet("دندانپزشکی").getLastRowNum());
            assertEquals(
                1,
                workbook.getSheet("اقدامات دندانپزشکی").getLastRowNum()
            );
        }
        var denied = TokenInfo.builder()
            .userId(new ObjectId())
            .accesses(List.of(four.group.jahadi.Enums.Access.JAHADI))
            .build();
        assertFalse(reports.mayExportDental(denied, areaId, moduleId));
    }
}
