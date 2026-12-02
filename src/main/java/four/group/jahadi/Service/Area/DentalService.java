package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.DentalScreeningData;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import java.io.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

@Service
@RequiredArgsConstructor
public class DentalService {

    public static final String CONSENT =
        "با اطلاع کامل از ماهیت، فواید و عوارض احتمالی درمان‌های دندانپزشکی، رضایت خود را برای انجام اقدامات درمانی اعلام می‌دارم.";

    private final MongoTemplate mongo;
    private final TripRepository trips;
    private final ModuleRepository modules;
    private final PatientRepository patients;
    private final UserRepository users;
    private final PatientsInAreaRepository registrations;
    private final PhpPdfConverter pdf;

    private static ResponseStatusException error(
        HttpStatus status,
        String message
    ) {
        return new ResponseStatusException(status, message);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw error(HttpStatus.BAD_REQUEST, message);
    }

    public synchronized Module setup() {
        Module existing = mongo.findOne(
            Query.query(Criteria.where("kind").is("DENTAL")),
            Module.class
        );
        Module base = mongo.findOne(
            Query.query(Criteria.where("name").is("غربالگری پایه")),
            Module.class
        );
        if (base == null) {
            base = Module.builder()
                .name("غربالگری پایه")
                .tabName("غربالگری")
                .icon("icon-health-1")
                .isReferral(true)
                .subModules(new ArrayList<>())
                .build();
            base.createId();
        }
        var sections = new ArrayList<>(
            base.getSubModules() == null
                ? Collections.<four.group.jahadi.Models.SubModule>emptyList()
                : base.getSubModules()
        );
        if (
            sections
                .stream()
                .noneMatch(x -> "غربالگری دندانپزشکی".equals(x.getName()))
        ) sections.add(
            four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening.make()
        );
        if (
            sections
                .stream()
                .noneMatch(x -> "ارجاع به مراکز درمانی".equals(x.getName()))
        ) {
            var old =
                existing == null || existing.getSubModules() == null
                    ? Optional.<four.group.jahadi.Models.SubModule>empty()
                    : existing
                          .getSubModules()
                          .stream()
                          .filter(x ->
                              "ارجاع به مراکز درمانی".equals(x.getName())
                          )
                          .findFirst();
            sections.add(
                old.orElseGet(() ->
                    four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening.external()
                )
            );
        }
        base.setSubModules(sections);
        modules.save(base);
        if (existing != null) {
            existing.setSubModules(
                (existing.getSubModules() == null
                    ? Collections.<four.group.jahadi.Models.SubModule>emptyList()
                    : existing.getSubModules()
                )
                    .stream()
                    .filter(x -> !"ارجاع به مراکز درمانی".equals(x.getName()))
                    .collect(Collectors.toList())
            );
            return modules.save(existing);
        }
        Module module = Module.builder()
            .name("دندانپزشکی")
            .tabName("دندانپزشکی")
            .kind("DENTAL")
            .icon("icon-doctor")
            .canSuggestDrug(true)
            .isReferral(true)
            .subModules(Collections.emptyList())
            .build();
        module.createId();
        module.setId(new ObjectId("da0000000000000000000001"));
        try {
            return modules.insert(module);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            return modules.findById(module.getId()).orElseThrow(() -> e);
        }
    }

