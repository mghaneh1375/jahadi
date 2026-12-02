package four.group.jahadi.Service.Area;

import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Enums.Insurance;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Drug;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Question.GroupQuestion;
import four.group.jahadi.Models.Question.MultiAnswerQuestion;
import four.group.jahadi.Models.Question.Question;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.Question.TableQuestion;
import four.group.jahadi.Models.SubModule;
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
import four.group.jahadi.Utility.PairValue;
import org.apache.poi.ss.usermodel.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MultiAnswerExcelReportTest {
    private final ObjectId areaId = new ObjectId(), doctorId = new ObjectId();
    private final TripRepository trips = mock(TripRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PatientsInAreaRepository registrations = mock(PatientsInAreaRepository.class);
    private final PatientRepository patients = mock(PatientRepository.class);
    private final PatientsDrugRepository drugs = mock(PatientsDrugRepository.class);
    private final ExcelService excel = new ExcelService();
    private final ReportServiceInArea reports = new ReportServiceInArea(trips, modules, users, registrations,
            drugs, excel, patients, mock(GroupReportService.class));
    private final PatientServiceInArea patientReports = new PatientServiceInArea(registrations, null,
            modules, patients, trips, excel, reports, null);
    private final SimpleQuestion action = field("نام اقدام", AnswerType.TEXT);
    private final SimpleQuestion count = field("تعداد جلسات", AnswerType.NUMBER);
    private final SimpleQuestion status = field("وضعیت", AnswerType.TICK);
    private final SimpleQuestion notes = field("توضیحات", AnswerType.LONG_TEXT);
    private final SimpleQuestion sessionNumber = field("شماره جلسه", AnswerType.TEXT);
    private final SimpleQuestion sessionDate = field("تاریخ جلسه", AnswerType.TEXT);
    private final SimpleQuestion sessionActions = field("اقدامات انجام شده", AnswerType.TEXT);
    private final SimpleQuestion sessionState = field("وضعیت بیمار در جلسه", AnswerType.TEXT);
    private final SimpleQuestion furtherSessions = field("نیاز به جلسات در روزهای دیگر", AnswerType.TICK);
    private final MultiAnswerQuestion actionGroup = repeated("", action, count, status, notes);
    private final MultiAnswerQuestion sessionGroup = repeated(null, sessionNumber, sessionDate,
            sessionActions, sessionState, furtherSessions);
    private final SubModule actionSection = SubModule.builder().id(new ObjectId()).name("اقدامات")
            .questions(List.of(actionGroup)).build();
    private final SubModule sessionSection = SubModule.builder().id(new ObjectId()).name("جلسات درمان")
            .questions(List.of(sessionGroup)).build();
    private final Module module = Module.builder().name("فیزیوتراپی").canSuggestExperiment(true)
            .subModules(List.of(actionSection, sessionSection)).build();
    private final Patient patient = patient("بیمار آزمایشی اول");
    private final PatientForm actionForm = form(actionSection);
    private final PatientForm sessionForm = form(sessionSection);
    private PatientReferral referral;
    private PatientJoinArea record;

    @BeforeEach
    void setUp() {
        module.setId(new ObjectId());
        status.setOptions(List.of(new PairValue("DONE", "انجام شده"), new PairValue("NOT_DONE", "انجام نشده")));
        furtherSessions.setOptions(List.of(new PairValue("HAVE", "دارد"), new PairValue("NOT_HAVE", "ندارد")));
        actionForm.setAnswers(List.of(answer(action, "تمرین"), answer(count, 0), answer(status, "DONE"),
                answer(notes, "خط اول\nخط دوم"), answer(action, "تمرین"), answer(count, 3),
                answer(status, "NOT_DONE"), answer(notes, "پیگیری")));
        sessionForm.setAnswers(List.of(answer(sessionNumber, "1"), answer(sessionDate, "1405/1/1"),
                answer(sessionActions, "اقدام اول"), answer(sessionState, "وضعیت اول"), answer(furtherSessions, "HAVE"),
                answer(sessionNumber, "2"), answer(sessionDate, "1405/1/2"), answer(sessionActions, "اقدام دوم"),
                answer(sessionState, "وضعیت دوم"), answer(furtherSessions, "NOT_HAVE")));
        referral = referral(actionForm, sessionForm);
        record = PatientJoinArea.builder().patientInfo(patient).referrals(List.of(referral)).build();
        Area area = new Area();
        area.setId(areaId);
        area.setModules(List.of(ModuleInArea.builder().moduleId(module.getId()).moduleName(module.getName()).build()));
        when(trips.findByAreaId(areaId)).thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        when(modules.findById(module.getId())).thenReturn(Optional.of(module));
        when(modules.findAllById(anyList())).thenReturn(List.of(module));
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(record));
        when(patients.findById(patient.getId())).thenReturn(Optional.of(patient));
        when(registrations.findByAreaIdAndPatientId(areaId, patient.getId())).thenReturn(Optional.of(
                PatientsInArea.builder().areaId(areaId).patientId(patient.getId()).referrals(List.of(referral)).build()));
        User doctor = new User();
        doctor.setId(doctorId);
        doctor.setName("پزشک آزمایشی");
        when(users.findJustNameByIdsIn(anyList())).thenReturn(List.of(doctor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"area", "module", "patient"})
    void exportsBothPhysiotherapySectionsWithEveryRepeatedValue(String exportType) throws Exception {
        try (Workbook workbook = export(exportType)) {
            Sheet sheet = workbook.getSheet(module.getName());
            assertColumn(sheet, "نام اقدام", "1) تمرین\n2) تمرین");
            assertColumn(sheet, "تعداد جلسات", "1) 0\n2) 3");
            assertColumn(sheet, "وضعیت", "1) انجام شده\n2) انجام نشده");
            assertColumn(sheet, "توضیحات", "1) خط اول\nخط دوم\n2) پیگیری");
            assertColumn(sheet, "شماره جلسه", "1) 1\n2) 2");
            assertColumn(sheet, "تاریخ جلسه", "1) 1405/1/1\n2) 1405/1/2");
            assertColumn(sheet, "اقدامات انجام شده", "1) اقدام اول\n2) اقدام دوم");
            assertColumn(sheet, "وضعیت بیمار در جلسه", "1) وضعیت اول\n2) وضعیت دوم");
            assertColumn(sheet, "نیاز به جلسات در روزهای دیگر", "1) دارد\n2) ندارد");
            List<Cell> repeatedCells = nonemptyCells(sheet, column(sheet, "نام اقدام"));
            Cell cell = repeatedCells.get(0);
            assertTrue(cell.getCellStyle().getWrapText());
            assertEquals(VerticalAlignment.TOP, cell.getCellStyle().getVerticalAlignment());
            assertTrue(cell.getRow().getHeightInPoints() > sheet.getDefaultRowHeightInPoints());
            assertTrue(nonemptyCells(sheet, 9).stream().anyMatch(c -> c.getStringCellValue().equals("پزشک آزمایشی")));
            assertTrue(nonemptyCells(sheet, 10).stream().anyMatch(c -> c.getStringCellValue().equals("1405/1/1 - 10:30")));
            if (!exportType.equals("patient")) assertEquals(3, sheet.getPhysicalNumberOfRows());
            if (exportType.equals("area")) assertNotNull(workbook.getSheet("درخواست‌های آزمایشگاه"));
            if (exportType.equals("module")) assertEquals(1, workbook.getNumberOfSheets());
        }
    }

    @Test
    void retainsZeroUnknownOptionsAndMissingOptionalFieldsForASingleEntry() throws Exception {
        actionForm.setAnswers(Arrays.asList(answer(action, "تمرین"), answer(count, 0), answer(status, "OLD_STATUS"),
                answer(notes, null), null));
        sessionForm.setAnswers(List.of());
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            assertColumn(sheet, "نام اقدام", "1) تمرین");
            assertColumn(sheet, "تعداد جلسات", "1) 0");
            assertColumn(sheet, "وضعیت", "1) OLD_STATUS");
            assertEquals("", sheet.getRow(2).getCell(column(sheet, "توضیحات")).getStringCellValue());
            assertEquals("", sheet.getRow(2).getCell(column(sheet, "شماره جلسه")).getStringCellValue());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"area", "module", "patient"})
    void skipsMalformedAnswersWhileRetainingValidWorkbookValues(String exportType) throws Exception {
        SimpleQuestion ordinary = field("Ordinary answer", AnswerType.TEXT);
        SimpleQuestion choice = field("Choice answer", AnswerType.TICK);
        choice.setOptions(List.of(new PairValue("YES", "Selected")));
        SimpleQuestion unanswered = field("Unanswered", AnswerType.TEXT);
        TableQuestion table = table("Table");
        actionSection.setQuestions(List.of(ordinary, choice, unanswered, table, actionGroup));
        actionForm.setAnswers(Arrays.asList(
                PatientAnswer.builder().answer("Missing question ID").build(),
                null,
                PatientAnswer.builder().questionId(new ObjectId()).answer("Unknown question").build(),
                answer(ordinary, null), answer(choice, null), answer(table, null), answer(unanswered, null),
                answer(ordinary, "Kept"), answer(choice, "YES"), answer(table, "Row one__Row two"),
                answer(action, "Repeated"), answer(count, 0)));
        try (Workbook workbook = export(exportType)) {
            Sheet sheet = workbook.getSheet(module.getName());
            assertColumn(sheet, "Ordinary answer", "Kept");
            assertColumn(sheet, "Choice answer", "Selected");
            assertColumn(sheet, "Unanswered");
            int valueColumn = column(sheet, "Unanswered") + 2;
            assertEquals("Row one", text(sheet, 3, valueColumn));
            assertEquals("Row two", text(sheet, 4, valueColumn));
            assertColumn(sheet, "نام اقدام", "1) Repeated");
            assertColumn(sheet, "تعداد جلسات", "1) 0");
            assertColumn(sheet, "شماره جلسه", "1) 1\n2) 2");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"area", "module", "patient"})
    void exportsOrdinaryQuestionsWithMissingAnswerList(String exportType) throws Exception {
        SimpleQuestion ordinary = field("Ordinary answer", AnswerType.TEXT);
        actionSection.setQuestions(List.of(ordinary, actionGroup));
        actionForm.setAnswers(null);
        try (Workbook workbook = export(exportType)) {
            Sheet sheet = workbook.getSheet(module.getName());
            assertColumn(sheet, "Ordinary answer");
            assertColumn(sheet, "نام اقدام");
            assertColumn(sheet, "شماره جلسه", "1) 1\n2) 2");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"no_form", "null_answers", "empty_answers"})
    void exportsBlankCellsWhenRepeatedAnswersAreAbsent(String scenario) throws Exception {
        if (scenario.equals("no_form")) referral.setForms(null);
        else {
            actionForm.setAnswers(scenario.equals("null_answers") ? null : List.of());
            sessionForm.setAnswers(scenario.equals("null_answers") ? null : List.of());
        }
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            for (String header : List.of("نام اقدام", "تعداد جلسات", "وضعیت", "توضیحات", "شماره جلسه"))
                assertEquals("", sheet.getRow(2).getCell(column(sheet, header)).getStringCellValue());
            assertEquals(sheet.getDefaultRowHeightInPoints(), sheet.getRow(2).getHeightInPoints());
        }
    }

    @Test
    void keepsAnswersIsolatedAcrossPatientsAndRepeatedReferrals() throws Exception {
        PatientForm laterForm = form(actionSection);
        laterForm.setAnswers(List.of(answer(action, "ارجاع دوم")));
        record.setReferrals(List.of(referral, referral(laterForm)));
        PatientForm otherForm = form(actionSection);
        otherForm.setAnswers(List.of(answer(action, "بیمار دوم")));
        PatientJoinArea other = PatientJoinArea.builder().patientInfo(patient("بیمار آزمایشی دوم"))
                .referrals(List.of(referral(otherForm))).build();
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(List.of(record, other));
        try (Workbook workbook = export("module")) {
            assertColumn(workbook.getSheetAt(0), "نام اقدام", "1) تمرین\n2) تمرین", "1) ارجاع دوم", "1) بیمار دوم");
            assertEquals(5, workbook.getSheetAt(0).getPhysicalNumberOfRows());
        }
    }

    @Test
    void preservesTitledRepeatedFieldsAndNeighboringQuestionsInsideGroups() throws Exception {
        SimpleQuestion before = field("پیش از بخش", AnswerType.TEXT);
        SimpleQuestion after = field("پس از بخش", AnswerType.TEXT);
        actionGroup.setSectionTitle("درمان‌ها");
        GroupQuestion group = GroupQuestion.builder().id(new ObjectId()).questionType(QuestionType.GROUP)
                .questions(List.of(actionGroup, after)).build();
        actionSection.setQuestions(List.of(before, group));
        actionForm.setAnswers(List.of(answer(before, "قبل"), answer(action, "تمرین"), answer(count, 2), answer(after, "بعد")));
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            assertColumn(sheet, "پیش از بخش", "قبل");
            assertColumn(sheet, "درمان‌ها - نام اقدام", "1) تمرین");
            assertColumn(sheet, "درمان‌ها - تعداد جلسات", "1) 2");
            assertColumn(sheet, "پس از بخش", "بعد");
            assertColumn(sheet, "شماره جلسه", "1) 1\n2) 2");
        }
    }

    @Test
    void keepsTableHeadersAndValuesAlignedBeforeAndAfterRepeatedFields() throws Exception {
        TableQuestion before = table("قبل");
        TableQuestion after = table("بعد");
        SimpleQuestion ordinary = field("یادداشت عادی", AnswerType.TEXT);
        actionSection.setQuestions(List.of(before, actionGroup, ordinary, after));
        List<PatientAnswer> answers = new ArrayList<>(actionForm.getAnswers());
        answers.add(answer(before, "قبل۱__قبل۲"));
        answers.add(answer(after, "بعد۱__بعد۲"));
        answers.add(answer(ordinary, "پایان"));
        actionForm.setAnswers(answers);
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            int actionColumn = column(sheet, "نام اقدام");
            assertEquals("1) تمرین\n2) تمرین", text(sheet, 3, actionColumn));
            assertEquals("پایان", text(sheet, 3, column(sheet, "یادداشت عادی")));
            assertEquals("قبل مقدار", text(sheet, 2, actionColumn - 1));
            assertEquals("قبل۱", text(sheet, 3, actionColumn - 1));
            assertEquals("قبل۲", text(sheet, 4, actionColumn - 1));
            int afterValueColumn = column(sheet, "یادداشت عادی") + 2;
            assertEquals("بعد مقدار", text(sheet, 2, afterValueColumn));
            assertEquals("بعد۱", text(sheet, 3, afterValueColumn));
            assertEquals("بعد۲", text(sheet, 4, afterValueColumn));
            assertColumn(sheet, "شماره جلسه", "1) 1\n2) 2");
            assertTrue(column(sheet, "نام دارو تجویز شده") > afterValueColumn);
            assertTrue(column(sheet, "نام خدمت / خدمات") > column(sheet, "نام دارو تجویز شده"));
        }
    }

    @Test
    void retainsPrescriptionAndLaboratoryValuesAfterTheExpandedQuestionColumns() throws Exception {
        Drug drug = new Drug();
        drug.setName("Synthetic drug");
        PatientDrugJoinModel prescription = new PatientDrugJoinModel();
        prescription.setPatientId(patient.getId());
        prescription.setDrugInfo(drug);
        prescription.setSuggestCount(2);
        prescription.setGiveCount(1);
        prescription.setDescription("Synthetic prescription");
        when(drugs.findByFiltersJoinWithDrug(areaId, module.getId())).thenReturn(List.of(prescription));
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            assertColumn(sheet, "نام اقدام", "1) تمرین\n2) تمرین");
            assertColumn(sheet, "نام دارو تجویز شده", "Synthetic drug");
            assertEquals(2, sheet.getRow(2).getCell(column(sheet, "تعداد دارو تجویز شده")).getNumericCellValue());
            assertColumn(sheet, "توضیح تجویز دارو", "Synthetic prescription");
            assertColumn(sheet, "نام خدمت / خدمات", "CBC ( علت تجویز: آزمایشی ) ");
        }
    }

    @Test
    void reusesWrappedStylesAndPreservesTheLargestRequiredRowHeight() throws Exception {
        actionForm.setAnswers(IntStream.range(0, 8).mapToObj(i -> answer(action, "تمرین " + i)).collect(Collectors.toList()));
        sessionForm.setAnswers(List.of(answer(sessionNumber, "1")));
        List<PatientJoinArea> records = IntStream.range(0, 12).mapToObj(i -> PatientJoinArea.builder()
                .patientInfo(patient("بیمار آزمایشی " + i)).referrals(List.of(referral(actionForm, sessionForm))).build())
                .collect(Collectors.toList());
        when(registrations.findPatientsByAreaId(areaId)).thenReturn(records);
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            int actionColumn = column(sheet, "نام اقدام");
            short style = sheet.getRow(2).getCell(actionColumn).getCellStyle().getIndex();
            for (int row = 2; row < sheet.getPhysicalNumberOfRows(); row++) {
                assertEquals(style, sheet.getRow(row).getCell(actionColumn).getCellStyle().getIndex());
                assertEquals(style, sheet.getRow(row).getCell(column(sheet, "شماره جلسه")).getCellStyle().getIndex());
                assertTrue(sheet.getRow(row).getHeightInPoints() >= 8 * sheet.getDefaultRowHeightInPoints());
            }
            assertTrue(workbook.getNumCellStyles() < 12);
        }
    }

    @Test
    void retainsAllLongMultilineTextWhileCappingTheDisplayedRowHeight() throws Exception {
        String value = "یادداشت\n".repeat(100);
        actionForm.setAnswers(List.of(answer(notes, value)));
        try (Workbook workbook = export("module")) {
            Sheet sheet = workbook.getSheetAt(0);
            assertColumn(sheet, "توضیحات", "1) " + value);
            assertEquals(409, sheet.getRow(2).getHeightInPoints());
        }
    }

    private Workbook export(String type) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        if (type.equals("patient")) patientReports.patientReport(patient.getId(), areaId, response);
        else reports.getAreaReport(null, false, null, areaId, type.equals("module") ? module.getId() : null, response);
        assertEquals(200, response.getStatus());
        return WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray()));
    }

    private SimpleQuestion field(String label, AnswerType type) {
        return SimpleQuestion.builder().id(new ObjectId()).questionType(QuestionType.SIMPLE).question(label).answerType(type).build();
    }

    private MultiAnswerQuestion repeated(String title, Question... fields) {
        return MultiAnswerQuestion.builder().id(new ObjectId()).questionType(QuestionType.MULTI_ANSWER)
                .sectionTitle(title).questions(Arrays.asList(fields)).build();
    }

    private Patient patient(String name) {
        Patient value = Patient.builder().name(name).identifier("SYNTHETIC-ID").phone("00000000000")
                .birthDate(LocalDateTime.of(2000, 1, 1, 0, 0)).insurance(Insurance.NONE).ageType(AgeType.ADULT).sex(Sex.FEMALE).build();
        value.setId(new ObjectId());
        return value;
    }

    private PatientForm form(SubModule subModule) {
        PatientForm form = PatientForm.builder().subModuleId(subModule.getId()).doctorId(doctorId).answers(List.of()).build();
        ReflectionTestUtils.setField(form, "createdAt", LocalDateTime.of(2026, 3, 21, 10, 30));
        return form;
    }

    private PatientReferral referral(PatientForm... forms) {
        PatientReferral value = PatientReferral.builder().moduleId(module.getId()).recepted(true).forms(Arrays.asList(forms))
                .experiments(List.of(PatientExperiment.builder().doctorId(doctorId).experiment(Experiment.CBC).description("آزمایشی").build())).build();
        value.setId(new ObjectId());
        return value;
    }

    private PatientAnswer answer(Question field, Object value) {
        return PatientAnswer.builder().questionId(field.getId()).answer(value).build();
    }

    private TableQuestion table(String title) {
        return TableQuestion.builder().id(new ObjectId()).questionType(QuestionType.TABLE).rowsCount(2)
                .firstColumn(List.of(title + " سطر۱", title + " سطر۲")).headers(List.of(title + " عنوان", title + " مقدار"))
                .answerType(AnswerType.TEXT).build();
    }

    private int column(Sheet sheet, String header) {
        for (Cell cell : sheet.getRow(1))
            if (header.equals(cell.getStringCellValue())) return cell.getColumnIndex();
        fail("Missing header: " + header);
        return -1;
    }

    private List<Cell> nonemptyCells(Sheet sheet, int column) {
        List<Cell> cells = new ArrayList<>();
        for (int row = 2; row <= sheet.getLastRowNum(); row++) {
            Cell cell = sheet.getRow(row) == null ? null : sheet.getRow(row).getCell(column);
            if (cell != null && cell.getCellType() == CellType.STRING && !cell.getStringCellValue().isEmpty()) cells.add(cell);
        }
        return cells;
    }

    private void assertColumn(Sheet sheet, String header, String... values) {
        assertEquals(Arrays.asList(values), nonemptyCells(sheet, column(sheet, header)).stream()
                .map(Cell::getStringCellValue).collect(Collectors.toList()), header);
    }

    private String text(Sheet sheet, int row, int column) {
        return sheet.getRow(row).getCell(column).getStringCellValue();
    }
}
