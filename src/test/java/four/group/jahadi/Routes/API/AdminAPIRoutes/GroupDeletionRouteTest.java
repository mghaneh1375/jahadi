package four.group.jahadi.Routes.API.AdminAPIRoutes;

import four.group.jahadi.Exception.ConflictException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Service.GroupDeletionService;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GroupDeletionRouteTest {
    private final ObjectId group = new ObjectId();
    private final GroupDeletionService service = mock(GroupDeletionService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        AdminGroupAPIRoutes controller = new AdminGroupAPIRoutes();
        ReflectionTestUtils.setField(controller, "groupDeletionService", service);
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new four.group.jahadi.Routes.API.ExceptionHandler()).build();
    }

    @Test
    void deletionUsesGroupIdWithoutAnyConfirmationArgument() throws Exception {
        mvc.perform(delete("/api/admin/group/remove/" + group)).andExpect(status().isNoContent());
        verify(service).remove(group);
    }

    @Test
    void activeWorkProducesAConflictWithTheReasonForTheAdminDialog() throws Exception {
        doThrow(new ConflictException("Active work prevents removal")).when(service).remove(group);
        mvc.perform(delete("/api/admin/group/remove/" + group)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("nok")).andExpect(jsonPath("$.msg").value("Active work prevents removal"));
    }

    @Test
    void unknownAndMalformedGroupsUseTheExistingErrorContracts() throws Exception {
        doThrow(new InvalidIdException()).when(service).remove(group);
        mvc.perform(delete("/api/admin/group/remove/" + group)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/admin/group/remove/invalid")).andExpect(status().isNotAcceptable());
        verify(service).remove(group);
        verifyNoMoreInteractions(service);
    }
}
