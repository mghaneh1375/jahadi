package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import java.util.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfSystemProperty(named = "backend.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class DentalReportMongoTest {
  DentalServiceMongoTest fixture;
  DentalReportService reports;
  PhpPdfConverter pdf;
  org.springframework.data.mongodb.core.MongoTemplate reportMongo;

  @BeforeEach
  void setup() {
    fixture = new DentalServiceMongoTest();
    fixture.setup();
    var repos = new MongoRepositoryFactory(fixture.mongo);
    pdf = mock(PhpPdfConverter.class);
    when(pdf.convertHtmlToPdf(anyString())).thenReturn("%PDF-synthetic".getBytes());
    reportMongo = spy(fixture.mongo);
    reports =
        new DentalReportService(
            fixture.service,
            fixture.registrations,
            repos.getRepository(PatientRepository.class, mock(FilterableRepository.class)),
            fixture.trips,
            fixture.modules,
            repos.getRepository(UserRepository.class, mock(FilterableRepository.class)),
            reportMongo,
            pdf);
  }

  @AfterEach
  void cleanup() {
    fixture.cleanup();
  }

  byte[] report(ObjectId user) {
    return reports.report(user, fixture.areaId, fixture.moduleId, fixture.patientId);
  }

  @Test
  void onlyClinicalReadersCanExportIncludingAfterAreaEnds() {
    for (ObjectId user : List.of(fixture.secretary, new ObjectId()))
      assertEquals(
          403, assertThrows(ResponseStatusException.class, () -> report(user)).getStatus().value());
    assertThrows(ResponseStatusException.class, () -> report(null));
    verifyNoInteractions(pdf);
    fixture.area.getDates().get(0).setEnd(java.time.LocalDateTime.now());
    fixture.trips.save(fixture.trip);
    assertNotNull(report(fixture.doctor));
    assertNotNull(report(fixture.owner));
    assertEquals(
        0,
        fixture.mongo.count(
            new org.springframework.data.mongodb.core.query.Query(), DentalRecord.class),
        "Read must not create a dental record");
  }

  @Test
  void registrationReferralAndAreaIsolationAreRequiredBeforeConversion() {
    assertThrows(
        ResponseStatusException.class,
        () -> reports.report(fixture.doctor, new ObjectId(), fixture.moduleId, fixture.patientId));
    assertThrows(
        ResponseStatusException.class,
        () -> reports.report(fixture.doctor, fixture.areaId, fixture.moduleId, new ObjectId()));
    var reg =
        fixture
            .registrations
            .findByAreaIdAndPatientId(fixture.areaId, fixture.patientId)
            .orElseThrow();
    reg.setReferrals(List.of());
    fixture.registrations.save(reg);
    assertThrows(ResponseStatusException.class, () -> report(fixture.doctor));
    verifyNoInteractions(pdf);
  }

  @Test
  void persistedQueriesIncludeOnlyThisPatientAreaAndDentalPrescriptionsAndRelevantReferrals() {
    var basic =
        fixture.mongo.findOne(
            org.springframework.data.mongodb.core.query.Query.query(
                org.springframework.data.mongodb.core.query.Criteria.where("name")
                    .is("غربالگری دندانپزشکی")),
            four.group.jahadi.Models.Module.class);
    var reg =
        fixture
            .registrations
            .findByAreaIdAndPatientId(fixture.areaId, fixture.patientId)
            .orElseThrow();
    var refs = new ArrayList<>(reg.getReferrals());
    refs.add(PatientReferral.builder().moduleId(basic.getId()).build());
    reg.setReferrals(refs);
    fixture.registrations.save(reg);
    for (int i = 0; i < 4; i++) {
      var d =
          PatientDrug.builder()
              .areaId(i == 1 ? new ObjectId() : fixture.areaId)
              .patientId(i == 2 ? new ObjectId() : fixture.patientId)
              .moduleId(i == 3 ? basic.getId() : fixture.moduleId)
              .drugName(i == 0 ? "INCLUDED_DENTAL_RX" : "EXCLUDED_RX_" + i)
              .build();
      fixture.mongo.save(d);
      var e =
          ExternalReferralService.builder()
              .areaId(i == 1 ? new ObjectId() : fixture.areaId)
              .patientId(i == 2 ? new ObjectId() : fixture.patientId)
              .moduleId(i == 3 ? new ObjectId() : basic.getId())
              .service(i == 0 ? "INCLUDED_BASIC_FOLLOWUP" : "EXCLUDED_FOLLOWUP_" + i)
              .build();
      fixture.mongo.save(e);
    }
    var r = fixture.get();
    r.setVersion(1);
    var img = new DentalRecord.Image();
    img.setId("foreign-image");
    img.setTooth(11);
    r.getImages().add(img);
    fixture.mongo.insert(r);
    var foreign = new DentalImage();
    foreign.setId(img.getId());
    foreign.setRecordId("different registration");
    foreign.setBytes(new byte[] {1, 2, 3});
    fixture.mongo.insert(foreign);
    report(fixture.doctor);
    var html = ArgumentCaptor.forClass(String.class);
    verify(pdf).convertHtmlToPdf(html.capture());
    assertTrue(html.getValue().contains("INCLUDED_DENTAL_RX"));
    assertTrue(html.getValue().contains("INCLUDED_BASIC_FOLLOWUP"));
    assertFalse(html.getValue().contains("EXCLUDED_"));
    assertFalse(html.getValue().contains("تصویر موجود نیست یا قابل خواندن نیست"));
    assertArrayEquals(
        new byte[] {1, 2, 3}, fixture.mongo.findById(img.getId(), DentalImage.class).getBytes());
  }

  @Test
  void storedUploadBytesAreExcludedAndRemainUnchanged() throws Exception {
    var record = fixture.get();
    record.setVersion(1);
    var meta = new DentalRecord.Image();
    meta.setId(java.util.UUID.randomUUID().toString());
    meta.setTooth(11);
    record.getImages().add(meta);
    fixture.mongo.insert(record);
    var image = new java.awt.image.BufferedImage(120, 80, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var graphics = image.createGraphics();
    graphics.setColor(java.awt.Color.ORANGE);
    graphics.fillRect(0, 0, 120, 80);
    graphics.dispose();
    var bytes = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "png", bytes);
    var blob = new DentalImage();
    blob.setId(meta.getId());
    blob.setRecordId(record.getId());
    blob.setBytes(bytes.toByteArray());
    blob.setContentType("image/png");
    fixture.mongo.insert(blob);
    report(fixture.owner);
    var capture = ArgumentCaptor.forClass(String.class);
    verify(pdf).convertHtmlToPdf(capture.capture());
    String html = capture.getValue();
    verify(reportMongo, never()).findById(any(), eq(DentalImage.class));
    assertFalse(html.contains("data:image/jpeg;base64,"));
    assertFalse(html.contains("تصویر موجود نیست یا قابل خواندن نیست"));
    assertArrayEquals(bytes.toByteArray(), fixture.mongo.findById(meta.getId(), DentalImage.class).getBytes());
    if (System.getProperty("dental.pdf.renderDir") != null) {
      var converter = new PhpPdfConverter();
      org.springframework.test.util.ReflectionTestUtils.setField(converter, "serviceDir", java.nio.file.Paths.get("").toAbsolutePath().toString());
      org.springframework.test.util.ReflectionTestUtils.setField(converter, "phpBin", "php");
      org.springframework.test.util.ReflectionTestUtils.setField(converter, "timeoutSeconds", 60);
      byte[] rendered = converter.convertHtmlToPdf(html);
      String pdfObjects = new String(rendered, java.nio.charset.StandardCharsets.ISO_8859_1);
      assertFalse(pdfObjects.contains("/DCTDecode"), "Report must not embed tooth photos");
      java.nio.file.Files.createDirectories(java.nio.file.Paths.get(System.getProperty("dental.pdf.renderDir")));
      java.nio.file.Files.write(java.nio.file.Paths.get(System.getProperty("dental.pdf.renderDir"), "stored-photo.pdf"), rendered);
    }
  }

  @Test
  void conversionFailuresAreNotSwallowedByTheReportService() {
    when(pdf.convertHtmlToPdf(anyString()))
        .thenThrow(new IllegalStateException("synthetic conversion failure"));
    assertThrows(IllegalStateException.class, () -> report(fixture.owner));
  }
}