    public Area authorize(
        ObjectId user,
        ObjectId area,
        ObjectId module,
        boolean write,
        boolean secretary
    ) {
        if (user == null) throw error(HttpStatus.FORBIDDEN, "دسترسی ندارید");
        var trip = trips
            .findByAreaId(area)
            .orElseThrow(() -> error(HttpStatus.NOT_FOUND, "منطقه یافت نشد"));
        Area a = AreaUtils.findArea(trip, area);
        if (a.getModules() == null) throw error(
            HttpStatus.FORBIDDEN,
            "ماژول فعال نیست"
        );
        var assignment = a
            .getModules()
            .stream()
            .filter(m -> module.equals(m.getModuleId()))
            .findFirst()
            .orElseThrow(() -> error(HttpStatus.FORBIDDEN, "ماژول فعال نیست"));
        boolean allowed =
            user.equals(a.getOwnerId()) ||
            (assignment.getMembers() != null &&
                assignment.getMembers().contains(user)) ||
            (secretary &&
                assignment.getSecretaries() != null &&
                assignment.getSecretaries().contains(user));
        if (!allowed) throw error(HttpStatus.FORBIDDEN, "دسترسی ندارید");
        require(
            "DENTAL".equals(
                modules
                    .findById(module)
                    .orElseThrow(() ->
                        error(HttpStatus.NOT_FOUND, "ماژول یافت نشد")
                    )
                    .getKind()
            ),
            "ماژول دندانپزشکی نیست"
        );
        if (write) AreaUtils.findStartedArea(trip, area, false);
        return a;
    }

    public DentalRecord get(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        boolean write
    ) {
        authorize(user, area, module, write, false);
        var registration = registrations
            .findByAreaIdAndPatientId(area, patient)
            .orElseThrow(() ->
                error(HttpStatus.NOT_FOUND, "بیمار در منطقه ثبت نشده است")
            );
        require(
            registration.getReferrals() != null &&
                registration
                    .getReferrals()
                    .stream()
                    .anyMatch(r -> module.equals(r.getModuleId())),
            "بیمار به دندانپزشکی ارجاع نشده است"
        );
        String id = registration.getId() + ":" + module;
        DentalRecord record = mongo.findById(id, DentalRecord.class);
        if (record == null) {
            record = new DentalRecord();
            record.setId(id);
            record.setRegistrationId(registration.getId().toString());
            record.setAreaId(area.toString());
            record.setPatientId(patient.toString());
            record.setModuleId(module.toString());
            record.setVersion(0L);
        }
        String dentition = patients
            .findById(patient)
            .map(p -> p.getAgeType() == null ? "ADULT" : p.getAgeType().name())
            .orElse("ADULT");
        Map<ObjectId, Module> referralModules = new HashMap<>();
        modules.findAllById(registration.getReferrals().stream()
                .map(PatientReferral::getModuleId).filter(Objects::nonNull)
                .collect(Collectors.toSet()))
            .forEach(definition -> referralModules.put(definition.getId(), definition));
        for (var referral : registration.getReferrals()) {
            if (referral.getForms() == null) continue;
            Module source = referralModules.get(referral.getModuleId());
            for (var form : referral.getForms()) {
                var dentitionQuestionId = four.group.jahadi.Tests.Modules.SubModules.Gharbal.DentalScreening
                    .dentitionQuestionId(source, form.getSubModuleId());
                if (dentitionQuestionId.isEmpty() || form.getAnswers() == null) continue;
                for (var answer : form.getAnswers())
                    if (answer != null && dentitionQuestionId.get().equals(answer.getQuestionId())
                            && Arrays.asList("ADULT", "CHILD").contains(answer.getAnswer()))
                        dentition = answer.getAnswer().toString();
            }
        }
        if (
            record.getActions().isEmpty() && record.getImages().isEmpty()
        ) record.setDentition(dentition);
        return record;
    }

    private void version(DentalRecord r, Long v) {
        if (!Objects.equals(r.getVersion(), v)) throw error(
            HttpStatus.CONFLICT,
            "پرونده تغییر کرده است؛ دوباره بارگذاری کنید"
        );
    }

    private DentalRecord save(DentalRecord r) {
        try {
            if (r.getVersion() == 0L) {
                r.setVersion(1L);
                return mongo.insert(r);
            }
            return mongo.save(r);
        } catch (
            org.springframework.dao.DuplicateKeyException
            | OptimisticLockingFailureException e
        ) {
            throw error(
                HttpStatus.CONFLICT,
                "پرونده تغییر کرده است؛ دوباره بارگذاری کنید"
            );
        }
    }

