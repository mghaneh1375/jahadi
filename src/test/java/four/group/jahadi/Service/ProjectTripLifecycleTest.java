package four.group.jahadi.Service;

import four.group.jahadi.DTO.ProjectData;
import four.group.jahadi.DTO.Trip.TripStep1Data;
import four.group.jahadi.DTO.Trip.TripStep2Data;
import four.group.jahadi.Enums.Color;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.GroupAccess;
import four.group.jahadi.Models.Project;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.GroupRepository;
import four.group.jahadi.Repository.ProjectRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Service.Area.AreaService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProjectTripLifecycleTest {
    private final ObjectId projectId = new ObjectId(), tripId = new ObjectId(), groupId = new ObjectId(), otherGroup = new ObjectId(), user = new ObjectId();
    private final ProjectRepository projects = mock(ProjectRepository.class);
    private final GroupRepository groups = mock(GroupRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final AreaService areas = mock(AreaService.class);
    private final TripService tripService = new TripService(trips, groups, projects, null, areas);
    private final ProjectService projectService = new ProjectService(projects, groups, null, trips, tripService);
    private final Project project = Project.builder().name("Synthetic project")
            .startAt(LocalDateTime.of(2020, 1, 1, 0, 0)).endAt(LocalDateTime.of(2035, 1, 1, 0, 0)).build();
    private final Trip trip = Trip.builder().projectId(projectId).groupsWithAccess(List.of(access(groupId, true))).build();
    private final TripStep2Data update = new TripStep2Data("Synthetic trip", 1767225600000L, 1769904000000L, "08:00", "18:00");

    @BeforeEach
    void setUp() {
        project.setId(projectId); trip.setId(tripId);
        when(projects.findById(projectId)).thenReturn(Optional.of(project));
        when(trips.findById(tripId)).thenReturn(Optional.of(trip));
    }

    @Test
    void projectsNeedingActionIncludeTripsWhoseAreasHaveNotBeenConfigured() {
        when(projects.findActivesByOwner(eq(List.of(groupId)), any())).thenReturn(List.of(project));
        when(trips.findNeedActionByGroupId(any(), eq(groupId), eq(projectId))).thenReturn(List.of(trip));

        List<Project> result = projectService.myProjectsNeedAction(groupId);

        assertEquals(1, result.size());
        assertEquals(tripId, result.get(0).getTripDigests().get(0).getId());
        assertTrue(result.get(0).getTripDigests().get(0).getAreas().isEmpty());
    }

    @Test
    void projectCreationDeduplicatesGroupOwnershipAndKeepsEachTripsReadWriteAccess() {
        ProjectData data = new ProjectData("Synthetic project", Color.WHITE, 1767225600000L, 1798761600000L,
                List.of(List.of(new TripStep1Data(true, groupId), new TripStep1Data(false, otherGroup)),
                        List.of(new TripStep1Data(true, groupId))));
        when(groups.countBy_idIn(List.of(groupId, otherGroup))).thenReturn(2);
        when(projects.insert(any(Project.class))).thenAnswer(invocation -> {
            Project value = invocation.getArgument(0); value.createId(); return value;
        });
        Project created = projectService.store(data).getBody();
        assertEquals(List.of(groupId, otherGroup), created.getGroupIds());
        assertEquals("Synthetic project", created.getName());
        assertTrue(created.getStartAt().isBefore(created.getEndAt()));
        ArgumentCaptor<Trip> added = ArgumentCaptor.forClass(Trip.class);
        verify(trips, times(2)).save(added.capture());
        for (Trip value : added.getAllValues()) assertEquals(created.getId(), value.getProjectId());
        assertEquals(2, added.getAllValues().get(0).getGroupsWithAccess().size());
        assertTrue(added.getAllValues().get(0).getGroupsWithAccess().get(0).getWriteAccess());
        assertFalse(added.getAllValues().get(0).getGroupsWithAccess().get(1).getWriteAccess());
        assertEquals(1, added.getAllValues().get(1).getGroupsWithAccess().size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void duplicateProjectNamesAndUnknownGroupsPreventEveryInsert(boolean duplicateName) {
        ProjectData data = new ProjectData("Synthetic project", Color.WHITE, 1767225600000L, 1798761600000L,
                List.of(List.of(new TripStep1Data(true, groupId))));
        if (duplicateName) when(projects.countByName(data.getName())).thenReturn(1);
        else when(groups.countBy_idIn(List.of(groupId))).thenReturn(0);
        assertThrows(InvalidFieldsException.class, () -> projectService.store(data));
        verify(projects, never()).insert(any(Project.class));
        verifyNoInteractions(trips);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void adminsAndGroupsWithWriteAccessCanUpdateTripsWithinProjectDates(boolean admin) {
        if (admin) trip.setGroupsWithAccess(List.of());
        tripService.update(tripId, update, admin, groupId);
        assertEquals("Synthetic trip", trip.getName());
        assertTrue(trip.getStartAt().isAfter(project.getStartAt()));
        assertTrue(trip.getEndAt().isBefore(project.getEndAt()));
        verify(trips).save(trip);
    }

    @ParameterizedTest
    @ValueSource(strings = {"read-only", "other-group", "unassigned"})
    void groupTripUpdatesRequireWriteAccessForThatExactGroup(String kind) {
        trip.setGroupsWithAccess(kind.equals("unassigned") ? List.of() : List.of(access(kind.equals("other-group") ? otherGroup : groupId, kind.equals("other-group"))));
        assertThrows(NotAccessException.class, () -> tripService.update(tripId, update, false, groupId));
        verify(trips, never()).save(any());
        verifyNoInteractions(projects);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void tripDatesCannotExtendOutsideTheContainingProject(boolean beforeStart) {
        if (beforeStart) project.setStartAt(LocalDateTime.of(2030, 1, 1, 0, 0));
        else project.setEndAt(LocalDateTime.of(2020, 1, 1, 0, 0));
        assertThrows(InvalidFieldsException.class, () -> tripService.update(tripId, update, false, groupId));
        verify(trips, never()).save(any());
    }

    @Test
    void tripDeletionCleansEmbeddedAreasBeforeDeletingTheContainingTrip() {
        Area first = new Area(), second = new Area();
        first.setId(new ObjectId()); second.setId(new ObjectId());
        trip.setAreas(List.of(first, second));
        trip.setStartAt(LocalDateTime.now().plusDays(2));
        tripService.removeTrip(trip, user, "synthetic-user", groupId);
        InOrder order = inOrder(areas, trips);
        order.verify(areas).remove(trip, first.getId(), user, "synthetic-user", false, groupId);
        order.verify(areas).remove(trip, second.getId(), user, "synthetic-user", false, groupId);
        order.verify(trips).delete(trip);
    }

    @Test
    void startedTripsCannotBeDeletedOrTriggerAreaCleanup() {
        trip.setStartAt(LocalDateTime.now().minusDays(1));
        assertThrows(InvalidFieldsException.class, () -> tripService.removeTrip(trip, user, "synthetic-user", groupId));
        verify(trips, never()).delete(any(Trip.class));
        verifyNoInteractions(areas);
    }

    @Test
    void tripRemovalRequiresTheRequestedProjectAndTripPair() {
        when(trips.findTripByProjectIdAndId(projectId, tripId)).thenReturn(Optional.empty());
        assertThrows(InvalidIdException.class, () -> tripService.removeTripFromProject(projectId, tripId, user, "synthetic-user", groupId));
        verify(trips, never()).delete(any(Trip.class));
        verifyNoInteractions(areas);
    }

    @Test
    void futureProjectDeletionCleansTripsBeforeRemovingTheProject() {
        project.setStartAt(LocalDateTime.now().plusDays(3));
        when(trips.findTripByProjectId(projectId)).thenReturn(List.of(trip));
        projectService.remove(projectId, user, "synthetic-user", groupId);
        InOrder order = inOrder(trips, projects);
        order.verify(trips).delete(trip);
        order.verify(projects).delete(project);
    }

    @Test
    void startedProjectsCannotBeDeleted() {
        project.setStartAt(LocalDateTime.now().minusDays(1));
        assertThrows(InvalidFieldsException.class, () -> projectService.remove(projectId, user, "synthetic-user", groupId));
        verify(projects, never()).delete(any(Project.class));
        verifyNoInteractions(trips, areas);
    }

    @Test
    void groupProjectLookupDoesNotUseTheVolunteerScope() {
        when(projects.findByOwner(List.of(groupId))).thenReturn(List.of(project));
        assertEquals(List.of(project), projectService.myProjects(groupId, user).getBody());
        verifyNoInteractions(trips);
    }

    private GroupAccess access(ObjectId group, boolean write) {
        return GroupAccess.builder().groupId(group).writeAccess(write).build();
    }
}
