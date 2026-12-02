package four.group.jahadi.Service.Area;
import four.group.jahadi.Repository.ModuleRepository;
import org.bson.types.ObjectId;
public final class DentalDefinitionLookup {
 private DentalDefinitionLookup() {}
 public static boolean isScreening(ModuleRepository repo,ObjectId module,ObjectId section) {
  return repo.findById(module).map(m -> "DENTAL_SCREENING".equals(m.getSemanticKey()) && m.getSubModules()!=null && m.getSubModules().stream().anyMatch(s -> section.equals(s.getId()) && "DENTAL_SCREENING".equals(s.getSemanticKey()))).orElse(false);
 }
 public static boolean isDentition(ModuleRepository repo,ObjectId module,ObjectId section,ObjectId question) {
  return repo.findById(module).map(m -> m.getSubModules()!=null && m.getSubModules().stream().filter(s -> section.equals(s.getId())).anyMatch(s -> s.getQuestions()!=null && s.getQuestions().stream().anyMatch(q -> question.equals(q.getId()) && "DENTITION".equals(q.getSemanticKey())))).orElse(false);
 }
}