    public DentalRecord screening(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        DentalScreeningData data
    ) {
        var dentalLock = DentalPatientLock.get(area, patient);
        if (dentalLock != null) dentalLock.lock();
        try {
            var r = get(user, area, patient, module, true);
            version(r, data.getVersion());
            r.setImagingCount(data.getImagingCount());
            if (data.isAcceptTerms() && r.getConsentAt() == null) {
                r.setConsentText(CONSENT);
                r.setConsentAt(LocalDateTime.now().toString());
                r.setConsentBy(user.toString());
                r.setConsentPatientName(
                    patients.findById(patient).map(Patient::getName).orElse("")
                );
            }
            return save(r);
        } finally {
            if (dentalLock != null) dentalLock.unlock();
        }
    }

    public static boolean validTooth(String dentition, Integer tooth) {
        if (tooth == null) return false;
        int q = tooth / 10,
            n = tooth % 10;
        return "ADULT".equals(dentition)
            ? q >= 1 && q <= 4 && n >= 1 && n <= 8
            : q >= 5 && q <= 8 && n >= 1 && n <= 5;
    }

    public static void validateAction(DentalRecord r, DentalRecord.Action a) {
        require(a.getType() != null, "نوع اقدام الزامی است");
        boolean whole = Arrays.asList("SCALING", "FLUORIDE").contains(
            a.getType()
        );
        require(
            whole
                ? a.getTooth() == null
                : validTooth(r.getDentition(), a.getTooth()),
            "دندان نامعتبر است"
        );
        List<String> allowed = "ADULT".equals(r.getDentition())
            ? Arrays.asList(
                  "SCALING",
                  "FLUORIDE",
                  "SURGERY",
                  "RESTORATION",
                  "ROOT_CANAL"
              )
            : Arrays.asList(
                  "SCALING",
                  "FLUORIDE",
                  "SURGERY",
                  "RESTORATION",
                  "SSC",
                  "PULPOTOMY",
                  "SEALANT"
              );
        require(
            allowed.contains(a.getType()),
            "اقدام برای دندان‌بندی مجاز نیست"
        );
        require(
            a.getNotes() == null || a.getNotes().length() <= 4000,
            "توضیحات طولانی است"
        );
        if ("SURGERY".equals(a.getType())) require(
            Arrays.asList("SOFT_IMPACTED", "HARD_IMPACTED", "ERUPTED").contains(
                a.getSurgeryType()
            ),
            "نوع جراحی الزامی است"
        );
        else a.setSurgeryType(null);
        if ("ROOT_CANAL".equals(a.getType())) require(
            a.getCanals() != null && a.getCanals() >= 1 && a.getCanals() <= 3,
            "تعداد کانال نامعتبر است"
        );
        else a.setCanals(null);
        if ("RESTORATION".equals(a.getType())) {
            require(
                Arrays.asList("COMPOSITE", "AMALGAM").contains(a.getMaterial()),
                "نوع ترمیم الزامی است"
            );
            require(
                a.getSurfaces() != null &&
                    a.getSurfaces() >= 1 &&
                    a.getSurfaces() <= 5,
                "تعداد سطوح نامعتبر است"
            );
        } else {
            a.setMaterial(null);
            a.setSurfaces(null);
        }
    }

    public DentalRecord action(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        Long v,
        String id,
        DentalRecord.Action input,
        boolean delete
    ) {
        var dentalLock = DentalPatientLock.get(area, patient);
        if (dentalLock != null) dentalLock.lock();
        try {
            var r = get(user, area, patient, module, true);
            version(r, v);
            var existing = r
                .getActions()
                .stream()
                .filter(a -> Objects.equals(a.getId(), id))
                .findFirst()
                .orElse(null);
            if (id != null && existing == null) throw error(
                HttpStatus.NOT_FOUND,
                "اقدام یافت نشد"
            );
            if (delete) r.getActions().remove(existing);
            else {
                require(r.getConsentAt() != null, "رضایت‌نامه باید ثبت شود");
                validateAction(r, input);
                input.setId(
                    existing == null ? UUID.randomUUID().toString() : id
                );
                input.setClinicianId(
                    existing == null
                        ? user.toString()
                        : existing.getClinicianId()
                );
                input.setClinicianName(
                    existing == null
                        ? users
                              .findById(user)
                              .map(u -> u.getName())
                              .orElse("")
                        : existing.getClinicianName()
                );
                input.setCreatedAt(
                    existing == null
                        ? LocalDateTime.now().toString()
                        : existing.getCreatedAt()
                );
                input.setUpdatedBy(user.toString());
                input.setUpdatedAt(LocalDateTime.now().toString());
                if (existing != null) r.getActions().remove(existing);
                r.getActions().add(input);
            }
            return save(r);
        } finally {
            if (dentalLock != null) dentalLock.unlock();
        }
    }

