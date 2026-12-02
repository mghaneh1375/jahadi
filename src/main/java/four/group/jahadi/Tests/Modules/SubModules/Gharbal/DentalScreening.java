package four.group.jahadi.Tests.Modules.SubModules.Gharbal;

import four.group.jahadi.Enums.Module.*;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.SubModule;
import java.util.*;
import org.bson.types.ObjectId;

public class DentalScreening {

    public static SubModule external() {
        return SubModule.builder()
            .id(new ObjectId())
            .name("ارجاع به مراکز درمانی")
            .questions(
                Arrays.asList(
                    SimpleQuestion.builder()
                        .id(new ObjectId())
                        .questionType(QuestionType.SIMPLE)
                        .answerType(AnswerType.TEXT)
                        .question("ارجاع به")
                        .build(),
                    SimpleQuestion.builder()
                        .id(new ObjectId())
                        .questionType(QuestionType.SIMPLE)
                        .answerType(AnswerType.LONG_TEXT)
                        .question("علت ارجاع")
                        .build()
                )
            )
            .build();
    }

    public static SubModule make() {
        var questions =
            new ArrayList<four.group.jahadi.Models.Question.Question>();
        String[] labels = {
            "دندان‌بندی",
            "علت مراجعه",
            "سابقه بیماری دارد",
            "شرح سابقه بیماری",
            "داروهای مصرفی",
        };
        for (int i = 0; i < labels.length; i++) {
            var q = SimpleQuestion.builder()
                .id(new ObjectId())
                .questionType(QuestionType.SIMPLE)
                .semanticKey(i == 0 ? "DENTITION" : null)
                .question(labels[i])
                .answerType(
                    i == 0
                        ? AnswerType.SELECT
                        : i == 2
                          ? AnswerType.TICK
                          : AnswerType.LONG_TEXT
                )
                .build();
            if (i == 0) q.setOptions(
                Arrays.asList(
                    new four.group.jahadi.Utility.PairValue(
                        "ADULT",
                        "بزرگسال — دائمی"
                    ),
                    new four.group.jahadi.Utility.PairValue(
                        "CHILD",
                        "کودک — شیری"
                    )
                )
            );
            if (i == 2) q.setOptions(
                Arrays.asList(
                    new four.group.jahadi.Utility.PairValue("YES", "دارد")
                )
            );
            questions.add(q);
        }
        return SubModule.builder()
            .id(new ObjectId())
            .semanticKey("DENTAL_SCREENING")
            .name("غربالگری دندانپزشکی")
            .questions(questions)
            .build();
    }
}
