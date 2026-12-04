package four.group.jahadi.Service.Area.pdfExport;

import static org.junit.jupiter.api.Assertions.*;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening;
import java.awt.*;
import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DentalReportPdfBuilderTest {
  final ObjectId dental = new ObjectId(), basic = new ObjectId(), doctor = new ObjectId();
  final LocalDateTime at = LocalDateTime.of(2026, 3, 21, 10, 45);

  String report(String dentition, boolean longReport) throws Exception {
    return report(dentition, longReport, false);
  }

  String report(String dentition, boolean longReport, boolean mobile) throws Exception {
    Patient patient =
        Patient.builder()
            .name("بیمار آزمایشی <script>alert(1)</script>")
            .patientNo("SYNTHETIC-ONLY")
            .birthDate(LocalDateTime.of(2000, 3, 20, 0, 0))
            .identifier("TEST-ID")
            .build();
    patient.createId();
    DentalRecord record = new DentalRecord();
    record.setDentition(dentition);
    record.setReason("شرح قدیمی ذخیره‌شده");
    record.setModuleId(dental.toString());
    record.setConsentAt(at.toString());
    record.setConsentText("متن رضایت ذخیره‌شده & کامل\nخط دوم رضایت");
    record.setConsentPatientName("نام زمان رضایت");
    record.setConsentBy(doctor.toString());
    if (mobile) {
      record.setConsentSource("PATIENT_MOBILE");
      record.setConsentReceiptId(new ObjectId("000000000000000000000123"));
      record.setConsentAt("2026-03-21T07:15:00Z");
    }
    List<String> types =
        "CHILD".equals(dentition)
            ? List.of(
                "SCALING", "FLUORIDE", "RESTORATION", "SURGERY", "SSC", "PULPOTOMY", "SEALANT")
            : List.of("SCALING", "FLUORIDE", "RESTORATION", "ROOT_CANAL", "SURGERY");
    for (int i = 0; i < (longReport ? 36 : 6); i++) {
      DentalRecord.Action a = new DentalRecord.Action();
      a.setId("a" + i);
      a.setType(types.get(i % types.size()));
      a.setTooth(i % types.size() < 2 ? null : "CHILD".equals(dentition) ? 55 : 11);
      a.setDone(i % 3 != 0);
      a.setClinicianId(doctor.toString());
      a.setClinicianName("درمانگر هنگام ثبت");
      a.setCreatedAt(at.toString());
      a.setUpdatedAt(at.plusDays(1).toString());
      a.setUpdatedBy(doctor.toString());
      a.setNotes(
          "اقدام تکراری محفوظ "
              + i
              + "\n"
              + (longReport
                  ? "شرح طولانی درمان آزمایشی و پیگیری وضعیت دندان. ".repeat(24)
                  : "<img src='file:///secret'/>"));
      if ("RESTORATION".equals(a.getType())) {
        a.setMaterial("COMPOSITE");
        a.setSurfaces(3);
      }
      if ("ROOT_CANAL".equals(a.getType())) a.setCanals(2);
      if ("SURGERY".equals(a.getType())) a.setSurgeryType("HARD_IMPACTED");
      record.getActions().add(a);
    }
    for (int i = 0; i < 5; i++) {
      var img = new DentalRecord.Image();
      img.setId("img" + i);
      img.setTooth(
          i < 3 ? ("CHILD".equals(dentition) ? 55 : 11) : ("CHILD".equals(dentition) ? 85 : 48));
      img.setUploadedBy(doctor.toString());
      img.setCreatedAt(at.plusMinutes(i).toString());
      record.getImages().add(img);
    }
    var external = DentalScreening.external();
    var dentalSection = DentalScreening.make();
    Module base =
        Module.builder()
            .name("غربالگری دندانپزشکی")
            .semanticKey("DENTAL_SCREENING")
            .subModules(List.of(dentalSection, external))
            .build();
    base.setId(basic);
    Module dm = Module.builder().name("دندانپزشکی").build();
    dm.setId(dental);
    PatientForm screening =
        PatientForm.builder()
            .subModuleId(dentalSection.getId())
            .doctorId(doctor)
            .answers(
                List.of(
                    PatientAnswer.builder()
                        .questionId(dentalSection.getQuestions().get(0).getId())
                        .answer(dentition)
                        .build(),
                    PatientAnswer.builder()
                        .questionId(dentalSection.getQuestions().get(1).getId())
                        .answer("علت آزمایشی & متن")
                        .build()))
            .build();
    screening.createId();
    PatientForm ext =
        PatientForm.builder()
            .doctorId(doctor)
            .subModuleId(external.getId())
            .answers(
                List.of(
                    PatientAnswer.builder()
                        .questionId(external.getQuestions().get(0).getId())
                        .answer("مرکز آزمایشی")
                        .build(),
                    PatientAnswer.builder()
                        .questionId(external.getQuestions().get(1).getId())
                        .answer("شرح ارجاع طولانی\nدنباله شرح")
                        .build()))
            .externalReferralTrackingStatus(
                four.group.jahadi.Enums.ExternalReferralTrackingStatus.values()[0])
            .externalReferralTrackingStatusLastModifiedAt(at)
            .build();
    ext.createId();
    PatientReferral dr =
        PatientReferral.builder()
            .moduleId(dental)
            .recepted(true)
            .receptedAt(at)
            .referBy(doctor)
            .build();
    dr.createId();
    PatientReferral br =
        PatientReferral.builder()
            .moduleId(basic)
            .referBy(doctor)
            .desc("شرح ارجاع داخلی")
            .forms(List.of(screening, ext))
            .build();
    br.createId();
    PatientsInArea registration = PatientsInArea.builder().referrals(List.of(dr, br)).build();
    registration.createId();
    PatientDrug drug =
        PatientDrug.builder()
            .drugName("داروی آزمایشی")
            .description("توضیح دارو")
            .suggestCount(0)
            .doctorId(doctor)
            .build();
    drug.createId();
    ExternalReferralService service =
        ExternalReferralService.builder()
            .moduleId(basic)
            .formId(ext.getId())
            .service("پیگیری آزمایشی")
            .comeDescription("شرح پیگیری")
            .callHistories(
                List.of(
                    CallHistory.builder()
                        .counter(1)
                        .answered(false)
                        .description("تماس بی‌پاسخ آزمایشی")
                        .build()))
            .build();
    service.createId();
    User current = User.builder().name("نام فعلی متفاوت").field("دندانپزشکی آزمایشی").build();
    current.setId(doctor);
    String html =
        DentalReportPdfBuilder.html(
            patient,
            "اردوی آزمایشی",
            "منطقه آزمایشی",
            registration,
            record,
            Map.of(dental, dm, basic, base),
            List.of(drug),
            List.of(service),
            id -> current);
    assertTrue(html.contains("&lt;script&gt;"));
    assertFalse(html.contains("<script>"));
    assertFalse(html.contains("<img src='file:"));
    assertTrue(html.contains("1379/1/1"));
    assertFalse(html.contains("1379/1/1 -"));
    assertTrue(html.contains("درمانگر هنگام ثبت"));
    assertTrue(html.contains("دندانپزشکی آزمایشی"));
    assertTrue(html.contains("اقدام تکراری محفوظ " + (longReport ? 35 : 5)));
    assertFalse(html.contains("<pagebreak/>"));
    assertFalse(html.contains("تصاویر ذخیره‌شده"));
    String decoded = org.springframework.web.util.HtmlUtils.htmlUnescape(html);
    assertFalse(decoded.contains("منبع: غربالگری پایه"));
    assertTrue(decoded.contains("تماس بی‌پاسخ آزمایشی"));
    assertFalse(decoded.contains("مبدأ ارجاع داخلی"));
    assertFalse(decoded.contains("ارجاعات داخلی ثبت منطقه"));
    assertTrue(html.contains("patient-info patient-header"));
    assertEquals(2, html.split("<table class='actions'>", -1).length - 1);
    assertTrue(html.contains("<thead><tr><th width='5%'>ردیف</th>"));
    assertFalse(html.contains("data:image/jpeg;base64,"));
    assertTrue(html.contains("data:image/png;base64,"));
    assertFalse(html.contains("<h1>گزارش کامل دندانپزشکی</h1>"));
    assertTrue(decoded.contains("شرح قدیمی ذخیره‌شده"));
    assertTrue(decoded.contains("متن رضایت ذخیره‌شده & کامل<br/>خط دوم رضایت"));
    var occurrences = java.util.regex.Pattern.compile("اقدام تکراری محفوظ [0-9]+").matcher(decoded);
    int actionCount = 0;
    while (occurrences.find()) actionCount++;
    assertEquals(longReport ? 36 : 6, actionCount);
    String directory = System.getProperty("dental.pdf.renderDir");
    if (directory != null && longReport) {
      Path dir = Paths.get(directory);
      Files.createDirectories(dir);
      Files.writeString(dir.resolve(dentition.toLowerCase() + "-long.html"), html);
      PhpPdfConverter pdf = new PhpPdfConverter();
      ReflectionTestUtils.setField(pdf, "serviceDir", Paths.get("").toAbsolutePath().toString());
      ReflectionTestUtils.setField(pdf, "phpBin", "php");
      ReflectionTestUtils.setField(pdf, "timeoutSeconds", 60);
      byte[] bytes = pdf.convertHtmlToPdf(html);
      assertTrue(bytes.length > 10000);
      Files.write(dir.resolve(dentition.toLowerCase() + "-long.pdf"), bytes);
      ImageIO.write(
          DentalChartRenderer.render(record),
          "png",
          dir.resolve(dentition.toLowerCase() + "-chart.png").toFile());
    }
    return html;
  }

  @Test
  void adultAndChildLongReportsRetainSavedDetailsAndCanRenderWithRealMpdf() throws Exception {
    report("ADULT", true);
    report("CHILD", true);
  }

  @Test
  void textAndMetadataAreEscapedWithoutDiscardingRepeatedActions() throws Exception {
    report("ADULT", false);
  }

  @Test
  void chartHasFrontendFdiOrientationAndWholeMouthPendingAndImageMarkers() {
    assertArrayEquals(
        new int[] {18, 17, 16, 15, 14, 13, 12, 11, 21, 22, 23, 24, 25, 26, 27, 28},
        DentalChartRenderer.rows("ADULT")[0]);
    assertArrayEquals(
        new int[] {85, 84, 83, 82, 81, 71, 72, 73, 74, 75}, DentalChartRenderer.rows("CHILD")[1]);
    var r = new DentalRecord();
    var a = new DentalRecord.Action();
    a.setType("RESTORATION");
    a.setDone(true);
    r.getActions().add(a);
    var image = DentalChartRenderer.render(r);
    int green = 0;
    for (int x = 0; x < image.getWidth(); x++)
      for (int y = 0; y < image.getHeight(); y++) {
        Color c = new Color(image.getRGB(x, y));
        if (c.getGreen() > c.getRed() + 30 && c.getGreen() > c.getBlue() + 15) green++;
      }
    assertTrue(green > 25000, "Whole-mouth color must reach all teeth");
    a.setDone(false);
    var pending = DentalChartRenderer.render(r);
    assertNotEquals(image.getRGB(90, 290), pending.getRGB(90, 290));
    var img = new DentalRecord.Image();
    img.setTooth(11);
    r.getImages().add(img);
    var marked = DentalChartRenderer.render(r);
    assertNotEquals(
        pending.getRGB((10 + 7 * 50 + 38) * 3, 34 * 3),
        marked.getRGB((10 + 7 * 50 + 38) * 3, 34 * 3));
  }

  @Test
  void absentConsentAndEmptyDataHaveExplicitStates() {
    var r = new DentalRecord();
    r.setModuleId(dental.toString());
    String html =
        DentalReportPdfBuilder.html(
            Patient.builder().build(),
            null,
            null,
            PatientsInArea.builder().build(),
            r,
            Map.of(),
            List.of(),
            List.of(),
            id -> null);
    html = org.springframework.web.util.HtmlUtils.htmlUnescape(html);
    assertTrue(html.contains("رضایت‌نامه ثبت نشده است"));
    assertFalse(html.contains("تصویری ذخیره نشده است"));
    assertFalse(html.contains("null"));
  }

  @Test
  void mobileConsentReportUsesPatientProvenanceAndReceipt() throws Exception {
    String html = report("ADULT", false, true);
    assertTrue(html.contains("تأیید بیمار با برنامه همراه"));
    assertTrue(html.contains("000000000000000000000123"));
    assertEquals(
        DentalReportPdfBuilder.date(at), DentalReportPdfBuilder.date("2026-03-21T07:15:00Z"));
  }
}
