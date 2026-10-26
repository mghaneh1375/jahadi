package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.groupDashboard.PatientsAnswersDto;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.SubModule;
import four.group.jahadi.Models.Question.CheckListGroupQuestion;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Repository.AdminPatientsReportRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import four.group.jahadi.Utility.PairValue;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminPatientsDashboardServiceTest {
    @Test
    void patientRefreshReplacesOnlyTheSelectedScope() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminPatientsReportRepository repository = context.getBean(AdminPatientsReportRepository.class);
            AdminPatientsDashboardService service = context.getBean(AdminPatientsDashboardService.class);
            ObjectId area = new ObjectId();
            PatientStats all = new PatientStats();
            PatientStats filtered = new PatientStats();
            PatientStats fresh = new PatientStats();
            when(repository.statistics(null, null, null, null)).thenReturn(all);
            when(repository.statistics(null, area, null, null)).thenReturn(filtered, fresh);
            assertSame(all, service.statistics(null, null, null, null));
            assertSame(filtered, service.statistics(null, area, null, null));
            assertSame(filtered, service.statistics(null, area, null, null));
            assertNotNull(filtered.getRefreshAt());
            assertSame(fresh, service.statisticsForceReload(null, area, null, null));
            assertSame(fresh, service.statistics(null, area, null, null));
            assertSame(all, service.statistics(null, null, null, null));
            verify(repository).statistics(null, null, null, null);
            verify(repository, times(2)).statistics(null, area, null, null);
        }
    }

    @Test
    void checklistAnswersKeepKnownOptionsIgnoreLegacyValuesAndRefreshTheCorrectScope() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminPatientsReportRepository repository = context.getBean(AdminPatientsReportRepository.class);
            ModuleRepository modules = context.getBean(ModuleRepository.class);
            AdminPatientsDashboardService service = context.getBean(AdminPatientsDashboardService.class);
            ObjectId moduleId = new ObjectId();
            ObjectId questionId = new ObjectId();
            ObjectId area = new ObjectId();
            ObjectId trip = new ObjectId();
            SimpleQuestion question = SimpleQuestion.builder().id(questionId).questionType(QuestionType.SIMPLE).question("خدمت نمونه").build();
            CheckListGroupQuestion checklist = CheckListGroupQuestion.builder().questionType(QuestionType.CHECK_LIST)
                    .questions(List.of(question)).options(List.of(new PairValue("yes", "بله"), new PairValue("no", "خیر"))).build();
            Module module = Module.builder().subModules(List.of(SubModule.builder().questions(List.of(checklist)).build())).build();
            when(modules.findById(moduleId)).thenReturn(Optional.of(module));
            when(repository.answerCounts(moduleId, area, trip, null, Set.of(questionId))).thenReturn(List.of(
                    count(questionId, "yes", 2), count(questionId, "deleted-option", 10)), List.of(count(questionId, "no", 3)));
            PatientsAnswersDto first = service.answers(moduleId, area, trip, null);
            assertEquals("خدمت نمونه", first.getData().get(0).getText());
            assertEquals(2, first.getData().get(0).getOptionsDigest().get(0).getCounter());
            assertEquals(0, first.getData().get(0).getOptionsDigest().get(1).getCounter());
            assertNotNull(first.getRefreshTime());
            assertSame(first, service.answers(moduleId, area, trip, null));
            PatientsAnswersDto fresh = service.answersForceReload(moduleId, area, trip, null);
            assertEquals(0, fresh.getData().get(0).getOptionsDigest().get(0).getCounter());
            assertEquals(3, fresh.getData().get(0).getOptionsDigest().get(1).getCounter());
            assertSame(fresh, service.answers(moduleId, area, trip, null));
            verify(repository, times(2)).answerCounts(moduleId, area, trip, null, Set.of(questionId));
        }
    }

    @Test
    void moduleWithoutChecklistQuestionsReturnsAnEmptyTimestampedReport() {
        AdminPatientsReportRepository repository = mock(AdminPatientsReportRepository.class);
        ModuleRepository modules = mock(ModuleRepository.class);
        ObjectId moduleId = new ObjectId();
        when(modules.findById(moduleId)).thenReturn(Optional.of(Module.builder().build()));
        PatientsAnswersDto result = new AdminPatientsDashboardService(repository, modules).answers(moduleId, null, null, null);
        assertTrue(result.getData().isEmpty());
        assertNotNull(result.getRefreshTime());
    }

    @Test
    void selectedGroupsUseSeparatePatientCaches() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(Config.class)) {
            AdminPatientsReportRepository repository = context.getBean(AdminPatientsReportRepository.class);
            AdminPatientsDashboardService service = context.getBean(AdminPatientsDashboardService.class);
            ObjectId firstGroup = new ObjectId();
            ObjectId secondGroup = new ObjectId();
            PatientStats first = new PatientStats();
            PatientStats second = new PatientStats();
            when(repository.statistics(null, null, null, firstGroup)).thenReturn(first);
            when(repository.statistics(null, null, null, secondGroup)).thenReturn(second);
            assertSame(first, service.statistics(null, null, null, firstGroup));
            assertSame(second, service.statistics(null, null, null, secondGroup));
            assertSame(first, service.statistics(null, null, null, firstGroup));
            verify(repository).statistics(null, null, null, firstGroup);
            verify(repository).statistics(null, null, null, secondGroup);
        }
    }

    private Document count(ObjectId question, String answer, int count) {
        return new Document("questionId", question).append("answer", answer).append("count", count);
    }

    @Configuration
    @EnableCaching
    static class Config {
        @Bean CacheManager cacheManager() { return new ConcurrentMapCacheManager(); }
        @Bean AdminPatientsReportRepository repository() { return mock(AdminPatientsReportRepository.class); }
        @Bean ModuleRepository modules() { return mock(ModuleRepository.class); }
        @Bean AdminPatientsDashboardService service(AdminPatientsReportRepository repository, ModuleRepository modules) {
            return new AdminPatientsDashboardService(repository, modules);
        }
    }
}
