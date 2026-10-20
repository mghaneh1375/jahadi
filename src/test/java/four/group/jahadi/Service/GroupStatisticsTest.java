package four.group.jahadi.Service;

import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.ExternalReferralService;
import four.group.jahadi.Models.Group;
import four.group.jahadi.Models.GroupAccess;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class GroupStatisticsTest {
    private final ObjectId groupId = new ObjectId();
    private final GroupRepository groups = mock(GroupRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ProjectRepository projects = mock(ProjectRepository.class);
    private final ExternalReferralRepository referrals = mock(ExternalReferralRepository.class);
    private final PatientsInAreaRepository patients = mock(PatientsInAreaRepository.class);
    private final ProjectService projectService = mock(ProjectService.class);
    private final TripService tripService = new TripService(trips, groups, projects, users, null);
    private final GroupService service = new GroupService(groups, trips, users, projectService, tripService, referrals, patients, null);

    @Test
    void selectedGroupStatisticsSkipUnconfiguredAreasAndMissingCosts() {
        Area area = new Area(); area.setId(new ObjectId());
        when(trips.findByGroupId(groupId)).thenReturn(List.of(new Trip(),
                Trip.builder().areas(Arrays.asList(area, null, area, new Area())).build()));
        when(users.countByGroupId(groupId)).thenReturn(12);
        when(patients.countByAreaIds(List.of(area.getId()))).thenReturn(34);
        when(referrals.findByAreaIds(List.of(area.getId()))).thenReturn(List.of(
                ExternalReferralService.builder().totalCost(100L).build(),
                ExternalReferralService.builder().build(),
                ExternalReferralService.builder().totalCost(50L).build()));

        var result = service.statisticData(groupId).getBody();

        assertNotNull(result);
        assertEquals(12, result.get("members"));
        assertEquals(34, result.get("postRef"));
        assertEquals(3, result.get("totalRefs"));
        assertEquals(150L, result.get("totalCosts"));
        assertEquals(List.of(), result.get("activeTrips"));
        verify(projectService).myProjectsNeedAction(groupId);
        verify(trips).findActivesOrNotStartedProjectsByGroupId(any(), eq(groupId));
    }

    @Test
    void newlyRegisteredGroupsWithoutTripsReturnAnEmptyOverview() {
        var result = service.statisticData(groupId).getBody();
        assertNotNull(result);
        assertEquals(0, result.get("members"));
        assertEquals(0, result.get("postRef"));
        assertEquals(0L, result.get("totalCosts"));
        assertEquals(0, result.get("totalRefs"));
        assertEquals(List.of(), result.get("activeProjects"));
        assertEquals(List.of(), result.get("activeTrips"));
        verify(referrals).findByAreaIds(List.of());
    }

    @Test
    void activeAreasWithMissingOwnersOrGroupsStillRenderTheirAvailableInformation() {
        Area area = new Area(); area.setId(new ObjectId()); area.setName("Synthetic area"); area.setCity("Synthetic city");
        area.setOwnerId(new ObjectId());
        Trip trip = Trip.builder().areas(Arrays.asList(area, null))
                .groupsWithAccess(Arrays.asList(GroupAccess.builder().groupId(groupId).build(), null)).build();
        when(trips.findActivesOrNotStartedProjectsByGroupId(any(), eq(groupId))).thenReturn(List.of(new Trip(), trip));

        var result = tripService.inProgressTripsForGroupAccess(groupId).getBody();

        assertNotNull(result); assertEquals(1, result.size());
        assertEquals("Synthetic area", result.get(0).getName());
        assertEquals("Synthetic city", result.get(0).getCity());
        assertEquals(area.getOwnerId(), result.get(0).getAreaOwner().getId());
        assertNull(result.get(0).getAreaOwner().getName());
        assertEquals(List.of(), result.get(0).getGroups());
    }

    @Test
    void activeAreaDigestsUseTheSelectedGroupsStoredOwnerAndCollaborators() {
        User owner = User.builder().name("Synthetic owner").build(); owner.setId(new ObjectId());
        Group group = Group.builder().name("Synthetic group").build(); group.setId(groupId);
        Area area = new Area(); area.setName("Synthetic area"); area.setOwnerId(owner.getId());
        when(trips.findActivesOrNotStartedProjectsByGroupId(any(), eq(groupId))).thenReturn(List.of(
                Trip.builder().areas(List.of(area)).groupsWithAccess(List.of(GroupAccess.builder().groupId(groupId).build())).build()));
        when(groups.findDigestByIdsIn(List.of(groupId))).thenReturn(List.of(group));
        when(users.findDigestByIdsIn(List.of(owner.getId()))).thenReturn(List.of(owner));

        var result = tripService.inProgressTripsForGroupAccess(groupId).getBody();
        assertNotNull(result);
        assertEquals("Synthetic owner", result.get(0).getAreaOwner().getName());
        assertEquals(groupId, result.get(0).getGroups().get(0).getId());
        assertEquals("Synthetic group", result.get(0).getGroups().get(0).getName());
    }
}
