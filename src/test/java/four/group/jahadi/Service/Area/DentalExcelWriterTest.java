package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;

import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Models.Patient;
import java.io.*;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class DentalExcelWriterTest {

    @Test
    void exportsSummaryAndIndividualActionsAndCreatesReviewSample()
        throws Exception {
        try (Workbook workbook = new XSSFWorkbook()) {
            var writer = new DentalExcelWriter();
            var summary = workbook.createSheet("دندانپزشکی");
            var details = writer.actionsSheet(workbook);
            writer.headers(summary, details);
            var patient = Patient.builder()
                .name("بیمار آزمایشی")
                .birthDate(java.time.LocalDateTime.of(2000, 3, 20, 14, 35))
                .identifier("SYNTHETIC")
                .patientNo("TEST-001")
                .build();
            var registration = PatientJoinArea.builder()
                .patientInfo(patient)
                .referrals(Collections.emptyList())
                .build();
            var record = new DentalRecord();
            record.setConsentAt("2026-11-09T10:00:00");
            record.setImagingCount(3);
            var restoration = new DentalRecord.Action();
            restoration.setType("RESTORATION");
            restoration.setTooth(11);
            restoration.setDone(true);
            restoration.setMaterial("COMPOSITE");
            restoration.setSurfaces(2);
            restoration.setClinicianName("پزشک آزمایشی");
            restoration.setCreatedAt("2026-11-09T10:00:00");
            var scaling = new DentalRecord.Action();
            scaling.setType("SCALING");
            scaling.setDone(false);
            record.setActions(Arrays.asList(restoration, scaling, restoration));
            writer.append(
                summary,
                details,
                registration,
                record,
                "اردوی آزمایشی",
                "منطقه آزمایشی",
                "1) نسخه آزمایشی",
                "1) ارجاع آزمایشی"
            );
            assertEquals(1, summary.getLastRowNum());
            assertEquals(3, details.getLastRowNum());
            assertEquals(
                2,
                summary.getRow(1).getCell(12).getNumericCellValue()
            );
            assertEquals(
                1,
                summary.getRow(1).getCell(13).getNumericCellValue()
            );
            assertEquals(
                "همه دندان‌ها",
                details.getRow(2).getCell(3).getStringCellValue()
            );
            assertEquals(
                11,
                details.getRow(1).getCell(3).getNumericCellValue()
            );
            assertFalse(details.isRightToLeft());
            assertFalse(summary.isRightToLeft());
            assertEquals(16, summary.getRow(0).getLastCellNum());
            assertEquals(13, details.getRow(0).getLastCellNum());
            for (Sheet sheet : Arrays.asList(summary, details)) {
                assertEquals(sheet.getRow(0).getLastCellNum(), sheet.getRow(1).getLastCellNum());
                for (Cell header : sheet.getRow(0)) {
                    assertFalse(Arrays.asList("اردو", "منطقه", "رضایت ثبت شده", "تاریخ رضایت").contains(header.getStringCellValue()));
                }
            }
            assertEquals(four.group.jahadi.Utility.Utility.convertUTCDateToJalaliDate(patient.getBirthDate()), summary.getRow(1).getCell(4).getStringCellValue());
            assertEquals(DentalExcelWriter.date(restoration.getCreatedAt()), details.getRow(1).getCell(12).getStringCellValue());
            assertTrue(
                summary.getRow(1).getCell(14).getCellStyle().getWrapText()
            );
            try (
                var out = new FileOutputStream("/tmp/dental-excel-review.xlsx")
            ) {
                workbook.write(out);
            }
            try (
                var input = new FileInputStream(
                    "/tmp/dental-excel-review.xlsx"
                );
                var reopened = WorkbookFactory.create(input)
            ) {
                assertEquals(2, reopened.getNumberOfSheets());
                assertEquals(3, reopened.getSheetAt(1).getLastRowNum());
            }
        }
    }

    @Test
    void includesReferredPatientWithoutSavedScreeningAndHandlesSheetCollision()
        throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            var writer = new DentalExcelWriter();
            var summary = wb.createSheet("دندانپزشکی");
            wb.createSheet("اقدامات دندانپزشکی");
            var actions = writer.actionsSheet(wb);
            writer.headers(summary, actions);
            writer.append(
                summary,
                actions,
                PatientJoinArea.builder()
                    .patientInfo(Patient.builder().name("Synthetic").build())
                    .build(),
                null,
                "Trip",
                "Area",
                "",
                ""
            );
            assertEquals("اقدامات دندانپزشکی (2)", actions.getSheetName());
            assertEquals(1, summary.getLastRowNum());
            assertEquals(0, actions.getLastRowNum());
            assertEquals(
                "",
                summary.getRow(1).getCell(9).getStringCellValue()
            );
        }
    }
}
