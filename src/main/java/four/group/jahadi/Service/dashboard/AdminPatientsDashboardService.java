package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.groupDashboard.PatientsAnswersDto;
import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Repository.AdminPatientsReportRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.Area.impl.PatientStats;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachePut;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AdminPatientsDashboardService {
    private final AdminPatientsReportRepository repository;
    private final ModuleRepository moduleRepository;

    public List<AreaStat> filterOptions(ObjectId groupId) {
        return repository.filterOptions(groupId);
    }

    @Cacheable(value = "admin-patients-stat", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #moduleId + '_' + #areaId + '_' + #tripId")
    public PatientStats statistics(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        PatientStats result = repository.statistics(moduleId, areaId, tripId, groupId);
        result.setRefreshAt(LocalDateTime.now());
        return result;
    }

    @CachePut(value = "admin-patients-stat", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #moduleId + '_' + #areaId + '_' + #tripId")
    public PatientStats statisticsForceReload(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        return statistics(moduleId, areaId, tripId, groupId);
    }

    @Cacheable(value = "admin-patients-answers", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #moduleId + '_' + #areaId + '_' + #tripId")
    public PatientsAnswersDto answers(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        Module module = moduleRepository.findById(moduleId).orElseThrow(InvalidIdException::new);
        Map<ObjectId, GroupDashboardService.QuestionDigest> questions = PatientAnswerQuestionCollector.collect(module);
        for (Document count : repository.answerCounts(moduleId, areaId, tripId, groupId, questions.keySet())) {
            GroupDashboardService.QuestionDigest question = questions.get(count.getObjectId("questionId"));
            if (question == null || count.get("answer") == null) continue;
            for (GroupDashboardService.OptionDigest option : question.getOptionsDigest()) {
                if (String.valueOf(option.getOption().getKey()).equals(String.valueOf(count.get("answer")))) {
                    option.setCounter(option.getCounter() + ((Number) count.get("count")).intValue());
                }
            }
        }
        return PatientsAnswersDto.builder().data(new ArrayList<>(questions.values())).refreshTime(LocalDateTime.now()).build();
    }

    @CachePut(value = "admin-patients-answers", key = "(#groupId == null ? 'all' : #groupId.toString()) + '_' + #moduleId + '_' + #areaId + '_' + #tripId")
    public PatientsAnswersDto answersForceReload(ObjectId moduleId, ObjectId areaId, ObjectId tripId, ObjectId groupId) {
        return answers(moduleId, areaId, tripId, groupId);
    }
}
