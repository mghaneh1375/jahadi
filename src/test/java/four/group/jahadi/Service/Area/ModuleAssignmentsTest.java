package four.group.jahadi.Service.Area;

import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.TripRepository;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModuleAssignmentsTest {
    private final ObjectId owner = new ObjectId(), member = new ObjectId(), otherMember = new ObjectId();
    private final ObjectId areaId = new ObjectId(), moduleId = new ObjectId(), assignmentId = new ObjectId();
    private final TripRepository trips = mock(TripRepository.class);
    private final ModuleRepository modules = mock(ModuleRepository.class);
    private final ModuleServiceInArea service = new ModuleServiceInArea();
    private final Area area = new Area(), otherArea = new Area();
    private final ModuleInArea assignment = ModuleInArea.builder().id(assignmentId).moduleId(moduleId)
            .members(new ArrayList<>(List.of(member))).secretaries(new ArrayList<>(List.of(otherMember))).build();
    private Trip trip;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "tripRepository", trips);
        ReflectionTestUtils.setField(service, "moduleRepository", modules);
        area.setId(areaId); area.setOwnerId(owner); area.setMembers(List.of(member, otherMember));
        area.setModules(new ArrayList<>(List.of(assignment)));
        otherArea.setId(new ObjectId()); otherArea.setOwnerId(new ObjectId());
        otherArea.setModules(List.of(ModuleInArea.builder().id(new ObjectId()).moduleId(moduleId).members(List.of(member)).build()));
        trip = Trip.builder().areas(List.of(area, otherArea)).build();
        when(trips.findByAreaIdAndOwnerId(areaId, owner)).thenReturn(Optional.of(trip));
    }

    @Test
    void replacingSelectedModulesPreservesAssignmentsAndCreatesSeparateAssignmentIds() {
        Module added = Module.builder().name("Synthetic module").tabName("Synthetic tab").build();
        added.setId(new ObjectId());
        when(modules.findByIds(List.of(moduleId, added.getId()))).thenReturn(List.of(added));
        service.setModules(owner, areaId, List.of(moduleId, added.getId()));
        assertSame(assignment, area.getModules().get(0));
        assertEquals(List.of(member), assignment.getMembers());
        assertEquals(List.of(otherMember), assignment.getSecretaries());
        ModuleInArea created = area.getModules().get(1);
        assertNotNull(created.getId());
        assertNotEquals(added.getId(), created.getId());
        assertEquals(added.getId(), created.getModuleId());
        assertEquals(added.getName(), created.getModuleName());
        assertEquals(added.getTabName(), created.getModuleTabName());
        assertTrue(created.getMembers().isEmpty());
        assertTrue(created.getSecretaries().isEmpty());
        assertEquals(1, otherArea.getModules().size());
        verify(trips).save(trip);
    }

    @Test
    void removalUsesTheAssignmentIdAndOnlyChangesTheRequestedArea() {
        service.removeModule(owner, areaId, List.of(moduleId));
        verify(trips, never()).save(any());
        assertEquals(1, area.getModules().size());
        service.removeModule(owner, areaId, List.of(assignmentId));
        assertTrue(area.getModules().isEmpty());
        assertEquals(1, otherArea.getModules().size());
        verify(trips).save(trip);
    }

    @Test
    void responsibleAssignmentsReplaceOnlyTheRequestedModulesMembers() {
        service.setMembersToModule(owner, areaId, assignmentId, List.of(otherMember));
        assertEquals(List.of(otherMember), assignment.getMembers());
        assertEquals(List.of(otherMember), assignment.getSecretaries());
        assertEquals(List.of(member), otherArea.getModules().get(0).getMembers());
        verify(trips).save(trip);
    }

    @Test
    void secretaryAssignmentsAppendWithoutDuplicatesAndKeepResponsibleUsers() {
        service.addSecretariesToModule(owner, areaId, assignmentId, List.of(member, otherMember, member));
        assertEquals(List.of(otherMember, member), assignment.getSecretaries());
        assertEquals(List.of(member), assignment.getMembers());
        assertTrue(otherArea.getModules().get(0).getSecretaries().isEmpty());
        verify(trips).save(trip);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void usersMustBeMembersOfThisAreaBeforeTheyCanBeAssigned(boolean secretary) {
        assertThrows(InvalidFieldsException.class, () -> assign(secretary, assignmentId, new ObjectId()));
        verify(trips, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void assignmentLookupCannotUseTheDefinitionIdOrAnotherAreasAssignment(boolean secretary) {
        assertThrows(InvalidIdException.class, () -> assign(secretary, moduleId, member));
        assertThrows(InvalidIdException.class, () -> assign(secretary, otherArea.getModules().get(0).getId(), member));
        verify(trips, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void removingStaffAffectsOnlyTheChosenRoleAndRejectsAbsentStaff(boolean secretary) {
        if (secretary) service.removeMemberFromSecretaries(owner, areaId, assignmentId, otherMember);
        else service.removeMemberFromModule(owner, areaId, assignmentId, member);
        assertTrue((secretary ? assignment.getSecretaries() : assignment.getMembers()).isEmpty());
        assertFalse((secretary ? assignment.getMembers() : assignment.getSecretaries()).isEmpty());
        verify(trips).save(trip);
        clearInvocations(trips);
        assertThrows(InvalidIdException.class, () -> {
            if (secretary) service.removeMemberFromSecretaries(owner, areaId, assignmentId, otherMember);
            else service.removeMemberFromModule(owner, areaId, assignmentId, member);
        });
        verify(trips, never()).save(any());
    }

    @Test
    void everyMutationRequiresAreaOwnership() {
        when(trips.findByAreaIdAndOwnerId(areaId, owner)).thenReturn(Optional.empty());
        assertThrows(NotAccessException.class, () -> service.setModules(owner, areaId, List.of(moduleId)));
        assertThrows(NotAccessException.class, () -> service.removeModule(owner, areaId, List.of(assignmentId)));
        assertThrows(NotAccessException.class, () -> assign(false, assignmentId, member));
        assertThrows(NotAccessException.class, () -> assign(true, assignmentId, member));
        assertThrows(NotAccessException.class, () -> service.removeMemberFromModule(owner, areaId, assignmentId, member));
        assertThrows(NotAccessException.class, () -> service.removeMemberFromSecretaries(owner, areaId, assignmentId, otherMember));
        verify(trips, never()).save(any());
        verifyNoInteractions(modules);
    }

    private void assign(boolean secretary, ObjectId assignmentId, ObjectId user) {
        if (secretary) service.addSecretariesToModule(owner, areaId, assignmentId, List.of(user));
        else service.setMembersToModule(owner, areaId, assignmentId, List.of(user));
    }
}
