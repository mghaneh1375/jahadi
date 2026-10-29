package four.group.jahadi.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.DTO.SignUp.PersonalSignUpData;
import four.group.jahadi.DTO.SignUp.SignUpStep1ForGroupData;
import four.group.jahadi.DTO.SignUp.SignUpStep3Data;
import four.group.jahadi.DTO.SignUp.UniquenessValidatorData;
import four.group.jahadi.DTO.GroupData;
import four.group.jahadi.DTO.Trip.TripStep1Data;
import four.group.jahadi.Enums.Access;
import four.group.jahadi.Enums.AccountStatus;
import four.group.jahadi.Exception.ConflictException;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Models.Activation;
import four.group.jahadi.Models.Area.Area;
import four.group.jahadi.Models.Area.AreaDates;
import four.group.jahadi.Models.Group;
import four.group.jahadi.Models.GroupAccess;
import four.group.jahadi.Models.Trip;
import four.group.jahadi.Models.User;
import four.group.jahadi.Models.Project;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Security.JwtTokenProvider;
import four.group.jahadi.Security.JwtTokenBlacklist;
import four.group.jahadi.Security.MyUserDetails;
import four.group.jahadi.Utility.Utility;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.SimpleMongoClientDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@EnabledIfSystemProperty(named = "backend.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class GroupDeletionMongoTest {
    private MongoClient client;
    private MongoTemplate mongo;
    private GroupRepository groups;
    private UserRepository users;
    private TripRepository trips;
    private ActivationRepository activations;
    private GroupDeletionService service;
    private UserService signup;
    private MyUserDetails details;
    private JwtTokenProvider tokens;
    private final JwtTokenBlacklist blacklist = new JwtTokenBlacklist();
    private final ConcurrentMapCacheManager caches = new ConcurrentMapCacheManager();
    private final String phone = "09120000001", nid = "1000000001", groupName = "Synthetic group";
    private Group group;
    private User owner, member, unrelated;
    private Trip trip;
    private Area area;
    private LocalDateTime now;

    @BeforeEach
    void setUp() {
        client = MongoClients.create(System.getProperty("backend.mongoUri"));
        SimpleMongoClientDatabaseFactory factory = new SimpleMongoClientDatabaseFactory(client,
                "group_delete_test_" + UUID.randomUUID().toString().replace("-", ""));
        MappingMongoConverter converter = new MappingMongoConverter(factory, new MongoMappingContext());
        converter.setCustomConversions(new MongoConfig().customConversions()); converter.afterPropertiesSet();
        mongo = new MongoTemplate(factory, converter);
        MongoRepositoryFactory repositories = new MongoRepositoryFactory(mongo);
        groups = repositories.getRepository(GroupRepository.class, mock(FilterableRepository.class));
        users = repositories.getRepository(UserRepository.class, mock(FilterableRepository.class));
        trips = repositories.getRepository(TripRepository.class, mock(FilterableRepository.class));
        activations = repositories.getRepository(ActivationRepository.class, mock(FilterableRepository.class));
        mongo.indexOps(Group.class).ensureIndex(new Index().on("name", Sort.Direction.ASC).unique());
        mongo.indexOps(User.class).ensureIndex(new Index().on("nid", Sort.Direction.ASC).unique());
        mongo.indexOps(User.class).ensureIndex(new Index().on("phone", Sort.Direction.ASC).unique());
        service = new GroupDeletionService(groups, users, trips, mongo, caches, blacklist);
        details = new MyUserDetails() {
            @Override public String getSharedKeyBytes() {
                return Base64.getEncoder().encodeToString("synthetic-group-deletion-test-key-only".getBytes(StandardCharsets.UTF_8));
            }
        };
        ReflectionTestUtils.setField(details, "blacklist", blacklist);
        tokens = new JwtTokenProvider(); ReflectionTestUtils.setField(tokens, "myUserDetails", details);
        ReflectionTestUtils.setField(tokens, "blacklist", blacklist);
        signup = new UserService(users, activations, groups, trips, new BCryptPasswordEncoder(4), null, tokens, null, null, null, null, null);

        owner = users.save(User.builder().name("Synthetic owner").nid(nid).phone(phone).accesses(List.of(Access.GROUP))
                .password("old-password").tempCode("old-code").tempCodeExp(System.currentTimeMillis() + 60_000)
                .status(AccountStatus.ACTIVE).build());
        group = Group.builder().name(groupName).code(123456).build(); group.setOwner(owner.getId()); groups.save(group);
        owner.setGroupId(group.getId()); owner.setGroupName(groupName); users.save(owner);
        member = users.save(User.builder().name("Synthetic member").nid("1000000002").phone("09120000002")
                .groupId(group.getId()).groupName(groupName).accesses(List.of(Access.JAHADI)).status(AccountStatus.ACTIVE).build());
        unrelated = users.save(User.builder().name("Other member").nid("1000000003").phone("09120000003")
                .groupId(new ObjectId()).groupName("Other group").accesses(List.of(Access.JAHADI)).status(AccountStatus.ACTIVE).build());
        now = LocalDateTime.now(Utility.tehranZoneId);
        area = new Area(); area.setId(new ObjectId()); area.setName("Historical area"); area.setOwnerId(member.getId());
        area.setMembers(List.of(owner.getId(), member.getId()));
        area.setStartAt(now.minusDays(10)); area.setEndAt(now.minusDays(9));
        area.setDates(List.of(new AreaDates(now.minusDays(10), now.minusDays(9))));
        trip = trips.save(Trip.builder().name("Historical trip").projectId(new ObjectId())
                .startAt(now.minusDays(10)).endAt(now.minusDays(9)).areas(List.of(area))
                .groupsWithAccess(List.of(GroupAccess.builder().groupId(group.getId()).writeAccess(true).build(),
                        GroupAccess.builder().groupId(new ObjectId()).writeAccess(false).build())).build());
    }

    @AfterEach
    void tearDown() {
        try { if (mongo != null) mongo.getDb().drop(); }
        finally { if (client != null) client.close(); }
    }

    @Test
    void softDeletionReleasesIdentifiersDetachesMembersAndPreservesEveryHistoricalReference() throws Exception {
        for (String collection : List.of("project", "patients_in_area", "patient_drug", "drug", "external_referral_service", "warehouse_access_for_group"))
            mongo.getCollection(collection).insertOne(new Document("_id", new ObjectId()).append("group_id", group.getId())
                    .append("area_id", area.getId()).append("doctor_id", owner.getId()));
        Document originalTrip = mongo.getCollection("trip").find().first();
        caches.getCache("user").put(owner.getId(), owner);
        caches.getCache("groupStatisticData").put(group.getId(), "cached");
        activations.save(Activation.builder().phone(phone).nid(nid).validated(true).token("old-activation").build());
        activations.save(Activation.builder().phone("09129999999").user(owner).validated(true).token("embedded-old-user").build());
        Activation otherActivation = activations.save(Activation.builder().phone("09128888888").validated(true).token("unrelated").build());

        remove();

        Group archived = groups.findById(group.getId()).orElseThrow();
        assertNotNull(archived.getRemoveAt()); assertFalse(archived.isActive());
        assertEquals(owner.getId(), archived.getOwner()); assertEquals(groupName, archived.getName());
        assertEquals(groupName, groups.findByIdsIn(List.of(group.getId())).get(0).getName());
        assertEquals(groupName, groups.findDigestByIdsIn(List.of(group.getId())).get(0).getName());
        Document rawGroup = mongo.getCollection("group").find(new Document("_id", group.getId())).first();
        assertEquals("deleted-group-" + group.getId(), rawGroup.getString("name"));
        assertEquals(groupName, rawGroup.getString("deleted_name"));
        groups.save(archived); // A display getter must never put the original name back into the unique slot.
        assertEquals(rawGroup.getString("name"), mongo.getCollection("group").find(new Document("_id", group.getId())).first().getString("name"));

        User archivedOwner = users.findById(owner.getId()).orElseThrow();
        assertNotNull(archivedOwner.getRemoveAt());
        assertEquals("deleted-nid-" + owner.getId(), archivedOwner.getNid());
        assertEquals("deleted-phone-" + owner.getId(), archivedOwner.getPhone());
        assertFalse(mongo.getCollection("user").find(new Document("_id", owner.getId())).first().containsKey("deleted_identity"));
        assertNull(archivedOwner.getPassword()); assertNull(archivedOwner.getTempCode()); assertNull(archivedOwner.getTempCodeExp());
        assertEquals("Synthetic owner", archivedOwner.getName());
        User detached = users.findById(member.getId()).orElseThrow();
        assertNull(detached.getGroupId()); assertNull(detached.getGroupName()); assertNull(detached.getRemoveAt());
        assertEquals(List.of(Access.JAHADI), detached.getAccesses()); assertEquals(member.getPhone(), detached.getPhone());
        assertEquals(unrelated.getGroupId(), users.findById(unrelated.getId()).orElseThrow().getGroupId());
        assertEquals(originalTrip, mongo.getCollection("trip").find().first());
        for (String collection : List.of("project", "patients_in_area", "patient_drug", "drug", "external_referral_service", "warehouse_access_for_group"))
            assertEquals(1, mongo.getCollection(collection).countDocuments());
        assertEquals(1, activations.count()); assertTrue(activations.findById(otherActivation.get_id()).isPresent());
        assertNull(caches.getCache("user").get(owner.getId())); assertNull(caches.getCache("groupStatisticData").get(group.getId()));
        assertEquals(groupName, new ObjectMapper().valueToTree(archived).get("name").asText());
        DrugRepository drugs = new MongoRepositoryFactory(mongo).getRepository(DrugRepository.class, mock(FilterableRepository.class));
        assertEquals(groupName, drugs.findAllJoinByGroup().get(0).getGroupInfo().getName());
    }

    @Test
    void archivedGroupIsUnavailableForSignupAndNewAssignmentsButHistoricalIdsStillResolve() {
        remove();
        assertTrue(groups.findLikeName(".*", Pageable.ofSize(10)).isEmpty());
        assertTrue(groups.findByName(groupName).isEmpty()); assertTrue(groups.findByCode(group.getCode()).isEmpty());
        assertTrue(groups.findByOwner(owner.getId()).isEmpty()); assertTrue(groups.findUndeletedById(group.getId()).isEmpty());
        assertEquals(0, groups.countBy_idIn(List.of(group.getId()))); assertEquals(0, groups.totalCount());
        assertEquals(1, groups.countByCode(group.getCode())); // Keep old invitation codes reserved.
        assertTrue(groups.findById(group.getId()).isPresent());
        SignUpStep3Data dto = new SignUpStep3Data(); dto.setGroupCode(group.getCode());
        assertThrows(InvalidFieldsException.class, () -> signup.checkGroup(dto));
    }

    @Test
    void deletedGroupsCannotBeReactivatedModifiedOrAssignedToNewTrips() {
        remove();
        GroupService groupService = new GroupService(groups, trips, users, null, null, null, null, null);
        assertThrows(InvalidIdException.class, () -> groupService.changeCode(group.getId(), 111111));
        assertThrows(InvalidIdException.class, () -> groupService.update(group.getId(), new GroupData(member.getId(), "Unused name", four.group.jahadi.Enums.Color.WHITE)));
        assertThrows(InvalidIdException.class, () -> groupService.setNewOwner(group.getId(), member.getId()));
        assertThrows(four.group.jahadi.Exception.NotAccessException.class, () -> groupService.toggleActivityStatus(owner.getId()));
        ProjectRepository projects = new MongoRepositoryFactory(mongo).getRepository(ProjectRepository.class, mock(FilterableRepository.class));
        Project project = new Project(); project.setId(trip.getProjectId()); projects.save(project);
        TripService tripService = new TripService(trips, groups, projects, null, null);
        List<TripStep1Data> data = List.of(new TripStep1Data(true, group.getId()));
        assertThrows(InvalidFieldsException.class, () -> tripService.store(project.getId(), data));
        assertThrows(InvalidFieldsException.class, () -> tripService.resetGroupAccessesForTrip(project.getId(), trip.getId(), data));
        assertEquals(1, trips.count());
        assertEquals(group.getId(), trips.findById(trip.getId()).orElseThrow().getGroupsWithAccess().get(0).getGroupId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"trip", "area", "open-activity", "open-ended-trip", "open-ended-area", "shared-read-only"})
    void activeWorkRejectsDeletionBeforeAnyRecordChanges(String kind) {
        switch (kind) {
            case "trip": trip.setStartAt(now.minusDays(1)); trip.setEndAt(now.plusDays(1)); break;
            case "area": area.setStartAt(now.minusDays(1)); area.setEndAt(now.plusDays(1)); break;
            case "open-activity": area.setDates(List.of(new AreaDates(now.minusHours(1), null))); break;
            case "open-ended-trip": trip.setStartAt(now.minusDays(1)); trip.setEndAt(null); break;
            case "open-ended-area": area.setStartAt(now.minusDays(1)); area.setEndAt(null); break;
            default:
                trip.getGroupsWithAccess().get(0).setWriteAccess(false);
                trip.setStartAt(now.minusDays(1)); trip.setEndAt(now.plusDays(1));
        }
        trips.save(trip);
        Document original = mongo.getCollection("group").find().first();
        String ownerToken = tokens.createToken(nid, owner.getAccesses(), group.getId(), owner.getId());
        assertThrows(ConflictException.class, this::remove);
        assertEquals(nid, details.loadUserByUsername(ownerToken).getUsername());
        assertEquals(original, mongo.getCollection("group").find().first());
        assertEquals(nid, users.findById(owner.getId()).orElseThrow().getNid());
        assertEquals(group.getId(), users.findById(member.getId()).orElseThrow().getGroupId());
    }

    @Test
    void futureWorkAndEndedActivityDoNotBlockDeletion() {
        trip.setStartAt(now.plusDays(2)); trip.setEndAt(now.plusDays(3));
        area.setStartAt(now.plusDays(2)); area.setEndAt(now.plusDays(3));
        area.setDates(List.of(new AreaDates(now.minusDays(10), now.minusDays(9))));
        trips.save(trip);
        remove(); assertNotNull(groups.findById(group.getId()).orElseThrow().getRemoveAt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void administratorOwnersAndOwnersOfOtherLiveGroupsAreProtected(boolean administrator) {
        if (administrator) { owner.setAccesses(List.of(Access.GROUP, Access.ADMIN)); users.save(owner); }
        else { Group other = Group.builder().name("Another live group").build(); other.setOwner(owner.getId()); groups.save(other); }
        assertThrows(ConflictException.class, this::remove);
        assertNull(groups.findById(group.getId()).orElseThrow().getRemoveAt());
        assertNull(users.findById(owner.getId()).orElseThrow().getRemoveAt());
    }

    @Test
    void unknownGroupReturnsNotFoundAndRepeatedDeletionDoesNotTouchNewRegistrations() {
        assertThrows(InvalidIdException.class, () -> service.remove(new ObjectId()));
        remove();
        User replacement = users.save(User.builder().nid(nid).phone(phone).accesses(List.of(Access.JAHADI)).build());
        Document archived = mongo.getCollection("group").find().first();
        remove();
        assertEquals(archived, mongo.getCollection("group").find().first());
        assertNull(users.findById(replacement.getId()).orElseThrow().getRemoveAt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void freedIdentifiersSupportFreshPersonalOrGroupSignupWithNewIds(boolean groupSignup) {
        remove();
        signup.checkUniqueness(new UniquenessValidatorData(nid, phone));
        activation();
        if (groupSignup) {
            SignUpStep1ForGroupData dto = new SignUpStep1ForGroupData();
            dto.setName("New owner"); dto.setNid(nid); dto.setPhone(phone); dto.setPassword("test-password");
            dto.setToken("synthetic-activation-token"); dto.setGroupName(groupName);
            signup.groupStore(dto);
            Group newGroup = groups.findByName(groupName).orElseThrow();
            assertNotEquals(group.getId(), newGroup.getId());
        } else {
            PersonalSignUpData dto = new PersonalSignUpData();
            dto.setName("New volunteer"); dto.setNid(nid); dto.setPhone(phone); dto.setPassword("test-password");
            dto.setToken("synthetic-activation-token");
            Group destination = groups.save(Group.builder().name("Active destination").code(654321).build());
            dto.setGroupCode(destination.getCode());
            signup.newSignUp(dto);
            assertEquals(destination.getId(), users.findByNID(nid).orElseThrow().getGroupId());
        }
        User replacement = users.findByNID(nid).orElseThrow();
        assertNotEquals(owner.getId(), replacement.getId()); assertNull(replacement.getRemoveAt());
        assertTrue(users.findById(owner.getId()).orElseThrow().getRemoveAt() != null);
    }

    @Test
    void oldOwnerAndMemberTokensAreRejectedAndNidReuseDoesNotChangeWhoAmI() {
        String ownerToken = tokens.createToken(nid, owner.getAccesses(), group.getId(), owner.getId());
        String ownerWithoutGroupToken = tokens.createToken(nid, owner.getAccesses(), null, owner.getId());
        String memberToken = tokens.createToken(member.getNid(), member.getAccesses(), group.getId(), member.getId());
        String unrelatedToken = tokens.createToken(unrelated.getNid(), unrelated.getAccesses(), unrelated.getGroupId(), unrelated.getId());
        assertEquals(nid, details.loadUserByUsername(ownerToken).getUsername());
        remove();
        User replacement = users.save(User.builder().nid(nid).phone(phone).accesses(List.of(Access.JAHADI)).build());
        assertThrows(UsernameNotFoundException.class, () -> details.loadUserByUsername(ownerToken));
        assertThrows(UsernameNotFoundException.class, () -> details.loadUserByUsername(ownerWithoutGroupToken));
        assertThrows(UsernameNotFoundException.class, () -> details.loadUserByUsername(memberToken));
        MockHttpServletRequest request = new MockHttpServletRequest(); request.addHeader("Authorization", "Bearer " + ownerToken);
        assertNull(signup.whoAmI(request));
        String freshMember = tokens.createToken(member.getNid(), member.getAccesses(), null, member.getId());
        assertEquals(member.getNid(), details.loadUserByUsername(freshMember).getUsername());
        assertEquals(unrelated.getNid(), details.loadUserByUsername(unrelatedToken).getUsername());
        String freshOwner = tokens.createToken(nid, replacement.getAccesses(), null, replacement.getId());
        assertEquals(nid, details.loadUserByUsername(freshOwner).getUsername());
    }

    @Test
    void multipleArchivedGroupsAndOwnersDoNotCollideUnderUniqueIndexes() {
        remove();
        User secondOwner = users.save(User.builder().nid(nid).phone(phone).accesses(List.of(Access.GROUP)).build());
        Group secondGroup = Group.builder().name(groupName).code(654321).build(); secondGroup.setOwner(secondOwner.getId()); groups.save(secondGroup);
        secondOwner.setGroupId(secondGroup.getId()); users.save(secondOwner);
        service.remove(secondGroup.getId());
        assertEquals(2, groups.count());
        assertNotEquals(users.findById(owner.getId()).orElseThrow().getNid(), users.findById(secondOwner.getId()).orElseThrow().getNid());
        assertEquals(0, users.countByNID(nid)); assertEquals(0, users.countByPhone(phone));
    }

    private void activation() {
        activations.save(Activation.builder().phone(phone).validated(true).token("synthetic-activation-token")
                .createdAt(System.currentTimeMillis()).build());
    }
    private void remove() { service.remove(group.getId()); }
}
