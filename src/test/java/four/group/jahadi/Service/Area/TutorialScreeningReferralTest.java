package four.group.jahadi.Service.Area;

import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TutorialScreeningReferralTest {
    @ParameterizedTest @ValueSource(ints={0,1,2,3})
    void refersOnlyToAssignedScreeningsAndPreservesExistingReferrals(int count) {
        ObjectId user = new ObjectId(), areaId = new ObjectId(), patientId = new ObjectId();
        PatientsInAreaRepository patients = mock(PatientsInAreaRepository.class);
        TripRepository trips = mock(TripRepository.class);
        PatientServiceInArea service = new PatientServiceInArea(patients,null,null,null,trips,null,null,null);
        List<ModuleInArea> modules = new ArrayList<>();
        String[] names = {"غربالگری پایه", "غربالگری دندانپزشکی", "غربالگری روان"};
        for (int i=0;i<count;i++) modules.add(ModuleInArea.builder().moduleId(new ObjectId()).moduleName(names[i]).build());
        modules.add(ModuleInArea.builder().moduleId(new ObjectId()).moduleName("پزشکی").build());
        Area area = Area.builder().id(areaId).name("Synthetic area").ownerId(user).modules(modules)
                .dates(List.of(new AreaDates(LocalDateTime.now().minusHours(1),null))).build();
        when(trips.findActiveByAreaIdAndTrainerId(eq(areaId),eq(user),any())).thenReturn(Optional.of(Trip.builder().areas(List.of(area)).build()));
        PatientsInArea patient = PatientsInArea.builder().referrals(new ArrayList<>()).build();
        when(patients.findByAreaIdAndPatientId(areaId,patientId)).thenReturn(Optional.of(patient));
        service.setPatientTrainStatus(user,areaId,patientId,true);
        assertEquals(count, patient.getReferrals().size());
        List<PatientReferral> original = new ArrayList<>(patient.getReferrals());
        if (count > 0) original.get(0).setRecepted(true);
        service.setPatientTrainStatus(user,areaId,patientId,true);
        assertEquals(original,patient.getReferrals());
        service.setPatientTrainStatus(user,areaId,patientId,false);
        assertEquals(original,patient.getReferrals());
        assertFalse(patient.getTrained());
    }
}
