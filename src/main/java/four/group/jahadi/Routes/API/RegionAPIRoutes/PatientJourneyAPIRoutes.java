package four.group.jahadi.Routes.API.RegionAPIRoutes;

import four.group.jahadi.DTO.Patient.PatientJourneyRow;
import four.group.jahadi.Enums.Access;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.Area.PatientJourneyService;
import four.group.jahadi.Validator.ObjectIdConstraint;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/region/patient")
public class PatientJourneyAPIRoutes extends Router {

    private final PatientJourneyService journeys;

    @GetMapping("getPatientJourney/{areaId}/{patientId}")
    public List<PatientJourneyRow> journey(HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        TokenInfo token = getFullTokenInfo(request);
        return journeys.journey(token.getUserId(), getGroupId(token), areaId, patientId);
    }

    @GetMapping("getPatientJourneyPdf/{areaId}/{patientId}")
    public ResponseEntity<byte[]> pdf(HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        TokenInfo token = getFullTokenInfo(request);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=patient-journey-" + patientId + ".pdf")
                .body(journeys.pdf(token.getUserId(), getGroupId(token), areaId, patientId));
    }

    private ObjectId getGroupId(TokenInfo token) {
        return token.getAccesses().contains(Access.GROUP) ? token.getGroupId() : null;
    }
}