    public DentalRecord upload(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        Long v,
        int tooth,
        MultipartFile file
    ) throws IOException {
        var dentalLock = DentalPatientLock.get(area, patient);
        if (dentalLock != null) dentalLock.lock();
        try {
            var r = get(user, area, patient, module, true);
            version(r, v);
            require(validTooth(r.getDentition(), tooth), "دندان نامعتبر است");
            require(
                !file.isEmpty() && file.getSize() <= 10 * 1024 * 1024,
                "حداکثر حجم تصویر ۱۰ مگابایت است"
            );
            byte[] bytes = file.getBytes();
            String type =
                bytes.length > 8 &&
                bytes[0] == (byte) 137 &&
                bytes[1] == 80 &&
                bytes[2] == 78 &&
                bytes[3] == 71
                    ? "image/png"
                    : bytes.length > 3 &&
                        bytes[0] == (byte) 255 &&
                        bytes[1] == (byte) 216
                      ? "image/jpeg"
                      : null;
            require(type != null, "فقط تصاویر JPEG و PNG مجاز است");
            try (
                var stream = ImageIO.createImageInputStream(
                    new ByteArrayInputStream(bytes)
                )
            ) {
                var readers = ImageIO.getImageReaders(stream);
                require(readers.hasNext(), "تصویر نامعتبر است");
                var reader = readers.next();
                try {
                    reader.setInput(stream);
                    require(
                        (long) reader.getWidth(0) * reader.getHeight(0) <=
                            40000000,
                        "ابعاد تصویر بیش از حد است"
                    );
                    require(reader.read(0) != null, "تصویر نامعتبر است");
                } finally {
                    reader.dispose();
                }
            }
            var blob = new DentalImage();
            blob.setId(UUID.randomUUID().toString());
            blob.setRecordId(r.getId());
            blob.setContentType(type);
            blob.setBytes(bytes);
            mongo.insert(blob);
            var meta = new DentalRecord.Image();
            meta.setId(blob.getId());
            meta.setTooth(tooth);
            meta.setContentType(type);
            meta.setCreatedAt(LocalDateTime.now().toString());
            meta.setUploadedBy(user.toString());
            r.getImages().add(meta);
            try {
                return save(r);
            } catch (RuntimeException e) {
                mongo.remove(blob);
                throw e;
            }
        } finally {
            if (dentalLock != null) dentalLock.unlock();
        }
    }

    public DentalImage image(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        String id
    ) {
        var r = get(user, area, patient, module, false);
        if (
            r
                .getImages()
                .stream()
                .noneMatch(i -> id.equals(i.getId()))
        ) throw error(HttpStatus.NOT_FOUND, "تصویر یافت نشد");
        var blob = mongo.findById(id, DentalImage.class);
        if (blob == null || !r.getId().equals(blob.getRecordId())) throw error(
            HttpStatus.NOT_FOUND,
            "تصویر یافت نشد"
        );
        return blob;
    }

    public DentalRecord deleteImage(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module,
        Long v,
        String id
    ) {
        var dentalLock = DentalPatientLock.get(area, patient);
        if (dentalLock != null) dentalLock.lock();
        try {
            var r = get(user, area, patient, module, true);
            version(r, v);
            require(
                r.getImages().removeIf(i -> id.equals(i.getId())),
                "تصویر یافت نشد"
            );
            var saved = save(r);
            mongo.remove(
                Query.query(
                    Criteria.where("id").is(id).and("recordId").is(r.getId())
                ),
                DentalImage.class
            );
            return saved;
        } finally {
            if (dentalLock != null) dentalLock.unlock();
        }
    }

