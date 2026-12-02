package four.group.jahadi.Routes.API.RegionAPIRoutes;

import four.group.jahadi.DTO.DentalScreeningData;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.Area.DentalService;
import four.group.jahadi.Service.Area.DentalReportService;
import four.group.jahadi.Validator.ObjectIdConstraint;
import java.io.IOException;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.*;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/region/dental")
public class DentalAPIRoutes extends Router {

    private final DentalService dental;
    private final DentalReportService reports;

    @GetMapping("/{area}/{module}/{patient}")
    public DentalRecord get(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient
    ) {
        return dental.get(getId(req), area, patient, module, false);
    }

    @PutMapping("/{area}/{module}/{patient}/screening")
    public DentalRecord screening(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @Valid @RequestBody DentalScreeningData data
    ) {
        return dental.screening(getId(req), area, patient, module, data);
    }

    @PostMapping("/{area}/{module}/{patient}/actions")
    public DentalRecord action(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @RequestParam Long version,
        @RequestBody DentalRecord.Action data
    ) {
        return dental.action(
            getId(req),
            area,
            patient,
            module,
            version,
            null,
            data,
            false
        );
    }

    @PutMapping("/{area}/{module}/{patient}/actions/{id}")
    public DentalRecord edit(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @PathVariable String id,
        @RequestParam Long version,
        @RequestBody DentalRecord.Action data
    ) {
        return dental.action(
            getId(req),
            area,
            patient,
            module,
            version,
            id,
            data,
            false
        );
    }

    @DeleteMapping("/{area}/{module}/{patient}/actions/{id}")
    public DentalRecord delete(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @PathVariable String id,
        @RequestParam Long version
    ) {
        return dental.action(
            getId(req),
            area,
            patient,
            module,
            version,
            id,
            null,
            true
        );
    }

    @PostMapping(
        value = "/{area}/{module}/{patient}/images",
        consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public DentalRecord upload(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @RequestParam Long version,
        @RequestParam int tooth,
        @RequestPart MultipartFile file
    ) throws IOException {
        return dental.upload(
            getId(req),
            area,
            patient,
            module,
            version,
            tooth,
            file
        );
    }

    @GetMapping("/{area}/{module}/{patient}/images/{id}")
    public ResponseEntity<byte[]> image(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @PathVariable String id
    ) {
        var image = dental.image(getId(req), area, patient, module, id);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .contentType(MediaType.parseMediaType(image.getContentType()))
            .body(image.getBytes());
    }

    @DeleteMapping("/{area}/{module}/{patient}/images/{id}")
    public DentalRecord deleteImage(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient,
        @PathVariable String id,
        @RequestParam Long version
    ) {
        return dental.deleteImage(
            getId(req),
            area,
            patient,
            module,
            version,
            id
        );
    }

    @GetMapping("/{area}/{module}/{patient}/report.pdf")
    public ResponseEntity<byte[]> report(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @PathVariable @ObjectIdConstraint ObjectId patient
    ) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
            .header("X-Content-Type-Options", "nosniff")
            .header("Content-Disposition", "attachment; filename=dental-report.pdf")
            .contentType(MediaType.APPLICATION_PDF)
            .body(reports.report(getId(req), area, module, patient));
    }

    @GetMapping("/{area}/{module}/dashboard")
    public Map<String, Object> dashboard(
        HttpServletRequest req,
        @PathVariable @ObjectIdConstraint ObjectId area,
        @PathVariable @ObjectIdConstraint ObjectId module,
        @RequestParam(required = false) String from,
        @RequestParam(required = false) String to
    ) {
        return dental.dashboard(getId(req), area, module, from, to);
    }
}
