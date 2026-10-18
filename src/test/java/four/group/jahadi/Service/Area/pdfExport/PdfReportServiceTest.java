package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.Enums.Drug.AmountOfUse;
import four.group.jahadi.Enums.Drug.HowToUse;
import four.group.jahadi.Enums.Drug.UseTime;
import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Enums.ExternalReferralTrackingStatus;
import four.group.jahadi.Enums.Insurance;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Enums.Module.Shepesh;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.PatientAnswer;
import four.group.jahadi.Models.Area.PatientExperiment;
import four.group.jahadi.Models.Area.PatientForm;
import four.group.jahadi.Models.Area.PatientReferral;
import four.group.jahadi.Models.Area.PatientsInArea;
import four.group.jahadi.Models.Area.TrainForm;
import four.group.jahadi.Models.CallHistory;
import four.group.jahadi.Models.ExternalReferralService;
import four.group.jahadi.Models.Model;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.PatientDrug;
import four.group.jahadi.Models.PaymentsToPatient;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.ExternalReferralRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PdfReportServiceTest {

    private final ObjectId patientId = new ObjectId();
    private final ObjectId areaId = new ObjectId();
    private final ObjectId otherAreaId = new ObjectId();
    private final ObjectId moduleId = new ObjectId();
    private final ObjectId doctorId = new ObjectId();
    private final LocalDateTime createdAt = LocalDateTime.of(2026, 10, 12, 10, 30);
    private PatientsDrugRepository drugs;
    private ExternalReferralRepository external;
    private TripRepository trips;
    private ModuleRepository modules;
    private UserRepository users;
    private PdfReportService service;
    private Patient patient;

    @BeforeEach
    void setUp() {
        drugs = mock(PatientsDrugRepository.class);
        external = mock(ExternalReferralRepository.class);
        trips = mock(TripRepository.class);
        modules = mock(ModuleRepository.class);
        users = mock(UserRepository.class);
        PhpPdfConverter converter = mock(PhpPdfConverter.class);
        when(converter.convertHtmlToPdf(anyString())).thenAnswer(invocation ->
                invocation.<String>getArgument(0).getBytes(StandardCharsets.UTF_8));
        service = new PdfReportService(modules, users, new PatientReportHtmlBuilder(), converter,
                new PatientServicesReportBuilder(drugs, external, trips, users));
        patient = new Patient();
        patient.setId(patientId);
        patient.setName("بیمار آزمایشی");
        patient.setPatientNo("TEST-001");
        patient.setInsurance(Insurance.SALAMAT);

        Area area = new Area();
        area.setId(areaId);
        area.setName("منطقه آزمایشی اول");
        Area otherArea = new Area();
        otherArea.setId(otherAreaId);
        otherArea.setName("منطقه آزمایشی دوم");
        Trip trip = new Trip();
        trip.setAreas(Arrays.asList(area, otherArea));
        when(trips.findAreaNamesByAreaIds(anyList())).thenReturn(Collections.singletonList(trip));
        User doctor = new User();
        doctor.setId(doctorId);
        doctor.setName("پزشک آزمایشی");
        when(users.findJustNameByIdsIn(anyList())).thenReturn(Collections.singletonList(doctor));
    }

    @Test
    void includesExistingDynamicAnswersAndAllStaticPatientServices() throws Exception {
        ObjectId subModuleId = new ObjectId();
        SimpleQuestion question = SimpleQuestion.builder().id(new ObjectId()).questionType(QuestionType.SIMPLE)
                .answerType(AnswerType.TEXT).question("نتیجه معاینه").build();
        SubModule subModule = new SubModule();
        subModule.setId(subModuleId);
        subModule.setName("معاینه عمومی");
        subModule.setQuestions(Collections.singletonList(question));
        Module module = new Module();
        module.setId(moduleId);
        module.setName("پزشک");
        module.setSubModules(Collections.singletonList(subModule));
        when(modules.findAllById(anyList())).thenReturn(Collections.singletonList(module));
        PatientAnswer answer = new PatientAnswer();
        answer.setQuestionId(question.getId());
        answer.setAnswer("DYNAMIC_ANSWER");
        PatientForm form = dated(PatientForm.builder().subModuleId(subModuleId).doctorId(doctorId)
                .answers(Collections.singletonList(answer)).externalReferralTrackingStatus(ExternalReferralTrackingStatus.SURGERY)
                .externalReferralTrackingStatusLastModifiedAt(createdAt.plusDays(1)).build());
        PatientExperiment experiment = dated(PatientExperiment.builder().doctorId(doctorId)
                .experiment(Experiment.CBC).description("LAB_REASON").build());
        PatientReferral referral = PatientReferral.builder().moduleId(moduleId)
                .forms(Collections.singletonList(form)).experiments(Collections.singletonList(experiment)).build();
        PatientsInArea record = registration(areaId);
        record.setReferrals(Collections.singletonList(referral));
        record.setTrained(true);
        record.setTrainForm(TrainForm.builder().height(170).weight(70).BMI(24.22).shepesh(Shepesh.NIT)
                .recvCulturePackage(true).recvShampoo(false).description("TRAINING_DESCRIPTION").build());
        PatientDrug prescription = prescription(areaId, "Amoxicillin");
        prescription.setDoctorId(doctorId);
        prescription.setSuggestCount(12);
        prescription.setDedicated(true);
        prescription.setGiveCount(10);
        prescription.setGivenDrugName("DISPENSED_DRUG");
        prescription.setGiveAt(createdAt.plusHours(1));
        prescription.setGiverId(doctorId);
        prescription.setAmountOfUse(AmountOfUse.ONE_TAB);
        prescription.setHowToUse(HowToUse.WITH_FOOD);
        prescription.setUseTime(UseTime.EVERY_EIGHT_HOUR);
        prescription.setDescription("PRESCRIPTION_DESCRIPTION");
        prescription.setGiveDescription("DISPENSING_DESCRIPTION");
        when(drugs.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(prescription));

        ExternalReferralService referralService = externalService(areaId, "REFERRAL_SERVICE");
        referralService.setFormId(form.getId());
        referralService.setCreatedBy(doctorId);
        referralService.setDate(createdAt.plusDays(3));
        referralService.setLocation("TEST_HOSPITAL");
        referralService.setTotalCost(1000000L);
        referralService.setUserPaid(100000L);
        referralService.setJahadiPaid(800000L);
        referralService.setHospitalCost(100000L);
        referralService.setComeDescription("ATTENDANCE_DESCRIPTION");
        referralService.setNotComingDescription("NON_ATTENDANCE_DESCRIPTION");
        referralService.setComeCallingCount(2);
        referralService.setNotComingCallingCount(1);
        referralService.setPayments(Collections.singletonList(dated(PaymentsToPatient.builder()
                .amount(300000).date(createdAt.plusDays(2)).cardNo("TEST-CARD")
                .action("PAYMENT_DESCRIPTION").build())));
        referralService.setCallHistories(Collections.singletonList(dated(CallHistory.builder()
                .answered(true).counter(1).description("FOLLOWUP_DESCRIPTION").build())));
        when(external.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(referralService));

        String html = report(Collections.singletonList(record));
        for (String value : Arrays.asList("DYNAMIC_ANSWER", "آموزش و غربالگری", "TRAINING_DESCRIPTION", "24.22", "نیت",
                "Amoxicillin", "DISPENSED_DRUG", "همراه غذا", "هر هشت ساعت", "PRESCRIPTION_DESCRIPTION", "DISPENSING_DESCRIPTION",
                "خدمات آزمایشگاه", "CBC", "LAB_REASON", "خدمات ارجاع به مراکز درمانی", "REFERRAL_SERVICE", "TEST_HOSPITAL",
                "1000000", "800000", "ATTENDANCE_DESCRIPTION", "NON_ATTENDANCE_DESCRIPTION", "جراحی و بستری",
                "PAYMENT_DESCRIPTION", "TEST-CARD", "FOLLOWUP_DESCRIPTION", "منطقه آزمایشی اول", "پزشک آزمایشی", "سلامت")) {
            assertTrue(html.contains(value), value);
        }
        verify(drugs).findByPatientIdAndAreaIdIn(patientId, Collections.singletonList(areaId));
        verify(external).findByPatientIdAndAreaIdIn(patientId, Collections.singletonList(areaId));
        assertTrue(html.indexOf("TRAINING_DESCRIPTION") < html.indexOf("DYNAMIC_ANSWER"));
        String fixture = System.getProperty("patient.pdf.fixtureHtml");
        if (fixture != null) {
            Files.createDirectories(Path.of(fixture).getParent());
            Files.writeString(Path.of(fixture), html);
        }
    }

    @Test
    void areaScopedReportDoesNotIncludeOtherAreasOrPatients() {
        PatientDrug selected = prescription(areaId, "SELECTED_DRUG");
        PatientDrug otherArea = prescription(otherAreaId, "WRONG_AREA_DRUG");
        PatientDrug otherPatient = prescription(areaId, "WRONG_PATIENT_DRUG");
        otherPatient.setPatientId(new ObjectId());
        when(drugs.findByPatientIdAndAreaIdIn(eq(patientId), anyList()))
                .thenReturn(Arrays.asList(selected, otherArea, otherPatient));
        ExternalReferralService selectedService = externalService(areaId, "SELECTED_SERVICE");
        ExternalReferralService otherService = externalService(otherAreaId, "WRONG_AREA_SERVICE");
        ExternalReferralService otherPatientService = externalService(areaId, "WRONG_PATIENT_SERVICE");
        otherPatientService.setPatientId(new ObjectId());
        when(external.findByPatientIdAndAreaIdIn(eq(patientId), anyList()))
                .thenReturn(Arrays.asList(selectedService, otherService, otherPatientService));
        PatientsInArea wrongRecord = registration(otherAreaId);
        wrongRecord.setPatientId(new ObjectId());
        wrongRecord.setTrainForm(TrainForm.builder().description("WRONG_TRAINING_RECORD").build());

        String html = report(Arrays.asList(registration(areaId), wrongRecord));
        assertTrue(html.contains("SELECTED_DRUG"));
        assertTrue(html.contains("SELECTED_SERVICE"));
        assertFalse(html.contains("WRONG_"));
        assertFalse(html.contains("منطقه آزمایشی دوم"));
        verify(drugs).findByPatientIdAndAreaIdIn(patientId, Collections.singletonList(areaId));
        verify(external).findByPatientIdAndAreaIdIn(patientId, Collections.singletonList(areaId));
    }

    @Test
    void staticOnlyAndLegacyNullValuesRemainExportable() {
        PatientsInArea record = registration(areaId);
        record.setReferrals(null);
        record.setTrainForm(TrainForm.builder().BMI(Double.NaN).recvCulturePackage(false).recvShampoo(null).build());
        PatientDrug prescription = PatientDrug.builder().patientId(patientId).areaId(areaId).drugName("LEGACY_DRUG").build();
        when(drugs.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(prescription));
        ExternalReferralService referralService = ExternalReferralService.builder().patientId(patientId).areaId(areaId)
                .service("LEGACY_SERVICE").totalCost(0L).payments(null).callHistories(null).build();
        when(external.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(referralService));
        String html = report(Collections.singletonList(record));
        assertTrue(html.contains("LEGACY_DRUG"));
        assertTrue(html.contains("LEGACY_SERVICE"));
        assertTrue(html.contains("<td>خیر</td>"));
        assertTrue(html.contains("<td>0</td>"));
        assertFalse(html.contains("NaN"));
        assertFalse(html.contains("Infinity"));
        assertFalse(html.contains("null"));
    }

    @Test
    void labRequestsAppearEvenWhenNoDynamicFormWasCompleted() {
        Module module = new Module();
        module.setId(moduleId);
        module.setName("پزشک");
        SubModule unused = new SubModule();
        unused.setId(new ObjectId());
        module.setSubModules(Collections.singletonList(unused));
        when(modules.findAllById(anyList())).thenReturn(Collections.singletonList(module));
        PatientsInArea record = registration(areaId);
        record.setReferrals(Collections.singletonList(PatientReferral.builder().moduleId(moduleId)
                .experiments(Collections.singletonList(PatientExperiment.builder()
                        .experiment(Experiment.FBS).description("STATIC_ONLY_LAB").build())).build()));
        String html = report(Collections.singletonList(record));
        assertTrue(html.contains("STATIC_ONLY_LAB"));
        assertTrue(html.contains("FBS"));
        assertTrue(html.contains("بیمار برای این آزمایش باید ناشتا باشد"));
        assertTrue(html.contains("خدمات آزمایشگاه"));
    }

    @Test
    void historicalRecordsFromMultipleAreasStayGroupedByArea() {
        PatientsInArea first = registration(areaId);
        first.setTrainForm(TrainForm.builder().description("FIRST_AREA_TRAINING").build());
        PatientsInArea second = registration(otherAreaId);
        second.setTrained(true);
        second.setTrainForm(TrainForm.builder().description("SECOND_AREA_TRAINING").build());
        when(drugs.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Arrays.asList(
                prescription(areaId, "FIRST_AREA_DRUG"), prescription(otherAreaId, "SECOND_AREA_DRUG")));
        String html = report(Arrays.asList(first, second));
        assertTrue(html.contains("FIRST_AREA_TRAINING"));
        assertTrue(html.contains("SECOND_AREA_TRAINING"));
        assertTrue(html.contains("FIRST_AREA_DRUG"));
        assertTrue(html.contains("SECOND_AREA_DRUG"));
        assertTrue(html.contains("منطقه آزمایشی اول"));
        assertTrue(html.contains("منطقه آزمایشی دوم"));
        verify(drugs).findByPatientIdAndAreaIdIn(patientId, Arrays.asList(areaId, otherAreaId));
    }

    @Test
    void emptyScopeMakesNoStaticServiceQueriesAndProducesOnlyTheHeader() {
        String html = report(Collections.emptyList());
        assertTrue(html.contains("بیمار آزمایشی"));
        assertFalse(html.contains("آموزش و غربالگری"));
        assertFalse(html.contains("خدمات آزمایشگاه"));
        assertFalse(html.contains("خدمات ارجاع به مراکز درمانی"));
        verifyNoInteractions(drugs, external, trips);
    }

    @Test
    void descriptionsAndHistoryAreEscapedBeforePhpRendersTheReport() {
        PatientsInArea record = registration(areaId);
        record.setTrainForm(TrainForm.builder().description("<script>alert('train')</script>").build());
        PatientDrug prescription = prescription(areaId, "<b>drug</b>");
        when(drugs.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(prescription));
        ExternalReferralService referralService = externalService(areaId, "<img src=x>");
        referralService.setPayments(Collections.singletonList(PaymentsToPatient.builder().action("<b>payment</b>").build()));
        referralService.setCallHistories(Collections.singletonList(CallHistory.builder().description("<i>call</i>").build()));
        when(external.findByPatientIdAndAreaIdIn(eq(patientId), anyList())).thenReturn(Collections.singletonList(referralService));
        String html = report(Collections.singletonList(record));
        assertFalse(html.contains("<script>"));
        assertFalse(html.contains("<img src=x>"));
        assertTrue(html.contains("&lt;b&gt;drug&lt;/b&gt;"));
        assertTrue(html.contains("&lt;b&gt;payment&lt;/b&gt;"));
        assertTrue(html.contains("&lt;i&gt;call&lt;/i&gt;"));
    }

    private String report(List<PatientsInArea> records) {
        return new String(service.generatePdf(patient, records), StandardCharsets.UTF_8);
    }

    private PatientsInArea registration(ObjectId selectedArea) {
        return dated(PatientsInArea.builder().patientId(patientId).areaId(selectedArea).turn(7).build());
    }

    private PatientDrug prescription(ObjectId selectedArea, String name) {
        return dated(PatientDrug.builder().patientId(patientId).areaId(selectedArea).moduleId(moduleId).drugName(name).build());
    }

    private ExternalReferralService externalService(ObjectId selectedArea, String name) {
        return dated(ExternalReferralService.builder().patientId(patientId).areaId(selectedArea)
                .moduleId(moduleId).service(name).build());
    }

    private <T extends Model> T dated(T model) {
        model.setId(new ObjectId());
        ReflectionTestUtils.setField(model, "createdAt", createdAt);
        return model;
    }
}
