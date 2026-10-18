package four.group.jahadi.Routes.API.GroupAPIRoutes;

import four.group.jahadi.DTO.Patient.GroupPatientFilter;
import four.group.jahadi.Repository.Area.impl.GroupPatientAreaOption;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.Area.PatientServiceInArea;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import java.util.HashMap;
import java.util.List;

@RestController
@RequestMapping(path = "/api/group/patient")
@Validated
@RequiredArgsConstructor
public class GroupPatientAPIRoutes extends Router {

    private final PatientServiceInArea patientServiceInArea;

    @GetMapping(value = "list")
    @ResponseBody
    public ResponseEntity<HashMap> list(
            HttpServletRequest request,
            @Valid @ModelAttribute GroupPatientFilter filter,
            @RequestParam(required = false, value = "areaid") ObjectId legacyAreaId,
            @RequestParam(value = "needTotalElements", defaultValue = "true") boolean needTotalElements,
            @RequestParam(value = "pageIndex") @NotNull @Min(0) @Max(100000) int pageIndex,
            @RequestParam(value = "pageSize") @NotNull @Min(5) @Max(100) int pageSize
    ) {
        if (filter.getAreaId() == null) filter.setAreaId(legacyAreaId);
        return patientServiceInArea.getGroupPatients(
                getGroup(request), filter, pageIndex, pageSize, needTotalElements
        );
    }

    @GetMapping("filters")
    public ResponseEntity<List<GroupPatientAreaOption>> filters(HttpServletRequest request) {
        return patientServiceInArea.getGroupPatientFilterAreas(getGroup(request));
    }
}
