package four.group.jahadi.Service.Area;

import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.AreaDates;
import four.group.jahadi.Models.Area.ModuleInArea;
import four.group.jahadi.Models.Trip;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AreaUtilsTest {
    private final ObjectId owner = new ObjectId(), doctor = new ObjectId(), secretary = new ObjectId();
    private final ObjectId moduleId = new ObjectId();
    private final ModuleInArea assignment = ModuleInArea.builder().id(new ObjectId()).moduleId(moduleId)
            .members(List.of(doctor)).secretaries(List.of(secretary)).build();
    private final Area area = area();
    private final Trip trip = Trip.builder().areas(List.of(area)).build();

    private Area area() {
        Area value = new Area();
        value.setId(new ObjectId());
        value.setOwnerId(owner);
        value.setModules(List.of(assignment));
        value.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), null)));
        return value;
    }

    @Test
    void areaLookupRequiresTheRequestedAreaAndOwner() {
        assertSame(area, AreaUtils.findArea(trip, area.getId(), owner));
        assertSame(area, AreaUtils.findArea(trip, area.getId()));
        assertThrows(RuntimeException.class, () -> AreaUtils.findArea(trip, area.getId(), doctor));
        assertThrows(RuntimeException.class, () -> AreaUtils.findArea(trip, new ObjectId()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void activeAreaUsesTheLatestActivityInterval(boolean privileged) {
        area.setDates(List.of(new AreaDates(LocalDateTime.now().minusDays(2), LocalDateTime.now().minusDays(1)),
                new AreaDates(LocalDateTime.now().minusMinutes(1), null)));
        assertSame(area, AreaUtils.findStartedArea(trip, area.getId(), privileged));
    }

    @ParameterizedTest
    @ValueSource(strings = {"never-started", "empty-history", "missing-start", "ended", "future"})
    void inactiveAreasProduceADomainValidationError(String state) {
        switch (state) {
            case "never-started": area.setDates(null); break;
            case "empty-history": area.setDates(Collections.emptyList()); break;
            case "missing-start": area.setDates(List.of(new AreaDates(null, null))); break;
            case "ended": area.setDates(List.of(new AreaDates(LocalDateTime.now().minusHours(1), LocalDateTime.now()))); break;
            default: area.setDates(List.of(new AreaDates(LocalDateTime.now().plusHours(1), null)));
        }
        assertThrows(InvalidFieldsException.class, () -> AreaUtils.findStartedArea(trip, area.getId(), false));
    }

    @Test
    void responsibleAccessUsesDefinitionIdAndAreaScopedMembership() {
        assertSame(assignment, AreaUtils.findModule(area, moduleId, doctor));
        assertSame(assignment, AreaUtils.findModule(area, moduleId, owner));
        assertSame(assignment, AreaUtils.findModule(area, moduleId, null));
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, secretary));
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, new ObjectId()));
        assertThrows(InvalidIdException.class, () -> AreaUtils.findModule(area, assignment.getId(), doctor));
    }

    @ParameterizedTest
    @ValueSource(strings = {"owner", "doctor", "secretary"})
    void receptionAccessAllowsEitherAssignedRoleOrTheOwner(String role) {
        ObjectId user = role.equals("owner") ? owner : role.equals("doctor") ? doctor : secretary;
        assertSame(assignment, AreaUtils.findModule(area, moduleId, user, user));
    }

    @Test
    void receptionAccessRejectsUnassignedUsersAndDoesNotGrantDoctorAccessToSecretaries() {
        ObjectId stranger = new ObjectId();
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, stranger, stranger));
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, secretary, null));
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, null, doctor));
        assertSame(assignment, AreaUtils.findModule(area, moduleId, null, secretary));
    }

    @Test
    void missingLegacyRoleListsDenyUnassignedUsersWithoutBreakingTheOtherRole() {
        assignment.setMembers(null);
        assertSame(assignment, AreaUtils.findModule(area, moduleId, secretary, secretary));
        assignment.setSecretaries(null);
        assertThrows(NotAccessException.class, () -> AreaUtils.findModule(area, moduleId, doctor, doctor));
    }
}
