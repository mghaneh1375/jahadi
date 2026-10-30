package four.group.jahadi.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import four.group.jahadi.DTO.SignUp.PersonalSignUpData;
import four.group.jahadi.DTO.SignUp.SignUpData;
import four.group.jahadi.Exception.InvalidCodeException;
import four.group.jahadi.Models.Activation;
import four.group.jahadi.Models.Group;
import four.group.jahadi.Models.User;
import four.group.jahadi.Repository.ActivationRepository;
import four.group.jahadi.Repository.GroupRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Security.JwtTokenProvider;
import org.bson.types.ObjectId;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import javax.validation.Validation;
import javax.validation.ValidatorFactory;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IndividualSignupTest {
    private final UserRepository users = mock(UserRepository.class);
    private final ActivationRepository activations = mock(ActivationRepository.class);
    private final GroupRepository groups = mock(GroupRepository.class);
    private final PasswordEncoder passwords = mock(PasswordEncoder.class);
    private final JwtTokenProvider tokens = mock(JwtTokenProvider.class);
    private final UserService service = new UserService(users, activations, groups, null, passwords,
            null, tokens, null, null, null, null, null);
    private final Activation activation = Activation.builder().phone("09120000001")
            .user(User.builder().nid("1000000001").build()).validated(true)
            .token("synthetic-activation-token").createdAt(System.currentTimeMillis()).build();

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"groupCode\":null}", "{\"groupCode\":\"\"}"})
    void bothSignupPayloadsRejectMissingNullAndEmptyCodes(String json) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            assertFalse(factory.getValidator().validateProperty(
                    mapper.readValue(json, PersonalSignUpData.class), "groupCode").isEmpty());
            assertFalse(factory.getValidator().validateProperty(
                    mapper.readValue(json, SignUpData.class), "groupCode").isEmpty());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void unrecognizedOrArchivedCodeCannotCreateAnAccount(boolean current) {
        when(activations.findByPhone(activation.getPhone())).thenReturn(Optional.of(activation));
        when(groups.findByCode(123456)).thenReturn(Optional.empty());
        assertThrows(InvalidCodeException.class, () -> signup(current, 123456));
        verify(users, never()).insert(any(User.class));
        verify(activations, never()).delete(any(Activation.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void successfulSignupPersistsTheSelectedGroupAndIssuesItsToken(boolean current) {
        Group group = Group.builder().name("Synthetic active group").code(123456).build();
        group.setId(new ObjectId());
        when(activations.findByPhone(activation.getPhone())).thenReturn(Optional.of(activation));
        when(groups.findByCode(123456)).thenReturn(Optional.of(group));
        when(passwords.encode("synthetic-password")).thenReturn("encoded-password");
        when(users.insert(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId(new ObjectId());
            return user;
        });
        signup(current, 123456);
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).insert(saved.capture());
        assertEquals(group.getId(), saved.getValue().getGroupId());
        assertEquals(group.getName(), saved.getValue().getGroupName());
        assertEquals("encoded-password", saved.getValue().getPassword());
        verify(activations).delete(activation);
        verify(tokens).createToken(saved.getValue().getNid(), saved.getValue().getAccesses(),
                group.getId(), saved.getValue().getId());
    }

    private void signup(boolean current, Integer code) {
        if (current) {
            PersonalSignUpData data = new PersonalSignUpData();
            data.setName("Synthetic volunteer"); data.setNid("1000000001");
            data.setPhone(activation.getPhone()); data.setToken(activation.getToken());
            data.setPassword("synthetic-password"); data.setGroupCode(code);
            service.newSignUp(data);
        } else {
            SignUpData data = new SignUpData();
            data.setPhone(activation.getPhone()); data.setPassword("synthetic-password"); data.setGroupCode(code);
            service.signUp(data);
        }
    }
}
