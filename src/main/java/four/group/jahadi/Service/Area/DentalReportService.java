package four.group.jahadi.Service.Area;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Repository.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Service.Area.pdfExport.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class DentalReportService {
  private final DentalService dental;
  private final PatientsInAreaRepository registrations;
  private final PatientRepository patients;
  private final TripRepository trips;
  private final ModuleRepository modules;
  private final UserRepository users;
  private final MongoTemplate mongo;
  private final PhpPdfConverter pdf;

  public byte[] report(ObjectId user, ObjectId area, ObjectId module, ObjectId patient) {
    // The clinical reader guard also verifies registration/referral, without the write lifecycle
    // guard.
    DentalRecord record = dental.get(user, area, patient, module, false);
    PatientsInArea registration =
        registrations
            .findByAreaIdAndPatientId(area, patient)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    Patient identity =
        patients
            .findById(patient)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    Trip trip =
        trips
            .findByAreaId(area)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    Area region = AreaUtils.findArea(trip, area);
    Map<ObjectId, Module> definitions = new LinkedHashMap<>();
    for (var r : registration.getReferrals())
      if (r.getModuleId() != null && !definitions.containsKey(r.getModuleId()))
        modules.findById(r.getModuleId()).ifPresent(m -> definitions.put(m.getId(), m));
    List<ObjectId> sourceModules = new ArrayList<>();
    sourceModules.add(module);
    definitions.values().stream()
        .filter(m -> "DENTAL_SCREENING".equals(m.getSemanticKey()))
        .forEach(m -> sourceModules.add(m.getId()));
    List<PatientDrug> drugs =
        mongo.find(
            Query.query(
                Criteria.where("areaId")
                    .is(area)
                    .and("patientId")
                    .is(patient)
                    .and("moduleId")
                    .is(module)),
            PatientDrug.class);
    List<ExternalReferralService> external =
        mongo.find(
            Query.query(
                Criteria.where("areaId")
                    .is(area)
                    .and("patientId")
                    .is(patient)
                    .and("moduleId")
                    .in(sourceModules)),
            ExternalReferralService.class);
    Map<String, User> people = new HashMap<>();
    java.util.function.Function<String, User> person =
        id -> {
          if (id == null || !ObjectId.isValid(id)) return null;
          if (!people.containsKey(id))
            people.put(id, users.findById(new ObjectId(id)).orElse(null));
          return people.get(id);
        };
    String html =
        DentalReportPdfBuilder.html(
            identity,
            trip.getName(),
            region.getName(),
            registration,
            record,
            definitions,
            drugs,
            external,
            person);
    // Conversion failures deliberately propagate; never return a success response with a substitute
    // PDF.
    return pdf.convertHtmlToPdf(html);
  }
}
