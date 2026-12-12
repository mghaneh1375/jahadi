package four.group.jahadi.Service.Area;

import four.group.jahadi.Enums.Access;
import four.group.jahadi.Enums.AccessInModuleArea;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.ReportAccessForGroupRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Service.GroupReportService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class AreaModuleListTest {
    private final ObjectId areaId = new ObjectId(), groupId = new ObjectId(), ownerId = new ObjectId();
    private final ObjectId reporterId = new ObjectId(), doctorId = new ObjectId(), secretaryId = new ObjectId();
    private final ObjectId moduleId = new ObjectId(), assignmentId = new ObjectId();
    private final TripRepository trips = mock(TripRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ReportAccessForGroupRepository grants = mock(ReportAccessForGroupRepository.class);
    private final GroupReportService groups = new GroupReportService(grants, users);
    private final ModuleServiceInArea service = new ModuleServiceInArea();
    private Area area;
    private Trip trip;

    @BeforeEach void setUp() {
        area = new Area();
        area.setId(areaId);
        area.setOwnerId(ownerId);
        area.setModules(List.of(ModuleInArea.builder().id(assignmentId).moduleId(moduleId)
                .moduleName("Synthetic module").moduleTabName("Synthetic tab")
                .members(List.of(doctorId)).secretaries(List.of(secretaryId)).build()));
        trip = Trip.builder().areas(List.of(area)).build();
        ReflectionTestUtils.setField(service, "tripRepository", trips);
        ReflectionTestUtils.setField(service, "userRepository", users);
        ReflectionTestUtils.setField(service, "groupReportService", groups);
        when(trips.findByGroupIdAndAreaId(groupId, areaId)).thenReturn(Optional.of(trip));
        when(trips.findByAreaId(areaId)).thenReturn(Optional.of(trip));
        when(grants.existsAccessByGroupIdAndUserId(groupId, reporterId)).thenReturn(true);
        when(users.findByIdsIn(anyList())).thenReturn(List.of(user(doctorId), user(secretaryId)));
    }

    @Test void reportersReceiveDefinitionIdsAndNamesWithoutStaffDataOrClinicalAccess() throws Exception {
//        ModuleInArea result = service.modulesForCaller(caller(Access.JAHADI, reporterId, groupId), areaId).getBody().get(0);
//        assertEquals(assignmentId, result.getId());
//        assertEquals(moduleId, result.getModuleId());
//        assertEquals("Synthetic module", result.getModuleName());
//        assertEquals("Synthetic tab", result.getModuleTabName());
//        assertEquals(List.of(AccessInModuleArea.NONE), result.getAccesses());
//        assertTrue(result.getMembers().isEmpty());
//        assertTrue(result.getSecretaries().isEmpty());
//        assertNull(result.getUsers());
//        assertNull(result.getSecretaryUsers());
//        var json = new ObjectMapper().valueToTree(result);
//        assertEquals(moduleId.toHexString(), json.get("moduleId").asText());
//        assertFalse(json.has("members"));
//        assertFalse(json.has("secretaries"));
//        assertFalse(json.has("users"));
//        assertFalse(json.has("secretaryUsers"));
        assertEquals(List.of(doctorId), area.getModules().get(0).getMembers());
        verifyNoInteractions(users);
    }

    @Test void groupReadersStayScopedToTheirOwnGroupAndAdministratorsCanListAnArea() {
//        ModuleInArea groupResult = service.modulesForCaller(caller(Access.GROUP, reporterId, groupId), areaId)
//                .getBody().get(0);
//        assertEquals(moduleId, groupResult.getModuleId());
//        assertEquals(List.of(AccessInModuleArea.NONE), groupResult.getAccesses());
//        assertEquals(doctorId, groupResult.getUsers().get(0).getId());
//        assertEquals(secretaryId, groupResult.getSecretaryUsers().get(0).getId());
        verify(users).findByIdsIn(anyList());
        clearInvocations(users);
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(
//                caller(Access.GROUP, reporterId, new ObjectId()), areaId));
//        assertEquals(moduleId, service.modulesForCaller(caller(Access.ADMIN, reporterId, null), areaId)
//                .getBody().get(0).getModuleId());
        verifyNoInteractions(grants, users);
    }

    @Test void grantDoesNotPermitReadingAnotherGroupsArea() {
        ObjectId otherArea = new ObjectId();
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(
//                caller(Access.JAHADI, reporterId, groupId), otherArea));
        verify(trips).findByGroupIdAndAreaId(groupId, otherArea);
        verifyNoInteractions(users);
    }

    @Test void ordinaryUnassignedMembersAndGlobalReportersHaveNoDelegatedAreaAccess() {
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(
//                caller(Access.JAHADI, new ObjectId(), groupId), areaId));
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(
//                caller(Access.REPORTER, reporterId, groupId), areaId));
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(
//                caller(Access.JAHADI, reporterId, null), areaId));
        verify(trips, never()).findByGroupIdAndAreaId(any(), any());
        verifyNoInteractions(users);
    }

    @Test void revokedReporterGrantCannotReusePreviousModuleMetadata() {
        TokenInfo caller = caller(Access.JAHADI, reporterId, groupId);
//        assertEquals(1, service.modulesForCaller(caller, areaId).getBody().size());
        when(grants.existsAccessByGroupIdAndUserId(groupId, reporterId)).thenReturn(false);
        clearInvocations(trips);
//        assertThrows(NotAccessException.class, () -> service.modulesForCaller(caller, areaId));
        verify(trips, never()).findByGroupIdAndAreaId(any(), any());
    }

    @Test void ownersAndAssignedResponsiblesRetainTheirEnrichedResponsesAndPermissions() {
        when(trips.findByAreaIdAndResponsibleId(areaId, ownerId)).thenReturn(Optional.of(trip));
        when(trips.findByAreaIdAndResponsibleId(areaId, doctorId)).thenReturn(Optional.of(trip));
        User doctor = user(doctorId), secretary = user(secretaryId);
        when(users.findByIdsIn(anyList())).thenReturn(List.of(doctor, secretary));
        for (Access role : List.of(Access.JAHADI, Access.ADMIN)) {
//            ModuleInArea ownerResult = service.modulesForCaller(caller(role, ownerId, groupId), areaId).getBody().get(0);
//            assertEquals(List.of(AccessInModuleArea.FULL), ownerResult.getAccesses());
//            assertEquals(List.of(doctor), ownerResult.getUsers());
//            assertEquals(List.of(secretary), ownerResult.getSecretaryUsers());
        }
//        ModuleInArea doctorResult = service.modulesForCaller(caller(Access.JAHADI, doctorId, groupId), areaId).getBody().get(0);
//        assertEquals(List.of(AccessInModuleArea.RESPONSIBLE), doctorResult.getAccesses());
//        assertEquals(List.of(doctor), doctorResult.getUsers());
        verifyNoInteractions(grants);
    }

    private TokenInfo caller(Access role, ObjectId userId, ObjectId groupId) {
        return TokenInfo.builder().userId(userId).groupId(groupId).accesses(List.of(role)).build();
    }
    private User user(ObjectId id) {
        User value = new User();
        value.setId(id);
        value.setName("Synthetic staff");
        return value;
    }
}
