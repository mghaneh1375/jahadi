package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Patient.PatientJourneyRow;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.Area.pdfExport.PhpPdfConverter;
import four.group.jahadi.Service.Area.pdfExport.PatientJourneyPdfBuilder;
import static four.group.jahadi.Utility.Utility.id;
import static four.group.jahadi.Utility.Utility.contains;
import static four.group.jahadi.Utility.Utility.safe;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PatientJourneyService {

    private final TripRepository trips;
    private final PatientsInAreaRepository registrations;
    private final ModuleRepository modules;
    private final UserRepository users;
    private final PatientRepository patients;
    private final PhpPdfConverter converter;

    public List<PatientJourneyRow> journey(ObjectId userId, ObjectId groupId, ObjectId areaId, ObjectId patientId) {
        authorizedTrip(userId, groupId, areaId);
        return rows(areaId, patientId);
    }

    private Trip authorizedTrip(ObjectId userId, ObjectId groupId, ObjectId areaId) {
        Trip trip = trips.findByAreaId(areaId).orElseThrow(NotAccessException::new);
        Area area = AreaUtils.findArea(trip, areaId);
        boolean owner = userId.equals(area.getOwnerId());
        boolean group = groupId != null && safe(trip.getGroupsWithAccess()).stream()
                .anyMatch(g -> groupId.equals(g.getGroupId()));
        LocalDateTime now = LocalDateTime.now();

        boolean active = inPeriod(area.getStartAt(), area.getEndAt(), now)
                && inPeriod(trip.getStartAt(), trip.getEndAt(), now);
        boolean member = contains(area.getMembers(), userId);
        if (!owner && !group && !(active && member)) throw new NotAccessException();
        return trip;
    }

    private boolean inPeriod(LocalDateTime start, LocalDateTime end, LocalDateTime now) {
        return start != null && end != null && !now.isBefore(start) && !now.isAfter(end);
    }

    private List<PatientJourneyRow> rows(ObjectId areaId, ObjectId patientId) {
        PatientsInArea registration = registrations.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        List<PatientReferral> referrals = safe(registration.getReferrals());
        Set<ObjectId> moduleIds = referrals.stream().map(PatientReferral::getModuleId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<ObjectId, Module> definitions = new HashMap<>();

        modules.findAllById(moduleIds).forEach(m -> definitions.put(m.getId(), m));
        Set<ObjectId> doctorIds = new HashSet<>();
        referrals.forEach(r -> safe(r.getForms()).forEach(f -> {if (f.getDoctorId() != null) doctorIds.add(f.getDoctorId());}));
        Map<ObjectId, User> doctors = new HashMap<>();
        users.findAllById(doctorIds).forEach(u -> doctors.put(u.getId(), u));
        List<PatientJourneyRow> result = new ArrayList<>();

        for (PatientReferral referral : referrals) {
            List<PatientForm> forms = safe(referral.getForms());
            Module module = definitions.get(referral.getModuleId());
            Map<ObjectId, PatientForm> first = new LinkedHashMap<>();
            for (PatientForm form : forms) {
                PatientForm previous = first.get(form.getSubModuleId());
                if (previous == null || Comparator.nullsLast(Comparator.<LocalDateTime>naturalOrder())
                        .compare(form.getCreatedAt(), previous.getCreatedAt()) < 0) first.put(form.getSubModuleId(), form);
            }
            if (first.isEmpty()) result.add(row(referral, module, null, doctors));
            else first.values().forEach(f -> result.add(row(referral, module, f, doctors)));
        }

        Comparator<LocalDateTime> dates = Comparator.nullsLast(Comparator.reverseOrder());
        result.sort(Comparator.comparing(PatientJourneyRow::getReferAt, dates)
                .thenComparing(PatientJourneyRow::getFillFormAt, dates)
                .thenComparing(r -> Objects.toString(r.getReferralId(), ""))
                .thenComparing(r -> Objects.toString(r.getSubModuleId(), "")));
        return result;
    }

    private PatientJourneyRow row(PatientReferral r, Module module, PatientForm form, Map<ObjectId, User> doctors) {
        SubModule sub = form == null || module == null ? null : safe(module.getSubModules()).stream()
                .filter(s -> Objects.equals(s.getId(), form.getSubModuleId())).findFirst().orElse(null);
        User doctor = form == null ? null : doctors.get(form.getDoctorId());

        return PatientJourneyRow
                .builder()
                .parallelGroup(module != null && PatientJourneyStages.isScreening(module.getName()) ? PatientJourneyStages.SCREENING : null)
                .referralId(id(r.getId()))
                .moduleId(id(r.getModuleId()))
                .moduleName(module == null ? "نامشخص" : module.getName())
                .moduleIcon(module == null ? null : module.getIcon())
                .recepted(r.isRecepted())
                .referAt(r.getCreatedAt())
                .subModuleId(form == null ? null : id(form.getSubModuleId()))
                .subModuleName(form == null ? null : sub == null ? "نامشخص" : sub.getName())
                .doctorId(form == null ? null : id(form.getDoctorId()))
                .doctorName(doctor == null ? null : doctor.getName()).receptionAt(r.getReceptedAt())
                .fillFormAt(form == null ? null : form.getCreatedAt())
                .build();
    }

    public byte[] pdf(ObjectId userId, ObjectId groupId, ObjectId areaId, ObjectId patientId) {
        Trip trip = authorizedTrip(userId, groupId, areaId);
        List<PatientJourneyRow> rows = rows(areaId, patientId);
        Patient patient = patients.findById(patientId).orElseThrow(InvalidIdException::new);
        return converter.convertHtmlToPdf(html(patient, trip.getName(), AreaUtils.findArea(trip, areaId).getName(), rows));
    }

    public static String html(Patient patient, String trip, String area, List<PatientJourneyRow> rows) {
        return PatientJourneyPdfBuilder.html(patient, trip, area, rows);
    }
}
