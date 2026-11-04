package four.group.jahadi.Service.Area;
import four.group.jahadi.DTO.ModuleForms.*;
import four.group.jahadi.Enums.Experiment;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import javax.validation.Validation;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class LaboratoryBatchTest {
 final ObjectId user=new ObjectId(), areaId=new ObjectId(), moduleId=new ObjectId(), patient=new ObjectId(), lab=new ObjectId();
 final TripRepository trips=mock(TripRepository.class);
 final ModuleRepository modules=mock(ModuleRepository.class);
 final PatientsInAreaRepository patients=mock(PatientsInAreaRepository.class);
 final ExperimentServiceInArea service=new ExperimentServiceInArea();
 PatientsInArea registration; Module definition;
 @BeforeEach void setup() {
  ReflectionTestUtils.setField(service,"tripRepository",trips);
  ReflectionTestUtils.setField(service,"moduleRepository",modules);
  ReflectionTestUtils.setField(service,"patientsInAreaRepository",patients);
  Area area=new Area(); area.setId(areaId); area.setOwnerId(user);
  area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1),null)));
  area.setModules(List.of(ModuleInArea.builder().moduleId(moduleId).moduleTabName("doctor").build(),ModuleInArea.builder().moduleId(lab).moduleTabName("آزمایشگاه").build()));
  when(trips.findByAreaIdAndResponsibleId(areaId,user)).thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
  definition=new Module(); definition.setCanSuggestExperiment(true);
  when(modules.findById(moduleId)).thenReturn(Optional.of(definition));
  registration=PatientsInArea.builder().referrals(new ArrayList<>(List.of(PatientReferral.builder().moduleId(moduleId).build()))).build();
  when(patients.findByAreaIdAndPatientId(areaId,patient)).thenReturn(Optional.of(registration));
 }
 ExperimentalBatchDTO data() { var dto=new ExperimentalBatchDTO(); dto.setExperiments(List.of(Experiment.CBC,Experiment.TSH)); dto.setDescription("Synthetic reason"); return dto; }
 @Test void savesFullSetAndOneReferralInOneWrite() {
  service.suggestBatch(user,areaId,moduleId,patient,data());
  var rows=registration.getReferrals().get(0).getExperiments(); assertEquals(2,rows.size());
  assertEquals(Experiment.CBC,rows.get(0).getExperiment()); assertEquals(Experiment.TSH,rows.get(1).getExperiment());
  rows.forEach(row->{assertEquals(user,row.getDoctorId());assertEquals("Synthetic reason",row.getDescription());assertNotNull(row.getId());});
  assertEquals(2,registration.getReferrals().size()); assertEquals(lab,registration.getReferrals().get(1).getModuleId()); verify(patients).save(registration);
 }
 @Test void legacySingleStillWorks() {
  var dto=new ExperimentalFormDTO();dto.setExperiment(Experiment.CBC); service.suggest(user,areaId,moduleId,patient,dto);
  assertEquals(1,registration.getReferrals().get(0).getExperiments().size());verify(patients).save(registration);
 }
 @Test void permissionFailureSavesNothing() {
  definition.setCanSuggestExperiment(false);assertThrows(NotAccessException.class,()->service.suggestBatch(user,areaId,moduleId,patient,data()));verify(patients,never()).save(any());
 }
 @Test void areaFailureSavesNothing() {
  when(trips.findByAreaIdAndResponsibleId(areaId,user)).thenReturn(Optional.empty());assertThrows(NotAccessException.class,()->service.suggestBatch(user,areaId,moduleId,patient,data()));verify(patients,never()).save(any());
 }
 @Test void validatesSelectionsAndReason() {
  try(var factory=Validation.buildDefaultValidatorFactory()) {
   var validator=factory.getValidator();var dto=data();assertTrue(validator.validate(dto).isEmpty());
   dto.setExperiments(List.of());assertFalse(validator.validate(dto).isEmpty());
   dto.setExperiments(List.of(Experiment.CBC,Experiment.CBC));assertFalse(validator.validate(dto).isEmpty());
   dto.setExperiments(Arrays.asList(Experiment.CBC,null));assertFalse(validator.validate(dto).isEmpty());
   dto=data();dto.setDescription("x".repeat(501));assertFalse(validator.validate(dto).isEmpty());
  }
 }
}
