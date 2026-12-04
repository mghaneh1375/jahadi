package four.group.jahadi.Service;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Portal.*;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.Portal.*;
import four.group.jahadi.Service.Area.DentalService;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

/** Typed repository persistence; setup sessions cannot access patient records. */
@Service
@RequiredArgsConstructor
public class PatientPortalService {
  private final PasswordEncoder passwords;
  private final TripRepository trips;
  private final PhpPdfConverter pdf;
  private final PatientRepository patientRepository;
  private final PatientsInAreaRepository registrations;
  private final ModuleRepository modules;
  private final UserRepository users;
  private final PortalPrescriptionRepository prescriptions;
  private final PortalDentalRecordRepository dentalRecords;
  private final four.group.jahadi.Service.Area.DentalConsentEvidence consentEvidence;
  private final PortalDentalImageRepository dentalImages;
  private final PortalAccountRepository accounts;
  private final PortalKeyRepository signingKeys;
  private final PortalChallengeRepository challenges;
  private final PortalReceiptRepository approvals;
  private final four.group.jahadi.Security.JwtTokenProvider tokens;
  private final four.group.jahadi.Security.PatientLoginRateLimiter limiter;
  private static final SecureRandom RANDOM = new SecureRandom();

  private static ResponseStatusException fail(HttpStatus status, String message) {
    return new ResponseStatusException(status, message);
  }

