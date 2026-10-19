package four.group.jahadi.Service.dashboard;

import four.group.jahadi.DTO.profile.ActiveTripsCartable;
import four.group.jahadi.DTO.profile.AreaStat;
import four.group.jahadi.DTO.profile.ModuleStat;
import four.group.jahadi.Enums.Sex;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.Area.impl.AreaPatientCount;
import four.group.jahadi.Repository.Area.impl.CombinedId;
import four.group.jahadi.Repository.Area.impl.PatientStatistics;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ActiveTripsReportServiceTest {
    private final TripRepository trips = mock(TripRepository.class);
    private final PatientsInAreaRepository patients = mock(PatientsInAreaRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ActiveTripsReportService service = new ActiveTripsReportService(trips, patients, users);

    @Test
    void globalReportUsesAllGroupsAndCountsPatientsAndModulesWithinEachActiveArea() {
        ObjectId firstTrip = new ObjectId();
        ObjectId moduleId = new ObjectId();
        User male = new User(); male.setId(new ObjectId()); male.setSex(Sex.MALE);
        User female = new User(); female.setId(new ObjectId()); female.setSex(Sex.FEMALE);
        User unknown = new User(); unknown.setId(new ObjectId());
        Area active = area(-1, 1);
        active.setMembers(List.of(male.getId(), female.getId(), unknown.getId()));
        active.setModules(List.of(ModuleInArea.builder().moduleId(moduleId).moduleName("پزشکی").build()));
        Area otherGroup = area(-1, 1);
        otherGroup.setModules(null); otherGroup.setMembers(null);
        Trip first = Trip.builder().name("اردوی اول").areas(List.of(active, area(-3, -2), area(2, 3))).build();
        first.setId(firstTrip);
        Trip second = Trip.builder().name("اردوی دوم").areas(List.of(otherGroup)).build(); second.setId(new ObjectId());
        when(trips.findActiveTripsFull(any())).thenReturn(List.of(first, second));
        when(users.findByIdsIn(anyList())).thenReturn(List.of(male, female, unknown));
        when(patients.getPatientStatisticsByAreasAndModules(anyList(), anyList())).thenReturn(List.of(
                new PatientStatistics(new CombinedId(active.getId(), moduleId), 7, 4, null)));
        when(patients.getTotalPatientsByAreas(anyList())).thenReturn(List.of(new AreaPatientCount(active.getId(), 9)));
        ActiveTripsCartable result = service.allActiveTrips();
        assertEquals(2, result.getActiveTrips().size());
        AreaStat row = result.getActiveTrips().get(0);
        assertEquals(firstTrip, row.getTripId());
        assertEquals(9, row.getTotalPatients());
        assertEquals(1, row.getMaleMembers()); assertEquals(1, row.getFemaleMembers());
        ModuleStat module = row.getModuleStats().get(0);
        assertEquals(7, module.getPatients()); assertEquals(4, module.getReceptedPatients());
        assertEquals(3, module.getWaitingPatients());
        assertEquals(0, result.getActiveTrips().get(1).getTotalPatients());
        assertTrue(result.getActiveTrips().get(1).getModuleStats().isEmpty());
        verify(trips, never()).findActiveTripFullByGroupId(any(), any());
        verify(patients).getPatientStatisticsByAreasAndModules(eq(List.of(active.getId(), otherGroup.getId())), eq(List.of(moduleId)));
    }

    @Test
    void groupReportsKeepTheGroupQueryAndDoNotFallBackToGlobalAccess() {
        ObjectId group = new ObjectId();
        when(trips.findActiveTripFullByGroupId(eq(group), any())).thenReturn(List.of());
        assertTrue(service.forGroup(group).getActiveTrips().isEmpty());
        verify(trips).findActiveTripFullByGroupId(eq(group), any());
        verify(trips, never()).findActiveTripsFull(any());
        verifyNoInteractions(patients, users);
        assertThrows(NullPointerException.class, () -> service.forGroup(null));
    }

    @Test
    void emptyGlobalReportReturnsAnEmptyListWithoutPatientOrUserQueries() {
        when(trips.findActiveTripsFull(any())).thenReturn(List.of());
        assertTrue(service.allActiveTrips().getActiveTrips().isEmpty());
        verifyNoInteractions(patients, users);
    }

    private Area area(int startDays, int endDays) {
        Area area = new Area(); area.setId(new ObjectId()); area.setName("منطقه نمونه");
        area.setStartAt(LocalDateTime.now().plusDays(startDays));
        area.setEndAt(LocalDateTime.now().plusDays(endDays));
        return area;
    }
}
