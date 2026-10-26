package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.groupDashboard.PatientsAnswersDto;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.*;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Repository.AdminPatientsReportRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.Area.impl.GroupedAnswer;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Utility.PairValue;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PatientAnswerReportTest {
    enum Dashboard { GROUP, ADMIN }

    private final ObjectId moduleId = new ObjectId(), areaId = new ObjectId(), tripId = new ObjectId(), groupId = new ObjectId();
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final PatientsInAreaRepository groupRepository = mock(PatientsInAreaRepository.class);
    private final AdminPatientsReportRepository adminRepository = mock(AdminPatientsReportRepository.class);

    @ParameterizedTest
    @EnumSource(Dashboard.class)
    void allChoiceTypesAreIncludedWhileFreeInputsAndTablesAreExcluded(Dashboard dashboard) {
        List<Question> definitions = new ArrayList<>();
        List<String> expected = new ArrayList<>();
        for (AnswerType type : AnswerType.values()) {
            definitions.add(choice(type.name(), type));
            if (Set.of(AnswerType.TICK, AnswerType.SELECT, AnswerType.RADIO, AnswerType.CHECKBOX, AnswerType.MULTI_SELECT).contains(type)) {
                expected.add(type.name());
            }
        }
        definitions.add(TableQuestion.builder().id(new ObjectId()).questionType(QuestionType.TABLE)
                .answerType(AnswerType.SELECT).build());

        PatientsAnswersDto report = report(dashboard, module(definitions), List.of());
        assertEquals(expected, texts(report));
        for (GroupDashboardService.QuestionDigest question : report.getData()) {
            assertEquals(2, question.getOptionsDigest().size());
            assertEquals("بله", question.getOptionsDigest().get(0).getOption().getValue());
            assertEquals(0, question.getOptionsDigest().get(0).getCounter());
        }
    }

    @ParameterizedTest
    @EnumSource(Dashboard.class)
    void visionChoicesHearingDropdownsAndNestedRepeatedChoicesAreDiscoveredInDefinitionOrder(Dashboard dashboard) {
        SimpleQuestion glasses = choice("عینک مطالعه", AnswerType.TICK, QuestionType.CHECK_LIST);
        SimpleQuestion sunglasses = choice("عینک آفتابی", AnswerType.TICK, QuestionType.CHECK_LIST);
        SimpleQuestion right = choice("R", AnswerType.SELECT), left = choice("L", AnswerType.SELECT);
        SimpleQuestion checklistChild = SimpleQuestion.builder().id(new ObjectId()).question("سابقه شنوایی").build();
        // A checklist child's own options must not replace the shared parent options.
        checklistChild.setOptions(List.of(new PairValue("child", "unused")));
        CheckListGroupQuestion checklist = CheckListGroupQuestion.builder().questionType(QuestionType.CHECK_LIST)
                .options(List.of(new PairValue("parent", "گزینه مشترک"))).questions(List.of(checklistChild)).build();
        SimpleQuestion repeated = choice("وضعیت جلسه", AnswerType.TICK);
        GroupQuestion hearing = GroupQuestion.builder().questionType(QuestionType.GROUP).questions(List.of(
                right, left,
                GroupQuestion.builder().questions(List.of(checklist)).build(),
                ListQuestion.builder().questionType(QuestionType.LIST).questions(List.of(
                        MultiAnswerQuestion.builder().questionType(QuestionType.MULTI_ANSWER).questions(List.of(
                                GroupQuestion.builder().questions(List.of(repeated, choice("توضیحات", AnswerType.LONG_TEXT))).build()
                        )).build()
                )).build()
        )).build();
        Module module = Module.builder().subModules(List.of(
                SubModule.builder().name("بینایی").questions(List.of(glasses, sunglasses, choice("ADD", AnswerType.TEXT))).build(),
                SubModule.builder().name("شنوایی").questions(List.of(hearing)).build())).build();

        PatientsAnswersDto report = report(dashboard, module, List.of(
                new GroupedAnswer(glasses.getId(), List.of("yes")),
                new GroupedAnswer(right.getId(), List.of("no")),
                new GroupedAnswer(checklistChild.getId(), List.of("parent", "child")),
                new GroupedAnswer(repeated.getId(), List.of("yes", "yes", "no"))));

        assertEquals(List.of("عینک مطالعه", "عینک آفتابی", "R", "L", "سابقه شنوایی", "وضعیت جلسه"), texts(report));
        assertEquals(1, counter(report, "عینک مطالعه", "yes"));
        assertEquals(0, counter(report, "عینک آفتابی", "yes"));
        assertEquals(1, counter(report, "R", "no"));
        assertEquals(1, counter(report, "سابقه شنوایی", "parent"));
        assertEquals(2, counter(report, "وضعیت جلسه", "yes"));
        assertEquals(1, counter(report, "وضعیت جلسه", "no"));
        Set<ObjectId> ids = Set.of(glasses.getId(), sunglasses.getId(), right.getId(), left.getId(), checklistChild.getId(), repeated.getId());
        if (dashboard == Dashboard.GROUP) verify(groupRepository).getPatientsAnswers(moduleId, areaId, tripId, groupId, ids);
        else verify(adminRepository).answerCounts(moduleId, areaId, tripId, null, ids);
    }

    @ParameterizedTest
    @EnumSource(Dashboard.class)
    void obsoleteMissingAndUnrelatedAnswersAreIgnoredAndNumericBooleanKeysWork(Dashboard dashboard) {
        SimpleQuestion field = choice("اختیارات", AnswerType.CHECKBOX);
        field.setOptions(Arrays.asList(null, new PairValue(null, "invalid"), new PairValue(0, "صفر"), new PairValue(false, "خیر")));
        PatientsAnswersDto report = report(dashboard, module(List.of(field)), List.of(
                new GroupedAnswer(field.getId(), Arrays.asList("0", "0", "false", "removed", "", null)),
                new GroupedAnswer(new ObjectId(), List.of("0")),
                new GroupedAnswer(field.getId(), null),
                new GroupedAnswer(null, List.of("0"))));
        assertEquals(2, report.getData().get(0).getOptionsDigest().size());
        assertEquals(2, counter(report, "اختیارات", "0"));
        assertEquals(1, counter(report, "اختیارات", "false"));
    }

    @ParameterizedTest
    @EnumSource(Dashboard.class)
    void absentDefinitionsAndNonChoiceModulesReturnEmptyTimestampedReports(Dashboard dashboard) {
        SimpleQuestion missingId = SimpleQuestion.builder().question("missing id").answerType(AnswerType.TICK)
                .options(List.of(new PairValue("yes", "بله"))).build();
        SimpleQuestion missingOptions = choice("missing options", AnswerType.SELECT);
        missingOptions.setOptions(null);
        SimpleQuestion emptyOptions = choice("empty options", AnswerType.SELECT);
        emptyOptions.setOptions(Collections.emptyList());
        for (Module module : List.of(Module.builder().build(), Module.builder().subModules(Arrays.asList(null,
                SubModule.builder().build())).build(), module(Arrays.asList(null, missingId, missingOptions, emptyOptions,
                choice("notes", AnswerType.TEXT), GroupQuestion.builder().build(), ListQuestion.builder().build(),
                MultiAnswerQuestion.builder().build(), CheckListGroupQuestion.builder().build())))) {
            PatientsAnswersDto report = report(dashboard, module, List.of());
            assertTrue(report.getData().isEmpty());
            assertNotNull(report.getRefreshTime());
        }
    }

    private PatientsAnswersDto report(Dashboard dashboard, Module module, List<GroupedAnswer> answers) {
        when(modules.findById(moduleId)).thenReturn(Optional.of(module));
        when(groupRepository.getPatientsAnswers(eq(moduleId), eq(areaId), eq(tripId), eq(groupId), anySet())).thenReturn(answers);
        List<Document> counts = new ArrayList<>();
        for (GroupedAnswer answer : answers) {
            if (answer.getAnswers() == null) continue;
            for (String value : answer.getAnswers()) {
                counts.add(new Document("questionId", answer.getQuestionId()).append("answer", value).append("count", 1));
            }
        }
        when(adminRepository.answerCounts(eq(moduleId), eq(areaId), eq(tripId), isNull(), anySet())).thenReturn(counts);
        PatientsAnswersDto result;
        if (dashboard == Dashboard.GROUP) {
            result = new GroupDashboardService(null, groupRepository, null, null, modules, null, null)
                    .getPatientsAnswers(moduleId, areaId, tripId, groupId).getBody();
        } else {
            result = new AdminPatientsDashboardService(adminRepository, modules).answers(moduleId, areaId, tripId, null);
        }
        assertNotNull(result);
        assertNotNull(result.getRefreshTime());
        return result;
    }

    private Module module(List<Question> questions) {
        return Module.builder().subModules(List.of(SubModule.builder().questions(questions).build())).build();
    }

    private SimpleQuestion choice(String text, AnswerType type) {
        return choice(text, type, QuestionType.SIMPLE);
    }

    private SimpleQuestion choice(String text, AnswerType type, QuestionType questionType) {
        return SimpleQuestion.builder().id(new ObjectId()).question(text).answerType(type).questionType(questionType)
                .options(List.of(new PairValue("yes", "بله"), new PairValue("no", "خیر"))).build();
    }

    private List<String> texts(PatientsAnswersDto report) {
        return report.getData().stream().map(GroupDashboardService.QuestionDigest::getText).collect(Collectors.toList());
    }

    private int counter(PatientsAnswersDto report, String text, String key) {
        return report.getData().stream().filter(question -> text.equals(question.getText())).findFirst().orElseThrow()
                .getOptionsDigest().stream().filter(option -> key.equals(String.valueOf(option.getOption().getKey())))
                .findFirst().orElseThrow().getCounter();
    }
}