    public byte[] consent(
        ObjectId user,
        ObjectId area,
        ObjectId patient,
        ObjectId module
    ) {
        var r = get(user, area, patient, module, false);
        require(r.getConsentAt() != null, "رضایت‌نامه ثبت نشده است");
        return pdf.convertHtmlToPdf(
            "<html dir='rtl'><meta charset='utf-8'><body><h1>رضایت‌نامه دندانپزشکی</h1><p>اینجانب " +
                HtmlUtils.htmlEscape(r.getConsentPatientName()) +
                "، " +
                HtmlUtils.htmlEscape(r.getConsentText()) +
                "</p><p>پذیرش شرایط: تأیید شده</p><p>تاریخ: " +
                four.group.jahadi.Utility.Utility.convertUTCDateToJalali(
                    LocalDateTime.parse(r.getConsentAt())
                ) +
                "</p></body></html>"
        );
    }

    public Map<String, Object> dashboard(
        ObjectId user,
        ObjectId area,
        ObjectId module,
        String from,
        String to
    ) {
        authorize(user, area, module, false, true);
        try {
            if (from != null) LocalDateTime.parse(from);
            if (to != null) LocalDateTime.parse(to);
        } catch (java.time.format.DateTimeParseException e) {
            throw error(HttpStatus.BAD_REQUEST, "تاریخ نامعتبر است");
        }
        require(
            from == null || to == null || from.compareTo(to) <= 0,
            "بازه تاریخ نامعتبر است"
        );
        var rows = new ArrayList<Map<String, Object>>();
        int received = 0;
        for (var registration : registrations.findByAreaId(area)) {
            var refs =
                registration.getReferrals() == null
                    ? Collections.<PatientReferral>emptyList()
                    : registration.getReferrals();
            var relevant = refs
                .stream()
                .filter(r -> module.equals(r.getModuleId()))
                .collect(Collectors.toList());
            if (relevant.isEmpty()) continue;
            var latest = relevant.get(relevant.size() - 1);
            String date =
                latest.getCreatedAt() == null
                    ? ""
                    : latest.getCreatedAt().toString();
            if (!within(date, from, to)) continue;
            if (latest.isRecepted()) received++;
            var row = new LinkedHashMap<String, Object>();
            row.put("patientId", registration.getPatientId().toString());
            var patientInfo = patients
                .findById(registration.getPatientId())
                .orElse(null);
            row.put(
                "patientName",
                patientInfo == null ? "" : patientInfo.getName()
            );
            row.put(
                "patientIdentifier",
                patientInfo == null ? "" : patientInfo.getIdentifier()
            );
            row.put(
                "patientIdentifierType",
                patientInfo == null ? null : patientInfo.getIdentifierType()
            );
            for (String field : Arrays.asList(
                "phone",
                "fatherName",
                "insurance",
                "job",
                "patientNo"
            )) {
                Object value =
                    patientInfo == null
                        ? null
                        : field.equals("phone")
                          ? patientInfo.getPhone()
                          : field.equals("fatherName")
                            ? patientInfo.getFatherName()
                            : field.equals("insurance")
                              ? patientInfo.getInsurance()
                              : field.equals("job")
                                ? patientInfo.getJob()
                                : patientInfo.getPatientNo();
                row.put(field, value);
            }
            row.put("recepted", latest.isRecepted());
            row.put("turn", registration.getTurn());
            row.put(
                "receptionAt",
                latest.getReceptedAt() == null
                    ? null
                    : latest.getReceptedAt().toString()
            );
            row.put(
                "referredAt",
                (latest.getCreatedAt() != null
                    ? latest.getCreatedAt()
                    : registration.getCreatedAt() != null
                      ? registration.getCreatedAt()
                      : LocalDateTime.MIN
                ).toString()
            );
            rows.add(row);
        }
        rows.sort(
            Comparator.<Map<String, Object>, LocalDateTime>comparing(row ->
                LocalDateTime.parse((String) row.get("referredAt"))
            ).thenComparing(row -> (String) row.get("patientId"))
        );
        int waitingPosition = 0,
            receivedPosition = 0;
        for (var row : rows) {
            row.put(
                "queuePosition",
                Boolean.TRUE.equals(row.get("recepted"))
                    ? ++receivedPosition
                    : ++waitingPosition
            );
        }
        var unique = new LinkedHashMap<String, Set<String>>();
        var clinicianPatients = new HashMap<String, Set<String>>();
        var clinicianActions = new HashMap<String, Map<String, Set<String>>>();
        var counts = new LinkedHashMap<String, Long>();
        var clinicians = new LinkedHashMap<String, Map<String, Object>>();
        var assigned = AreaUtils.findArea(
            trips.findByAreaId(area).orElseThrow(),
            area
        )
            .getModules()
            .stream()
            .filter(m -> module.equals(m.getModuleId()))
            .findFirst()
            .orElseThrow();
        if (
            assigned.getMembers() != null
        ) for (var id : assigned.getMembers()) {
            var clinician = new LinkedHashMap<String, Object>();
            clinician.put(
                "name",
                users
                    .findById(id)
                    .map(u -> u.getName())
                    .orElse("")
            );
            clinician.put("count", 0L);
            clinicians.put(id.toString(), clinician);
        }
        for (var r : mongo.find(
            Query.query(
                Criteria.where("areaId")
                    .is(area.toString())
                    .and("moduleId")
                    .is(module.toString())
            ),
            DentalRecord.class
        ))
            for (var a : r.getActions()) {
                if (
                    !a.isDone() || !within(a.getCreatedAt(), from, to)
                ) continue;
                unique
                    .computeIfAbsent(a.getType(), key -> new HashSet<>())
                    .add(r.getPatientId());
                clinicianPatients
                    .computeIfAbsent(a.getClinicianId(), key -> new HashSet<>())
                    .add(r.getPatientId());
                clinicianActions
                    .computeIfAbsent(a.getClinicianId(), key ->
                        new LinkedHashMap<>()
                    )
                    .computeIfAbsent(a.getType(), key -> new HashSet<>())
                    .add(r.getPatientId());
                counts.merge(a.getType(), 1L, Long::sum);
                var c = clinicians.computeIfAbsent(a.getClinicianId(), key -> {
                    var m = new LinkedHashMap<String, Object>();
                    m.put("name", a.getClinicianName());
                    m.put("count", 0L);
                    return m;
                });
                c.put("count", (Long) c.get("count") + 1);
            }
        var patientCounts = new LinkedHashMap<String, Integer>();
        unique.forEach((type, ids) -> patientCounts.put(type, ids.size()));
        clinicians.forEach((id, value) -> {
            value.put(
                "patientCount",
                clinicianPatients
                    .getOrDefault(id, Collections.emptySet())
                    .size()
            );
            var breakdown = new LinkedHashMap<String, Integer>();
            clinicianActions
                .getOrDefault(id, Collections.emptyMap())
                .forEach((type, ids) -> breakdown.put(type, ids.size()));
            value.put("patientsByAction", breakdown);
        });
        var result = new LinkedHashMap<String, Object>();
        result.put("total", rows.size());
        result.put("patientsByAction", patientCounts);
        result.put("patients", rows);
        result.put("received", received);
        result.put("waiting", rows.size() - received);
        result.put("actions", counts);
        result.put("clinicians", clinicians);
        return result;
    }

    private boolean within(String date, String from, String to) {
        if (date == null || date.isEmpty()) return from == null && to == null;
        LocalDateTime at = LocalDateTime.parse(date);
        return (
            (from == null || !at.isBefore(LocalDateTime.parse(from))) &&
            (to == null || !at.isAfter(LocalDateTime.parse(to)))
        );
    }
}
