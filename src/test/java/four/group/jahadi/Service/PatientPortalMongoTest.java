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
            new four.group.jahadi.Service.Area.DentalConsentEvidence(
                repos.getRepository(PortalReceiptRepository.class)),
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
  void receptionApprovedChildCanSignConsent() throws Exception {
    p.setAgeType(four.group.jahadi.Enums.AgeType.CHILD);
    mongo.save(p);
    service.provision(staff, area, patientId, false, true);
    String module = consentRegistration(), token = active();
    enroll(token);
    assertEquals(true, service.me(token).get("selfConsentEligible"));
    assertEquals(
        true,
        service
            .dental(token, registration.getId().toHexString(), module)
            .get("selfConsentEligible"));
    Map<String, Object> request = consent(token, module);
    service.complete(token, (String) request.get("id"), sign(request));
    assertEquals(1, service.receipts(token).size());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void adultCanSignWithoutReceptionFlag(boolean missingField) throws Exception {
    p.setPortalSelfConsentEligible(false);
    mongo.save(p);
    if (missingField)
      mongo.updateFirst(
          org.springframework.data.mongodb.core.query.Query.query(
              org.springframework.data.mongodb.core.query.Criteria.where("id").is(patientId)),
          new org.springframework.data.mongodb.core.query.Update()
              .unset("portalSelfConsentEligible")
              .unset("portalVerifiedBy"),
          Patient.class);
    String module = consentRegistration(), token = active();
    enroll(token);
    assertEquals(true, service.me(token).get("selfConsentEligible"));
    assertEquals(
        true,
        service
            .dental(token, registration.getId().toHexString(), module)
            .get("selfConsentEligible"));
    Map<String, Object> request = consent(token, module);
    service.complete(token, (String) request.get("id"), sign(request));
    assertEquals(1, service.receipts(token).size());
  }

  @Test
  void childWithoutApprovalCannotRequestConsent() throws Exception {
    p.setAgeType(four.group.jahadi.Enums.AgeType.CHILD);
    p.setPortalSelfConsentEligible(false);
    mongo.save(p);
    String module = consentRegistration(), token = active();
    enroll(token);
    assertEquals(false, service.me(token).get("selfConsentEligible"));
    assertEquals(
        false,
        service
            .dental(token, registration.getId().toHexString(), module)
            .get("selfConsentEligible"));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class, () -> consent(token, module));
    assertTrue(service.receipts(token).isEmpty());
  }

  @Test
  void childApprovalIsRecheckedBeforeCompletingConsent() throws Exception {
    p.setAgeType(four.group.jahadi.Enums.AgeType.CHILD);
    mongo.save(p);
    service.provision(staff, area, patientId, false, true);
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> request = consent(token, module);
    service.provision(staff, area, patientId, false, false);
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> service.complete(token, (String) request.get("id"), sign(request)));
    assertTrue(service.receipts(token).isEmpty());
  }

  String receivedDentalReferral() {
    var definition =
        four.group.jahadi.Models.Module.builder()
            .name("Synthetic dentistry")
            .kind("DENTAL")
            .build();
    definition.createId();
    mongo.save(definition);
    String module = definition.getId().toHexString();
    PatientReferral ref =
        PatientReferral.builder().moduleId(definition.getId()).recepted(true).build();
    ref.createId();
    registration.setReferrals(Collections.singletonList(ref));
    mongo.save(registration);
    return module;
  }

  String consentRegistration() {
    String module = receivedDentalReferral();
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

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"ADULT", "CHILD"})
  void receivedPatientCanOpenDentalBeforeAnyClinicalSave(String age) {
    p.setAgeType(four.group.jahadi.Enums.AgeType.valueOf(age));
    mongo.save(p);
    String module = receivedDentalReferral(), token = active();
    assertTrue(mongo.findAll(DentalRecord.class).isEmpty());
    Map<String, Object> view = service.dental(token, registration.getId().toHexString(), module);
    assertEquals(registration.getId() + ":" + module, view.get("id"));
    assertEquals(age, view.get("dentition"));
    assertEquals(four.group.jahadi.Service.Area.DentalService.CONSENT, view.get("consentText"));
    assertTrue(((List<?>) view.get("actions")).isEmpty());
    assertTrue(((List<?>) view.get("images")).isEmpty());
    assertFalse(view.containsKey("forms"));
    assertTrue(
        mongo.findAll(DentalRecord.class).isEmpty(), "Reading must not create clinical records");
  }

  @Test
  void receivedAdultCanSignBeforeAnyClinicalSave() throws Exception {
    p.setPortalSelfConsentEligible(false);
    mongo.save(p);
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    String signature = sign(challenge);
    service.complete(token, (String) challenge.get("id"), signature);
    service.complete(token, (String) challenge.get("id"), signature);
    PortalReceipt receipt = mongo.findAll(PortalReceipt.class).get(0);
    assertEquals(1, service.receipts(token).size());
    assertEquals(registration.getId() + ":" + module, receipt.getRecordId());
    assertEquals(four.group.jahadi.Service.Area.DentalService.CONSENT, receipt.getConsentText());
    assertTrue(
        PatientPortalService.verify(
            receipt.getPublicKey(), receipt.getPayload(), receipt.getSignature()));
    assertTrue(mongo.findAll(DentalRecord.class).isEmpty());
  }

  @Test
  void initialConsentSurvivesFirstClinicalSaveWithSameText() throws Exception {
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    DentalRecord record = new DentalRecord();
    record.setId(registration.getId() + ":" + module);
    record.setRegistrationId(registration.getId().toHexString());
    record.setModuleId(module);
    mongo.save(record);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    assertEquals(1, service.receipts(token).size());
    assertNull(mongo.findById(record.getId(), DentalRecord.class).getConsentAt());
  }

  @Test
  void initialConsentRejectsChangedTextOnFirstClinicalSave() throws Exception {
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    DentalRecord record = new DentalRecord();
    record.setId(registration.getId() + ":" + module);
    record.setRegistrationId(registration.getId().toHexString());
    record.setModuleId(module);
    record.setConsentText("New consent wording");
    mongo.save(record);
    var error =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> service.complete(token, (String) challenge.get("id"), sign(challenge)));
    assertEquals(org.springframework.http.HttpStatus.CONFLICT, error.getStatus());
    assertTrue(service.receipts(token).isEmpty());
  }

  @Test
  void emptyDentalPreviewStillRequiresOwnReferralToDentalModule() {
    String module = receivedDentalReferral(), token = active();
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> service.dental(token, new ObjectId().toHexString(), module));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () ->
            service.dental(
                token, registration.getId().toHexString(), new ObjectId().toHexString()));
    var definition = mongo.findById(new ObjectId(module), four.group.jahadi.Models.Module.class);
    definition.setKind("DYNAMIC");
    mongo.save(definition);
    var error =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> service.dental(token, registration.getId().toHexString(), module));
    assertEquals(org.springframework.http.HttpStatus.NOT_FOUND, error.getStatus());
    assertTrue(mongo.findAll(DentalRecord.class).isEmpty());
  }

  four.group.jahadi.Service.Area.DentalService clinicalService(String module) {
    var repositories = new MongoRepositoryFactory(mongo);
    Area clinicalArea =
        Area.builder()
            .id(area)
            .name("Synthetic clinical area")
            .ownerId(staff)
            .dates(
                List.of(
                    AreaDates.builder().start(java.time.LocalDateTime.now().minusHours(1)).build()))
            .modules(List.of(ModuleInArea.builder().moduleId(new ObjectId(module)).build()))
            .build();
    when(trips.findByAreaId(area))
        .thenReturn(Optional.of(Trip.builder().areas(List.of(clinicalArea)).build()));
    return new four.group.jahadi.Service.Area.DentalService(
        mongo,
        trips,
        repositories.getRepository(
            four.group.jahadi.Repository.ModuleRepository.class,
            mock(four.group.jahadi.Repository.FilterableRepository.class)),
        repositories.getRepository(
            four.group.jahadi.Repository.PatientRepository.class,
            mock(four.group.jahadi.Repository.FilterableRepository.class)),
        repositories.getRepository(
            four.group.jahadi.Repository.UserRepository.class,
            mock(four.group.jahadi.Repository.FilterableRepository.class)),
        repositories.getRepository(
            four.group.jahadi.Repository.Area.PatientsInAreaRepository.class,
            mock(four.group.jahadi.Repository.FilterableRepository.class)),
        mock(PhpPdfConverter.class),
        new four.group.jahadi.Service.Area.DentalConsentEvidence(
            repositories.getRepository(PortalReceiptRepository.class)));
  }

  @Test
  void mobileReceiptAppearsForStaffAndUnlocksTreatment() throws Exception {
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    // Covers receipts saved by the old backend too: no clinical write happened at signing.
    assertTrue(mongo.findAll(DentalRecord.class).isEmpty());
    PortalReceipt receipt = mongo.findAll(PortalReceipt.class).get(0);
    service.revoke(token, signingKey);
    var clinical = clinicalService(module);
    DentalRecord view = clinical.get(staff, area, patientId, new ObjectId(module), false);
    assertEquals(receipt.getApprovedAt(), view.getConsentAt());
    assertEquals(receipt.getConsentText(), view.getConsentText());
    assertEquals(receipt.getId(), view.getConsentReceiptId());
    assertEquals("PATIENT_MOBILE", view.getConsentSource());
    assertEquals(
        receipt.getApprovedAt(),
        service.dental(token, registration.getId().toHexString(), module).get("consentAt"));
    DentalRecord.Action action = new DentalRecord.Action();
    action.setType("SCALING");
    DentalRecord saved =
        clinical.action(staff, area, patientId, new ObjectId(module), 0L, null, action, false);
    assertEquals(1, saved.getActions().size());
    assertEquals(
        receipt.getId(), mongo.findById(saved.getId(), DentalRecord.class).getConsentReceiptId());
  }

  @Test
  void oneKeySignsTwoAreasButConsentDoesNotCarryBetweenThem() throws Exception {
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> first = consent(token, module);
    service.complete(token, (String) first.get("id"), sign(first));
    var second =
        PatientsInArea.builder()
            .patientId(patientId)
            .areaId(new ObjectId())
            .referrals(
                List.of(
                    PatientReferral.builder()
                        .moduleId(new ObjectId(module))
                        .recepted(true)
                        .build()))
            .build();
    second.createId();
    mongo.save(second);
    assertNull(service.dental(token, second.getId().toHexString(), module).get("consentAt"));
    Map<String, Object> challenge =
        service.challenge(
            token, "consent", "", "", second.getId().toHexString(), module, signingKey);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    assertEquals(1, service.keys(token).size());
    assertEquals(
        Base64.getEncoder().encodeToString(signer.getPublic().getEncoded()),
        service.keys(token).get(0).get("publicKey"));
    assertEquals(2, service.receipts(token).size());
    assertTrue(
        mongo.findAll(PortalReceipt.class).stream()
            .allMatch(r -> signingKey.equals(r.getKeyId().toHexString())));
  }

  @Test
  void mobileEvidenceDoesNotReplaceExistingStaffConsent() throws Exception {
    String module = consentRegistration(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    var existing = mongo.findById("synthetic-dental", DentalRecord.class);
    existing.setConsentAt("2026-01-01T10:00:00");
    existing.setConsentBy(staff.toHexString());
    mongo.save(existing);
    var view = service.dental(token, registration.getId().toHexString(), module);
    assertEquals(existing.getConsentAt(), view.get("consentAt"));
    assertNull(view.get("consentSource"));
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(strings = {"signature", "record", "text"})
  void clinicalConsentRejectsMismatchedOrInvalidEvidence(String change) throws Exception {
    String module = receivedDentalReferral(), token = active();
    enroll(token);
    Map<String, Object> challenge = consent(token, module);
    service.complete(token, (String) challenge.get("id"), sign(challenge));
    PortalReceipt receipt = mongo.findAll(PortalReceipt.class).get(0);
    if (change.equals("signature")) receipt.setSignature("invalid");
    if (change.equals("record")) receipt.setRecordId("another-record");
    if (change.equals("text")) receipt.setConsentText("different text");
    mongo.save(receipt);
    assertNull(service.dental(token, registration.getId().toHexString(), module).get("consentAt"));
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
    assertEquals(true, service.me(token).get("selfConsentEligible"));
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
