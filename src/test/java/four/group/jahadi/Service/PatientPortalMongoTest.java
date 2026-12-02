package four.group.jahadi.Service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mongodb.client.*;
import four.group.jahadi.Config.MongoConfig;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Portal.*;
import four.group.jahadi.Repository.Portal.*;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.*;
import org.springframework.data.mongodb.core.convert.*;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.repository.support.MongoRepositoryFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@EnabledIfSystemProperty(named = "backend.mongoUri", matches = "mongodb://127\\.0\\.0\\.1:[0-9]+/?")
class PatientPortalMongoTest {
  MongoClient client;
  MongoTemplate mongo;
  PatientPortalService service;
  ObjectId patientId = new ObjectId(), area = new ObjectId(), staff = new ObjectId();
  Patient p;
  PatientsInArea registration;
  TripRepository trips;

  @BeforeEach
  void setup() {
    client = MongoClients.create(System.getProperty("backend.mongoUri"));
    var factory =
        new SimpleMongoClientDatabaseFactory(
            client, "portal_test_" + UUID.randomUUID().toString().replace("-", ""));
    var converter = new MappingMongoConverter(factory, new MongoMappingContext());
    converter.setCustomConversions(new MongoConfig().customConversions());
    converter.afterPropertiesSet();
    mongo = new MongoTemplate(factory, converter);
    new PortalIndexes(mongo).ensureIndexes();
    trips = mock(TripRepository.class);
    when(trips.findActiveByAreaIdAndDispatcherId(any(), any(), any()))
        .thenReturn(Optional.of(new Trip()));
    var repos = new MongoRepositoryFactory(mongo);
    var accountRepo =
        repos.getRepository(PortalAccountRepository.class, new PortalAccountRepositoryImpl(mongo));
    var tokens = new four.group.jahadi.Security.JwtTokenProvider();
    var blacklist = new four.group.jahadi.Security.JwtTokenBlacklist();
    var details =
        new four.group.jahadi.Security.MyUserDetails() {
          @Override
          public String getSharedKeyBytes() {
            return java.util.Base64.getEncoder()
                .encodeToString(
                    "portal-tests-only-signing-key-1234567890"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
          }
        };
    org.springframework.test.util.ReflectionTestUtils.setField(details, "blacklist", blacklist);
    org.springframework.test.util.ReflectionTestUtils.setField(tokens, "myUserDetails", details);
    org.springframework.test.util.ReflectionTestUtils.setField(tokens, "blacklist", blacklist);
    service =
        new PatientPortalService(
            new BCryptPasswordEncoder(4),
            trips,
            mock(PhpPdfConverter.class),
            repos.getRepository(
                four.group.jahadi.Repository.PatientRepository.class,
                mock(four.group.jahadi.Repository.FilterableRepository.class)),
            repos.getRepository(
                four.group.jahadi.Repository.Area.PatientsInAreaRepository.class,
                mock(four.group.jahadi.Repository.FilterableRepository.class)),
            repos.getRepository(
                four.group.jahadi.Repository.ModuleRepository.class,
                mock(four.group.jahadi.Repository.FilterableRepository.class)),
            repos.getRepository(
                four.group.jahadi.Repository.UserRepository.class,
                mock(four.group.jahadi.Repository.FilterableRepository.class)),
            repos.getRepository(PortalPrescriptionRepository.class),
            repos.getRepository(PortalDentalRecordRepository.class),
            repos.getRepository(PortalDentalImageRepository.class),
            accountRepo,
            repos.getRepository(PortalKeyRepository.class),
            repos.getRepository(PortalChallengeRepository.class),
            repos.getRepository(PortalReceiptRepository.class),
            tokens,
            new four.group.jahadi.Security.PatientLoginRateLimiter());
    p =
        Patient.builder()
            .identifier("synthetic-identifier")
            .name("Synthetic patient")
            .ageType(four.group.jahadi.Enums.AgeType.ADULT)
            .build();
    p.setId(patientId);
    mongo.save(p);
    registration =
        PatientsInArea.builder()
            .patientId(patientId)
            .areaId(area)
            .referrals(new ArrayList<>())
            .build();
    registration.createId();
    mongo.save(registration);
    service.provision(staff, area, patientId, false, true);
  }

  @AfterEach
  void cleanup() {
    mongo.getDb().drop();
    client.close();
  }

  String login() {
    return service.login(p.getIdentifier(), p.getIdentifier(), "test").get("token").toString();
  }

  String active() {
    service.setNewPassword(p.getIdentifier(), "Patient123", "setup");
    return service.login(p.getIdentifier(), "Patient123", "test").get("token").toString();
  }

  @Test
  void availabilityDoesNotIssueATokenOrCreateAccount() {
    Map<String, Object> status = service.availability(p.getIdentifier(), "availability");
    assertEquals(true, status.get("loginAvailable"));
    assertEquals(true, status.get("passwordSetupRequired"));
    assertFalse(status.containsKey("token"));
    assertTrue(mongo.findAll(PortalAccount.class).isEmpty());
    assertThrows(RuntimeException.class, () -> service.me("not-a-jwt"));
    assertThrows(
        RuntimeException.class,
        () -> service.challenge("not-a-jwt", "key", "bad", "phone", "", "", ""));
  }

  @Test
  void passwordChangeRevokesPreviousJwt() {
    String first = active();
    String current =
        service.changePassword(first, "Patient123", "Changed456").get("token").toString();
    assertThrows(RuntimeException.class, () -> service.me(first));
    assertEquals("Synthetic patient", service.me(current).get("name"));
  }

  @Test
  void returningReceptionDoesNotResetPassword() {
    String token = active();
    service.provision(staff, area, patientId, false, true);
    assertEquals("Synthetic patient", service.me(token).get("name"));
    assertThrows(RuntimeException.class, () -> login());
  }

  @Test
  void ownershipAndExcludedFields() {
    String token = active();
    assertEquals(1, service.areas(token).size());
    assertThrows(RuntimeException.class, () -> service.visits(token, new ObjectId().toHexString()));
    assertFalse(service.me(token).containsKey("password"));
    assertTrue(service.visits(token, registration.getId().toHexString()).isEmpty());
  }

  @Test
  void resetRevokesJwtAndRequiresPasswordSetup() {
    String token = active();
    service.provision(staff, area, patientId, true, true);
    assertThrows(RuntimeException.class, () -> service.me(token));
    assertEquals(
        true, service.availability(p.getIdentifier(), "availability").get("passwordSetupRequired"));
    assertThrows(RuntimeException.class, () -> login());
    service.setNewPassword(p.getIdentifier(), "Reset789", "setup");
    String current = service.login(p.getIdentifier(), "Reset789", "test").get("token").toString();
    assertEquals("Synthetic patient", service.me(current).get("name"));
  }

  @Test
  void keyProofAndRevocation() throws Exception {
    String token = active();
    KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
    g.initialize(new ECGenParameterSpec("secp256r1"));
    KeyPair k = g.generateKeyPair();
    Map<String, Object> challenge =
        service.challenge(
            token,
            "key",
            Base64.getEncoder().encodeToString(k.getPublic().getEncoded()),
            "phone",
            "",
            "",
            "");
    assertThrows(
        RuntimeException.class,
        () -> service.complete(token, (String) challenge.get("id"), "invalid"));
    Signature s = Signature.getInstance("SHA256withECDSA");
    s.initSign(k.getPrivate());
    s.update(Base64.getDecoder().decode((String) challenge.get("payload")));
    String sig = Base64.getEncoder().encodeToString(s.sign());
    service.complete(token, (String) challenge.get("id"), sig);
    service.complete(token, (String) challenge.get("id"), sig);
    assertEquals(1, service.keys(token).size());
    service.revoke(token, (String) challenge.get("id"));
    assertTrue(service.keys(token).get(0).get("revoked").equals(true));
  }

  @Test
  void logoutRevokesToken() {
    String token = active();
    service.logout(token);
    assertThrows(RuntimeException.class, () -> service.me(token));
  }

  @Test
  void childCannotBeMarkedEligible() {
    p.setAgeType(four.group.jahadi.Enums.AgeType.CHILD);
    mongo.save(p);
    service.provision(staff, area, patientId, false, true);
    assertFalse(service.me(active()).get("selfConsentEligible").equals(true));
  }

  String consentRegistration() {
    String module = new ObjectId().toHexString();
    PatientReferral ref = PatientReferral.builder().moduleId(new ObjectId(module)).build();
    ref.createId();
    registration.setReferrals(Collections.singletonList(ref));
    mongo.save(registration);
    DentalRecord d = new DentalRecord();
    d.setId("synthetic-dental");
    d.setRegistrationId(registration.getId().toHexString());
    d.setModuleId(module);
    d.setPatientId(patientId.toHexString());
    d.setAreaId(area.toHexString());
    d.setConsentText("Synthetic exact consent");
    mongo.save(d);
    return module;
  }

  KeyPair signer;
  String signingKey;

  String sign(Map<String, Object> c) throws Exception {
    Signature s = Signature.getInstance("SHA256withECDSA");
    s.initSign(signer.getPrivate());
    s.update(Base64.getDecoder().decode((String) c.get("payload")));
    return Base64.getEncoder().encodeToString(s.sign());
  }

  void enroll(String token) throws Exception {
    KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
    g.initialize(new ECGenParameterSpec("secp256r1"));
    signer = g.generateKeyPair();
    Map<String, Object> c =
        service.challenge(
            token,
            "key",
            Base64.getEncoder().encodeToString(signer.getPublic().getEncoded()),
            "phone",
            "",
            "",
            "");
    signingKey = (String) c.get("id");
    service.complete(token, signingKey, sign(c));
  }

  Map<String, Object> consent(String token, String module) {
    return service.challenge(
        token, "consent", "", "", registration.getId().toHexString(), module, signingKey);
  }

  @Test
  void consentSnapshotRetriesAndNoFormExposure() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> c = consent(token, module);
    String sig = sign(c);
    service.complete(token, (String) c.get("id"), sig);
    service.complete(token, (String) c.get("id"), sig);
    assertEquals(1, service.receipts(token).size());
    PortalReceipt saved = mongo.findAll(PortalReceipt.class).get(0);
    assertEquals("Synthetic exact consent", saved.getConsentText());
    assertTrue(
        PatientPortalService.verify(
            saved.getPublicKey(), saved.getPayload(), saved.getSignature()));
    assertFalse(
        service.dental(token, registration.getId().toHexString(), module).containsKey("forms"));
  }

