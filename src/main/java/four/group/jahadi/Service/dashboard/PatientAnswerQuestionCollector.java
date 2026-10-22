package four.group.jahadi.Service.dashboard;

import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.*;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Utility.PairValue;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PatientAnswerQuestionCollector {
    private static final Set<AnswerType> CHOICE_TYPES = EnumSet.of(
            AnswerType.TICK, AnswerType.SELECT, AnswerType.RADIO,
            AnswerType.CHECKBOX, AnswerType.MULTI_SELECT);

    private PatientAnswerQuestionCollector() {
    }

    static Map<ObjectId, GroupDashboardService.QuestionDigest> collect(Module module) {
        Map<ObjectId, GroupDashboardService.QuestionDigest> result = new LinkedHashMap<>();
        if (module.getSubModules() != null) {
            for (SubModule subModule : module.getSubModules()) {
                if (subModule != null) collect(subModule.getQuestions(), result);
            }
        }
        return result;
    }

    private static void collect(List<? extends Question> definitions,
                                Map<ObjectId, GroupDashboardService.QuestionDigest> result) {
        if (definitions == null) return;
        for (Question definition : definitions) {
            if (definition instanceof CheckListGroupQuestion) {
                CheckListGroupQuestion checklist = (CheckListGroupQuestion) definition;
                if (checklist.getQuestions() != null) {
                    // Checklist children inherit their choices from the parent, even without an answer type.
                    for (SimpleQuestion question : checklist.getQuestions()) add(question, checklist.getOptions(), result);
                }
            } else if (definition instanceof GroupQuestion) {
                collect(((GroupQuestion) definition).getQuestions(), result);
            } else if (definition instanceof ListQuestion) {
                collect(((ListQuestion) definition).getQuestions(), result);
            } else if (definition instanceof MultiAnswerQuestion) {
                collect(((MultiAnswerQuestion) definition).getQuestions(), result);
            } else if (definition instanceof SimpleQuestion) {
                SimpleQuestion question = (SimpleQuestion) definition;
                if (CHOICE_TYPES.contains(question.getAnswerType())) add(question, question.getOptions(), result);
            }
        }
    }

    private static void add(SimpleQuestion question, List<PairValue> choices,
                            Map<ObjectId, GroupDashboardService.QuestionDigest> result) {
        if (question == null || question.getId() == null || choices == null) return;
        List<GroupDashboardService.OptionDigest> options = new ArrayList<>();
        for (PairValue choice : choices) {
            if (choice != null && choice.getKey() != null) options.add(new GroupDashboardService.OptionDigest(choice, 0));
        }
        if (!options.isEmpty()) result.put(question.getId(), new GroupDashboardService.QuestionDigest(question.getQuestion(), options));
    }
}
