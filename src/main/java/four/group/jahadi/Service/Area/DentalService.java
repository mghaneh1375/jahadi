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
        if (existing != null) return existing;
        var external = four.group.jahadi.Models.SubModule.builder()
            .id(new ObjectId())
            .name("ارجاع به مراکز درمانی")
            .questions(
                Arrays.asList(
                    four.group.jahadi.Models.Question.SimpleQuestion.builder()
                        .id(new ObjectId())
                        .questionType(
                            four.group.jahadi.Enums.Module.QuestionType.SIMPLE
                        )
                        .answerType(
                            four.group.jahadi.Enums.Module.AnswerType.TEXT
                        )
                        .question("ارجاع به")
                        .build(),
                    four.group.jahadi.Models.Question.SimpleQuestion.builder()
                        .id(new ObjectId())
                        .questionType(
                            four.group.jahadi.Enums.Module.QuestionType.SIMPLE
                        )
                        .answerType(
                            four.group.jahadi.Enums.Module.AnswerType.LONG_TEXT
                        )
                        .question("علت ارجاع")
                        .build()
                )
            )
            .build();
        Module module = Module.builder()
            .name("دندانپزشکی")
            .tabName("دندانپزشکی")
            .kind("DENTAL")
            .icon("icon-doctor")
            .canSuggestDrug(true)
            .isReferral(true)
            .subModules(Collections.singletonList(external))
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
        var r = get(user, area, patient, module, true);
        version(r, data.getVersion());
        require(
            r.getDentition().equals(data.getDentition()) ||
                (r.getActions().isEmpty() && r.getImages().isEmpty()),
            "پس از ثبت اقدام یا تصویر امکان تغییر دندان‌بندی نیست"
        );
        require(
            !data.isDiseaseHistory() ||
                (data.getDiseaseDescription() != null &&
                    !data.getDiseaseDescription().trim().isEmpty()),
            "شرح سابقه بیماری الزامی است"
        );
        r.setDentition(data.getDentition());
        r.setReason(data.getReason());
        r.setDiseaseHistory(data.isDiseaseHistory());
        r.setDiseaseDescription(
            data.isDiseaseHistory() ? data.getDiseaseDescription() : ""
        );
        r.setMedications(data.getMedications());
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
            input.setId(existing == null ? UUID.randomUUID().toString() : id);
            input.setClinicianId(
                existing == null ? user.toString() : existing.getClinicianId()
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
                    (long) reader.getWidth(0) * reader.getHeight(0) <= 40000000,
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
            row.put("recepted", latest.isRecepted());
            row.put("turn", registration.getTurn());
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
        var counts = new LinkedHashMap<String, Long>();
        var clinicians = new LinkedHashMap<String, Map<String, Object>>();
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
                counts.merge(a.getType(), 1L, Long::sum);
                var c = clinicians.computeIfAbsent(a.getClinicianId(), key -> {
                    var m = new LinkedHashMap<String, Object>();
                    m.put("name", a.getClinicianName());
                    m.put("count", 0L);
                    return m;
                });
                c.put("count", (Long) c.get("count") + 1);
            }
        var result = new LinkedHashMap<String, Object>();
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
