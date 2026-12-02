package four.group.jahadi.Service.Area;

import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening;
import java.util.List;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DentalScreeningDefinitionTest {
    @Test void usesStoredIdsAndDoesNotMatchUnrelatedFormsOrQuestions() {
        ObjectId formId = new ObjectId(), questionId = new ObjectId();
        SubModule stored = SubModule.builder().id(formId).name("غربالگری دندانپزشکی")
            .questions(List.of(SimpleQuestion.builder().id(questionId).question("دندان‌بندی").build())).build();
        Module module = Module.builder().subModules(List.of(stored)).build();
        assertEquals(questionId, DentalScreening.dentitionQuestionId(module, formId).orElseThrow());
        assertTrue(DentalScreening.dentitionQuestionId(module, new ObjectId()).isEmpty());
        stored.setName("فرم دیگر");
        assertTrue(DentalScreening.dentitionQuestionId(module, formId).isEmpty());
        assertTrue(DentalScreening.dentitionQuestionId(null).isEmpty());
    }

    @Test void restoredDefinitionWorksWithCurrentModelAndDoesNotReplacePersistedIds() {
        SubModule first = DentalScreening.make(), second = DentalScreening.make();
        assertTrue(DentalScreening.dentitionQuestionId(first).isPresent());
        assertNotEquals(first.getId(), second.getId());
        assertNotEquals(DentalScreening.dentitionQuestionId(first), DentalScreening.dentitionQuestionId(second));
        assertEquals("ارجاع به مراکز درمانی", DentalScreening.external().getName());
    }
}