  public static String hash(String value) {
    try {
      return Base64.getEncoder()
          .encodeToString(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private static String random() {
    byte[] b = new byte[32];
    RANDOM.nextBytes(b);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
  }

  private static Map<String, Object> obj(Object... pairs) {
    Map<String, Object> d = new LinkedHashMap<>();
    for (int i = 0; i < pairs.length; i += 2)
      d.put(
          (String) pairs[i],
          pairs[i + 1] instanceof ObjectId
              ? ((ObjectId) pairs[i + 1]).toHexString()
              : pairs[i + 1]);
    return d;
  }

  private static ObjectId oid(String value) {
    if (value == null || !ObjectId.isValid(value))
      throw fail(HttpStatus.NOT_FOUND, "شناسه نامعتبر است");
    return new ObjectId(value);
  }

  private static String text(Object value) {
    return value == null ? "" : value.toString();
  }

  private static <T> List<T> safe(List<T> values) {
    return values == null ? Collections.emptyList() : values;
  }

  public static void validatePassword(String p) {
    if (p == null
        || p.length() < 8
        || p.getBytes(StandardCharsets.UTF_8).length > 72
        || !p.matches("(?s).*[0-9].*")
        || !p.matches("(?s).*[A-Z].*")
        || !p.matches("(?s).*[a-z].*"))
      throw fail(
          HttpStatus.BAD_REQUEST, "رمز باید حداقل ۸ نویسه و شامل عدد و حروف کوچک و بزرگ باشد");
  }

  private Patient patient(PortalAccount a) {
    return patientRepository
        .findById(a.getId())
        .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "بیمار یافت نشد"));
  }

  private Patient uniquePatient(String identifier) {
    List<Patient> found = patientRepository.findTop2ByIdentifier(identifier);
    if (found.size() != 1)
      throw fail(
          found.isEmpty() ? HttpStatus.UNAUTHORIZED : HttpStatus.CONFLICT,
          found.isEmpty() ? "اطلاعات ورود نادرست است" : "شناسه تکراری نیاز به بررسی دارد");
    return found.get(0);
  }

  private boolean eligible(PortalAccount a) {
    Patient p = patient(a);
    return p.getAgeType() == four.group.jahadi.Enums.AgeType.ADULT
        || (p.getAgeType() == four.group.jahadi.Enums.AgeType.CHILD
            && p.isPortalSelfConsentEligible());
  }

  public PortalAccount account(String token, boolean ignored) {
    io.jsonwebtoken.Claims claims = tokens.patientClaims(token);
    PortalAccount a =
        accounts
            .findById(oid(claims.get("id", String.class)))
            .orElseThrow(() -> fail(HttpStatus.UNAUTHORIZED, "ورود مجدد لازم است"));
    if (a.isMustChange()) throw fail(HttpStatus.UNAUTHORIZED, "ابتدا رمز عبور را تعیین کنید");
    return a;
  }

  public Map<String, Object> availability(String identifier, String ip) {
    limiter.check(text(identifier), ip);
    List<Patient> found = patientRepository.findTop2ByIdentifier(text(identifier));
    if (found.size() != 1) return obj("loginAvailable", false, "passwordSetupRequired", false);
    PortalAccount a = accounts.findById(found.get(0).getId()).orElse(null);
    return obj("loginAvailable", true, "passwordSetupRequired", a == null || a.isMustChange());
  }

  public Map<String, Object> setNewPassword(String identifier, String replacement, String ip) {
    limiter.check(text(identifier), ip);
    validatePassword(replacement);
    Patient p = uniquePatient(text(identifier));
    if (replacement.equals(identifier))
      throw fail(HttpStatus.BAD_REQUEST, "رمز جدید نباید شناسه بیمار باشد");
    PortalAccount a = accounts.findById(p.getId()).orElse(null);
    if (a == null) {
      a = new PortalAccount();
      a.createId();
      a.setId(p.getId());
      a.setIdentifier(p.getIdentifier());
      a.setPassword(passwords.encode(replacement));
      a.setMustChange(false);
      try {
        accounts.insert(a);
      } catch (DuplicateKeyException e) {
        throw fail(HttpStatus.CONFLICT, "حساب قبلاً ایجاد شده است؛ وارد شوید");
      }
    } else {
      if (!a.isMustChange())
        throw fail(HttpStatus.CONFLICT, "حساب فعال است؛ با رمز فعلی وارد شوید");
      if (accounts.finishPasswordSetup(a.getId(), a.getPassword(), passwords.encode(replacement))
          == null) throw fail(HttpStatus.CONFLICT, "حساب تغییر کرده است؛ دوباره وارد شوید");
    }
    return obj("success", true);
  }

  public Map<String, Object> login(String identifier, String password, String ip) {
    limiter.check(text(identifier), ip);
    Patient p = uniquePatient(text(identifier));
    PortalAccount a = accounts.findById(p.getId()).orElse(null);
    if (a == null
        || a.isMustChange()
        || password == null
        || password.length() > 100
        || !passwords.matches(password, a.getPassword()))
      throw fail(HttpStatus.UNAUTHORIZED, "اطلاعات ورود نادرست است");
    return obj(
        "token",
        tokens.createPatientToken(a.getIdentifier(), a.getId()),
        "mustChangePassword",
        false);
  }

  public Map<String, Object> changePassword(String token, String old, String replacement) {
    PortalAccount a = account(token, false);
    validatePassword(replacement);
    if (replacement.equals(a.getIdentifier()) || !passwords.matches(text(old), a.getPassword()))
      throw fail(HttpStatus.BAD_REQUEST, "رمز نامعتبر است");
    a = accounts.changePassword(a.getId(), a.getPassword(), passwords.encode(replacement));
    if (a == null) throw fail(HttpStatus.CONFLICT, "حساب تغییر کرده است");
    tokens.revokePatientTokens(a.getId());
    challenges.deleteByAccountIdAndUsedFalse(a.getId());
    return obj(
        "token",
        tokens.createPatientToken(a.getIdentifier(), a.getId()),
        "mustChangePassword",
        false);
  }

  public void logout(String token) {
    tokens.patientClaims(token);
    tokens.removeTokenFromCache(token);
  }

  public Map<String, Object> provision(
      ObjectId staff, ObjectId area, ObjectId patientId, boolean reset, boolean eligible) {
    trips
        .findActiveByAreaIdAndDispatcherId(area, staff, LocalDateTime.now())
        .orElseThrow(() -> fail(HttpStatus.FORBIDDEN, "فقط مسئول پذیرش"));
    if (!registrations.existByAreaIdAndPatientId(area, patientId))
      throw fail(HttpStatus.NOT_FOUND, "پذیرش یافت نشد");
    Patient p =
        patientRepository
            .findById(patientId)
            .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "بیمار یافت نشد"));
    Patient unique = uniquePatient(p.getIdentifier());
    if (!unique.getId().equals(patientId)) throw fail(HttpStatus.CONFLICT, "شناسه تکراری");
    p.setPortalSelfConsentEligible(
        eligible && p.getAgeType() == four.group.jahadi.Enums.AgeType.CHILD);
    p.setPortalVerifiedBy(staff);
    patientRepository.save(p);
    PortalAccount a = accounts.findByIdentifier(p.getIdentifier()).orElse(null);
    if (a != null) {
      if (!a.getId().equals(patientId)) throw fail(HttpStatus.CONFLICT, "شناسه تکراری");
      if (reset) {
        PortalAccount updated =
            accounts.resetCredentials(
                a.getId(), a.getPassword(), passwords.encode(p.getIdentifier()));
        if (updated == null) throw fail(HttpStatus.CONFLICT, "حساب تغییر کرده است");
        tokens.revokePatientTokens(a.getId());
        challenges.deleteByAccountIdAndUsedFalse(a.getId());
        for (PortalKey k : signingKeys.findByAccountId(a.getId())) {
          k.setRevoked(true);
          signingKeys.save(k);
        }
      }
    }
    return obj(
        "identifier",
        p.getIdentifier(),
        "reset",
        reset && a != null,
        "created",
        false,
        "awaitingFirstLogin",
        a == null);
  }

  public Map<String, Object> me(String token) {
    PortalAccount a = account(token, false);
    Patient p = patient(a);
    return obj(
        "name",
        p.getName(),
        "identifier",
        p.getIdentifier(),
        "patientId",
        p.getId().toHexString(),
        "selfConsentEligible",
        eligible(a));
  }

  private PatientsInArea registration(PortalAccount a, String id) {
    if (!ObjectId.isValid(id)) throw fail(HttpStatus.NOT_FOUND, "پذیرش یافت نشد");
    return registrations
        .findById(new ObjectId(id))
        .filter(r -> r.getPatientId().equals(a.getId()))
        .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "پذیرش یافت نشد"));
  }

  public List<Map<String, Object>> areas(String token) {
    PortalAccount a = account(token, false);
    List<Map<String, Object>> out = new ArrayList<>();
    for (PatientsInArea r : registrations.findByPatientId(a.getId())) {
      String name = "";
      Trip trip = trips.findByAreaId(r.getAreaId()).orElse(null);
      if (trip != null)
        for (Area ar : safe(trip.getAreas()))
          if (ar.getId().equals(r.getAreaId())) name = ar.getName();
      out.add(
          obj(
              "id",
              r.getId().toHexString(),
              "areaId",
              r.getAreaId().toHexString(),
              "name",
              name,
              "registeredAt",
              text(r.getCreatedAt())));
    }
    return out;
  }

  public List<Map<String, Object>> visits(String token, String id) {
    PatientsInArea r = registration(account(token, false), id);
    List<Map<String, Object>> out = new ArrayList<>();
    for (PatientReferral ref : safe(r.getReferrals())) {
      four.group.jahadi.Models.Module m = modules.findById(ref.getModuleId()).orElse(null);
      Map<String, Object> row =
          obj(
              "moduleId",
              text(ref.getModuleId()),
              "moduleName",
              m == null ? "" : m.getName(),
              "recepted",
              ref.isRecepted(),
              "receptionAt",
              text(ref.getReceptedAt()),
              "dental",
              m != null && "DENTAL".equals(m.getKind()));
      List<Map<String, Object>> seen = new ArrayList<>();
      for (PatientForm f : safe(ref.getForms())) {
        User u = f.getDoctorId() == null ? null : users.findById(f.getDoctorId()).orElse(null);
        seen.add(
            obj(
                "doctorName",
                u == null ? "" : u.getName(),
                "formEnteredAt",
                text(f.getCreatedAt())));
      }
      row.put("visits", seen);
      out.add(row);
    }
    return out;
  }

  public List<Map<String, Object>> prescriptions(String token, String id) {
    PatientsInArea r = registration(account(token, false), id);
    List<Map<String, Object>> out = new ArrayList<>();
    for (PatientDrug d : prescriptions.findByPatientIdAndAreaId(r.getPatientId(), r.getAreaId())) {
      User u = d.getDoctorId() == null ? null : users.findById(d.getDoctorId()).orElse(null);
      out.add(
          obj(
              "name",
              d.getDrugName(),
              "amount",
              d.getSuggestCount(),
              "howToUse",
              d.getHowToUse() == null ? "" : d.getHowToUse().getFaTranslate(),
              "amountOfUse",
              d.getAmountOfUse() == null ? "" : d.getAmountOfUse().getFaTranslate(),
              "useTime",
              d.getUseTime() == null ? "" : d.getUseTime().getFaTranslate(),
              "instructions",
              d.getDescription(),
              "doctorName",
              u == null ? "" : u.getName(),
              "dispensed",
              d.isDedicated(),
              "dispensedAt",
              text(d.getGiveAt())));
    }
    return out;
  }

  private DentalRecord dentalRecord(PortalAccount a, String reg, String module) {
    PatientsInArea r = registration(a, reg);
    if (safe(r.getReferrals()).stream().noneMatch(x -> text(x.getModuleId()).equals(module)))
      throw fail(HttpStatus.NOT_FOUND, "ارجاع یافت نشد");
    modules
        .findById(oid(module))
        .filter(m -> "DENTAL".equals(m.getKind()))
        .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "ماژول دندانپزشکی یافت نشد"));
    DentalRecord record =
        dentalRecords
            .findByRegistrationIdAndModuleId(r.getId().toHexString(), module)
            .orElseGet(
                () -> {
                  // Reception/referral precedes the first clinical save. Match the staff's unsaved
                  // view
                  // and canonical ID, so consent can be signed before any treatment record exists.
                  DentalRecord initial = new DentalRecord();
                  initial.setId(r.getId() + ":" + module);
                  initial.setRegistrationId(r.getId().toHexString());
                  initial.setAreaId(r.getAreaId().toHexString());
                  initial.setPatientId(r.getPatientId().toHexString());
                  initial.setModuleId(module);
                  initial.setDentition(DentalService.resolveDentition(r, patient(a), modules));
                  return initial;
                });
    return consentEvidence.apply(record, r);
  }

  public Map<String, Object> dental(String token, String reg, String module) {
    PortalAccount a = account(token, false);
    DentalRecord d = dentalRecord(a, reg, module);
    List<Map<String, Object>> actions = new ArrayList<>(), images = new ArrayList<>();
    for (DentalRecord.Action x : safe(d.getActions()))
      actions.add(
          obj(
              "id",
              x.getId(),
              "tooth",
              x.getTooth(),
              "type",
              x.getType(),
              "done",
              x.isDone(),
              "clinicianName",
              x.getClinicianName(),
              "createdAt",
              x.getCreatedAt()));
    for (DentalRecord.Image i : safe(d.getImages()))
      images.add(obj("id", i.getId(), "tooth", i.getTooth(), "createdAt", i.getCreatedAt()));
    return obj(
        "id",
        d.getId(),
        "dentition",
        d.getDentition(),
        "actions",
        actions,
        "images",
        images,
        "consentText",
        d.getConsentText() == null ? DentalService.CONSENT : d.getConsentText(),
        "selfConsentEligible",
        eligible(a),
        "consentAt",
        d.getConsentAt(),
        "consentSource",
        d.getConsentSource());
  }

  public DentalImage image(String token, String reg, String module, String image) {
    DentalRecord d = dentalRecord(account(token, false), reg, module);
    if (safe(d.getImages()).stream().noneMatch(i -> image.equals(i.getId())))
      throw fail(HttpStatus.NOT_FOUND, "تصویر یافت نشد");
    return dentalImages
        .findById(image)
        .filter(i -> d.getId().equals(i.getRecordId()))
        .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "تصویر یافت نشد"));
  }

  public List<Map<String, Object>> keys(String token) {
    PortalAccount a = account(token, false);
    List<Map<String, Object>> out = new ArrayList<>();
    for (PortalKey k : signingKeys.findByAccountId(a.getId()))
      out.add(
          obj(
              "id",
              k.getId(),
              "name",
              k.getName(),
              "revoked",
              k.isRevoked(),
              "publicKey",
              k.getPublicKey()));
    return out;
  }

  public void revoke(String token, String id) {
    PortalAccount a = account(token, false);
    signingKeys
        .findByIdAndAccountIdAndRevokedFalse(oid(id), a.getId())
        .ifPresent(
            k -> {
              k.setRevoked(true);
              signingKeys.save(k);
            });
  }

  private PortalKey key(PortalAccount a, ObjectId id) {
    return signingKeys
        .findByIdAndAccountIdAndRevokedFalse(id, a.getId())
        .orElseThrow(() -> fail(HttpStatus.FORBIDDEN, "کلید معتبر نیست"));
  }

  public Map<String, Object> challenge(
      String token,
      String kind,
      String publicKey,
      String name,
      String reg,
      String module,
      String keyId) {
    PortalAccount a = account(token, false);
    PortalChallenge c = new PortalChallenge();
    c.createId();
    c.setNonce(random());
    c.setAccountId(a.getId());
    c.setKind(kind);
    c.setExpires(System.currentTimeMillis() + 300000);
    c.setExpireAt(new Date(System.currentTimeMillis() + 86400000L));
    if ("key".equals(kind)) {
      decodeKey(publicKey);
      c.setPublicKey(publicKey);
      c.setName(text(name).substring(0, Math.min(text(name).length(), 80)));
    } else if ("consent".equals(kind)) {
      if (!eligible(a)) throw fail(HttpStatus.FORBIDDEN, "رضایت از طریق کادر درمان ثبت شود");
      DentalRecord d = dentalRecord(a, reg, module);
      c.setKeyId(key(a, oid(keyId)).getId());
      c.setRegistrationId(oid(reg));
      c.setModuleId(oid(module));
      c.setRecordId(d.getId());
      c.setConsentText(d.getConsentText() == null ? DentalService.CONSENT : d.getConsentText());
      c.setPatientName(patient(a).getName());
    } else throw fail(HttpStatus.BAD_REQUEST, "درخواست نامعتبر");
    String payload =
        "ASAR-PATIENT-V2\n"
            + kind
            + "\n"
            + c.getId()
            + "\n"
            + c.getNonce()
            + "\n"
            + a.getId()
            + "\n"
            + text(c.getRecordId())
            + "\n"
            + hash(text(c.getConsentText()))
            + "\n"
            + c.getExpires();
    c.setPayload(Base64.getEncoder().encodeToString(payload.getBytes(StandardCharsets.UTF_8)));
    challenges.insert(c);
    return obj(
        "id",
        c.getId(),
        "payload",
        c.getPayload(),
        "expires",
        c.getExpires(),
        "consentText",
        c.getConsentText());
  }

  public static PublicKey decodeKey(String value) {
    return four.group.jahadi.Security.PatientSignatures.decodeKey(value);
  }

  public static boolean verify(String publicKey, String payload, String signature) {
    return four.group.jahadi.Security.PatientSignatures.verify(publicKey, payload, signature);
  }

  public Map<String, Object> complete(String token, String id, String signature) {
    PortalAccount a = account(token, false);
    PortalChallenge c =
        challenges
            .findByIdAndAccountId(oid(id), a.getId())
            .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "درخواست یافت نشد"));
    String pub = "key".equals(c.getKind()) ? c.getPublicKey() : key(a, c.getKeyId()).getPublicKey();
    if (!verify(pub, c.getPayload(), signature))
      throw fail(HttpStatus.BAD_REQUEST, "امضا معتبر نیست");
    if (c.isUsed()) return obj("id", id, "kind", c.getKind());
    if (c.getExpires() < System.currentTimeMillis())
      throw fail(HttpStatus.GONE, "درخواست منقضی شده است");
    if ("consent".equals(c.getKind())) {
      if (!eligible(a)) throw fail(HttpStatus.FORBIDDEN, "رضایت از طریق کادر درمان ثبت شود");
      DentalRecord d =
          dentalRecord(a, c.getRegistrationId().toHexString(), c.getModuleId().toHexString());
      if (!Objects.equals(
          d.getConsentText() == null ? DentalService.CONSENT : d.getConsentText(),
          c.getConsentText())) throw fail(HttpStatus.CONFLICT, "متن رضایت تغییر کرده است");
    }
    try {
      if ("key".equals(c.getKind())) {
        PortalKey k = new PortalKey();
        k.createId();
        k.setId(c.getId());
        k.setAccountId(a.getId());
        k.setPublicKey(pub);
        k.setName(c.getName());
        signingKeys.insert(k);
      } else {
        PortalReceipt r = new PortalReceipt();
        r.createId();
        r.setId(c.getId());
        r.setAccountId(a.getId());
        r.setKind(c.getKind());
        r.setExpires(c.getExpires());
        r.setPublicKey(pub);
        r.setKeyId(c.getKeyId());
        r.setRegistrationId(c.getRegistrationId());
        r.setModuleId(c.getModuleId());
        r.setRecordId(c.getRecordId());
        r.setConsentText(c.getConsentText());
        r.setPatientName(c.getPatientName());
        r.setNonce(c.getNonce());
        r.setPayload(c.getPayload());
        r.setSignature(signature);
        r.setApprovedAt(Instant.now().toString());
        approvals.insert(r);
      }
    } catch (DuplicateKeyException e) {
      /* deterministic IDs make successful retries idempotent */
    }
    c.setUsed(true);
    challenges.save(c);
    return obj("id", id, "kind", c.getKind());
  }

  public List<Map<String, Object>> receipts(String token) {
    PortalAccount a = account(token, false);
    List<Map<String, Object>> out = new ArrayList<>();
    for (PortalReceipt r : approvals.findByAccountId(a.getId()))
      out.add(obj("id", r.getId(), "approvedAt", r.getApprovedAt()));
    return out;
  }

  public byte[] receipt(String token, String id) {
    PortalAccount a = account(token, false);
    PortalReceipt d =
        approvals
            .findByIdAndAccountId(oid(id), a.getId())
            .orElseThrow(() -> fail(HttpStatus.NOT_FOUND, "رسید یافت نشد"));
    String html =
        "<html dir='rtl'><meta charset='utf-8'><body style='font-family:dejavusans'><h1>رسید رضایت"
            + " دندانپزشکی</h1><p>"
            + HtmlUtils.htmlEscape(d.getPatientName())
            + "</p><p>"
            + HtmlUtils.htmlEscape(d.getConsentText())
            + "</p><p dir='ltr'>"
            + HtmlUtils.htmlEscape(id)
            + "<br>"
            + d.getApprovedAt()
            + "</p><p>تأیید الکترونیکی با کلید ثبت‌شده؛ این رسید شامل تصویر اثر انگشت"
            + " نیست.</p></body></html>";
    return pdf.convertHtmlToPdf(html);
  }
}