  @Test
  void consentRejectsChangedText() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> c = consent(token, module);
    DentalRecord changed = mongo.findById("synthetic-dental", DentalRecord.class);
    changed.setConsentText("Changed");
    mongo.save(changed);
    assertThrows(
        RuntimeException.class, () -> service.complete(token, (String) c.get("id"), sign(c)));
    assertTrue(service.receipts(token).isEmpty());
  }

  @Test
  void consentRejectsExpirationAndRevokedKey() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> c = consent(token, module);
    PortalChallenge expired =
        mongo.findById(new ObjectId((String) c.get("id")), PortalChallenge.class);
    expired.setExpires(0);
    mongo.save(expired);
    assertThrows(
        RuntimeException.class, () -> service.complete(token, (String) c.get("id"), sign(c)));
    Map<String, Object> next = consent(token, module);
    service.revoke(token, signingKey);
    assertThrows(
        RuntimeException.class, () -> service.complete(token, (String) next.get("id"), sign(next)));
  }

  @Test
  void receiptsAndImagesRemainPatientScoped() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> c = consent(token, module);
    service.complete(token, (String) c.get("id"), sign(c));
    assertThrows(RuntimeException.class, () -> service.receipt(token, "unrelated-receipt"));
    DentalImage image = new DentalImage();
    image.setId("foreign");
    image.setRecordId("someone-else");
    mongo.save(image);
    assertThrows(
        RuntimeException.class,
        () -> service.image(token, registration.getId().toHexString(), module, "foreign"));
  }

  @Test
  void firstLoginFindsPatientWithoutProvisionedAccount() {
    p.setPortalSelfConsentEligible(false);
    mongo.save(p);
    assertTrue(mongo.findAll(PortalAccount.class).isEmpty());
    assertEquals(
        true, service.availability(p.getIdentifier(), "availability").get("passwordSetupRequired"));
    assertThrows(
        RuntimeException.class, () -> service.setNewPassword(p.getIdentifier(), "weak", "setup"));
    assertTrue(mongo.findAll(PortalAccount.class).isEmpty());
    Map<String, Object> setup = service.setNewPassword(p.getIdentifier(), "Patient123", "setup");
    assertFalse(setup.containsKey("token"));
    assertEquals(patientId, mongo.findAll(PortalAccount.class).get(0).getId());
    String token = service.login(p.getIdentifier(), "Patient123", "test").get("token").toString();
    assertEquals("Synthetic patient", service.me(token).get("name"));
    assertEquals(false, service.me(token).get("selfConsentEligible"));
  }

  @Test
  void unknownPatientAndWrongFirstPasswordCannotEnroll() {
    assertThrows(RuntimeException.class, () -> service.login("unknown", "unknown", "test"));
    assertThrows(RuntimeException.class, () -> service.login(p.getIdentifier(), "wrong", "test"));
    assertTrue(mongo.findAll(PortalAccount.class).isEmpty());
  }

  @Test
  void clientFlagCannotOverwriteAnActiveAccount() {
    service.availability(p.getIdentifier(), "availability");
    service.availability(p.getIdentifier(), "availability");
    service.setNewPassword(p.getIdentifier(), "Patient123", "setup");
    assertThrows(
        RuntimeException.class,
        () -> service.setNewPassword(p.getIdentifier(), "Other456", "setup"));
    assertEquals(
        false,
        service.availability(p.getIdentifier(), "availability").get("passwordSetupRequired"));
    assertNotNull(service.login(p.getIdentifier(), "Patient123", "test").get("token"));
    assertEquals(1, mongo.findAll(PortalAccount.class).size());
  }

  @Test
  void duplicatePatientIdentifiersCannotActivate() {
    Patient duplicate =
        Patient.builder().identifier(p.getIdentifier()).name("Other synthetic patient").build();
    duplicate.createId();
    mongo.save(duplicate);
    assertThrows(
        RuntimeException.class, () -> service.login(p.getIdentifier(), p.getIdentifier(), "test"));
    assertTrue(mongo.findAll(PortalAccount.class).isEmpty());
  }

  @Test
  void everyPortalIdIsStoredAsObjectIdAndApiIdsStayStrings() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    assertTrue(challenge.get("id") instanceof String);
    assertTrue(ObjectId.isValid((String) challenge.get("id")));
    PortalChallenge stored =
        mongo.findById(new ObjectId((String) challenge.get("id")), PortalChallenge.class);
    assertNotNull(stored.getCreatedAt());
    assertNotNull(stored.getNonce());
    assertTrue(stored.getNonce().length() >= 40);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    for (String collection :
        Arrays.asList("portal_accounts", "portal_keys", "portal_challenges", "portal_receipts")) {
      org.bson.Document document = mongo.getCollection(collection).find().first();
      assertNotNull(document, collection);
      assertTrue(document.get("_id") instanceof ObjectId, collection);
      if (document.containsKey("accountId") && document.get("accountId") != null)
        assertTrue(document.get("accountId") instanceof ObjectId, collection);
      if (document.containsKey("patientId"))
        assertTrue(document.get("patientId") instanceof ObjectId, collection);
    }
    assertTrue(service.keys(token).get(0).get("id") instanceof String);
    assertTrue(service.receipts(token).get(0).get("id") instanceof String);
    assertEquals(3, token.split("\\.").length);
    assertFalse(mongo.collectionExists("portal_sessions"));
    assertFalse(mongo.collectionExists("portal_attempts"));
    assertFalse(mongo.collectionExists("portal_access"));
  }

  @Test
  void invalidExternalPortalIdsAreRejected() {
    String token = active();
    assertThrows(RuntimeException.class, () -> service.revoke(token, "not-an-object-id"));
    assertThrows(RuntimeException.class, () -> service.complete(token, "not-an-object-id", "bad"));
    assertThrows(RuntimeException.class, () -> service.receipt(token, "not-an-object-id"));
  }
}
