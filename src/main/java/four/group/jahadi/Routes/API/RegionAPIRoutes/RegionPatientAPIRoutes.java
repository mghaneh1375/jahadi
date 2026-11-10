package four.group.jahadi.Routes.API.RegionAPIRoutes;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.DTO.Patient.InquiryPatientData;
import four.group.jahadi.DTO.Patient.PatientData;
import four.group.jahadi.DTO.Patient.PatientReferralData;
import four.group.jahadi.DTO.Patient.TrainFormData;
import four.group.jahadi.Enums.Access;
import four.group.jahadi.Enums.Insurance;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.TokenInfo;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Routes.Router;
import four.group.jahadi.Service.Area.PatientServiceInArea;
import four.group.jahadi.Service.Area.pdfExport.PdfReportService;
import four.group.jahadi.Validator.ObjectIdConstraint;
import io.swagger.v3.oas.annotations.Operation;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

@RestController
@RequestMapping(value = "/api/region/patient")
@Validated
public class RegionPatientAPIRoutes extends Router {

    @Autowired
    private PatientServiceInArea patientServiceInArea;
    @Autowired
    private PatientRepository patientRepository;
    @Autowired
    private PatientsInAreaRepository patientsInAreaRepository;
    @Autowired
    private PdfReportService pdfReportService;


    @PutMapping(value = "createPatientAndAddToRegion/{areaId}")
    @ResponseBody
    @Operation(
            summary = "افزودن بیمار جدید و افزودن آن به لیست پذیرش در یک منطقه توسط فرد مسئول پذیرش"
    )
    public ResponseEntity<PatientJoinArea> createPatientAndAddToRegion(HttpServletRequest request,
                                            @PathVariable @ObjectIdConstraint ObjectId areaId,
                                            @RequestBody @Valid PatientData patientData
    ) {
       return patientServiceInArea.createPatientAndAddToRegion(getId(request), areaId, patientData);
    }

    @PutMapping(value = "updatePatient/{patientId}/{areaId}", produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseBody
    @Operation(
            summary = "ویرایش اطلاعات بیمار در یک منطقه توسط فرد مسئول پذیرش"
    )
    public Patient updatePatient(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestBody @Valid PatientData patientData
    ) {
        return patientServiceInArea.updatePatient(patientId, getId(request), areaId, patientData);
    }

    @PostMapping(value = "inquiryPatient/{areaId}")
    @ResponseBody
    @Operation(
            summary = "استعلام بیمار توسط مسئول پذیرش در یک منطقه"
    )
    public ResponseEntity<Patient> inquiryPatient(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestBody @Valid InquiryPatientData inquiryPatientData
    ) {
        TokenInfo fullTokenInfo = getFullTokenInfo(request);
        return patientServiceInArea.inquiryPatient(
                fullTokenInfo.getUserId(), areaId, inquiryPatientData,
                fullTokenInfo.getAccesses().contains(Access.GROUP) ? fullTokenInfo.getGroupId() : null
        );
    }

    @PutMapping(value = "addPatientToRegion/{areaId}/{patientId}")
    @ResponseBody
    @Operation(
            summary = "افزودن بیمار از قبل موجود به لیست پذیرش در یک منطقه توسط فرد مسئول پذیرش"
    )
    public ResponseEntity<PatientJoinArea> addPatientToRegion(HttpServletRequest request,
                                   @PathVariable @ObjectIdConstraint ObjectId areaId,
                                   @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        return patientServiceInArea.addPatientToRegion(getId(request), areaId, patientId);
    }

    @DeleteMapping(value = "removePatientFromArea/{areaId}/{patientId}")
    @Operation(
            summary = "حذف بیمار موجود از لیست پذیرش در یک منطقه توسط فرد مسئول پذیرش"
    )
    public void removePatientFromArea(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        patientServiceInArea.removePatientFromArea(getId(request), areaId, patientId);
    }

    @GetMapping(value = "getModulePatients/{areaId}/{moduleId}")
    @ResponseBody
    @Operation(
            summary = "گرفتن لبستی از بیماران پذیرش شده/نشده در یک ماژول خاص در منطقه مدنظر توسط مسئول و یا منشی آن ماژول"
    )
    public ResponseEntity<HashMap<String, Object>> getModulePatients(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @RequestParam(required = false, value = "justRecepted") Boolean justRecepted,
            @RequestParam(required = false, value = "justUnRecepted") Boolean justUnRecepted,
            @RequestParam(required = false, value = "search") String search,
            @RequestParam(value = "pageIndex") @Min(0) @Max(100000) Integer pageIndex,
            @RequestParam(value = "pageSize") @Min(5) @Max(100) Integer pageSize,
            @RequestParam(value = "needTotalElements") Boolean needTotalElements
    ) {
        return patientServiceInArea.getModulePatients(
                getId(request), areaId, moduleId,
                search,
                justRecepted, justUnRecepted,
                pageIndex, pageSize,
                needTotalElements
        );
    }

    @PutMapping(value = "setReceptionStatusOfPatient/{areaId}/{moduleId}/{patientId}")
    @ResponseBody
    @Operation(
            summary = "ست کردن وضعیت پذیرش یک بیمار در ماژول مدنظر در منطقه"
    )
    public void setReceptionStatusOfPatient(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestParam(value = "isRecepted") Boolean isRecepted
    ) {
        patientServiceInArea.setReceptionStatusOfPatient(
                getId(request), areaId, moduleId, patientId, isRecepted
        );
    }

    @GetMapping(value = "getReceptionStatusOfPatient/{areaId}/{moduleId}/{patientId}")
    @ResponseBody
    @Operation(
            summary = "گرفتن وضعیت پذیرش یک بیمار در ماژول مدنظر در منطقه"
    )
    public ResponseEntity<Boolean> getReceptionStatusOfPatient(
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        return ResponseEntity.ok(
                patientServiceInArea.getReceptionStatusOfPatient(
                        areaId, moduleId, patientId
                )
        );
    }

    @GetMapping(value = "getPatients/{areaId}")
    @ResponseBody
    @Operation(
            summary = "گرفتن لبستی از بیماران موجود در منطقه مدنظر توسط مسئول پذیرش"
    )
    public ResponseEntity<HashMap> getPatients(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestParam(value = "pageIndex") @NotNull @Min(0) @Max(10000) Integer pageIndex,
            @RequestParam(value = "pageSize") @NotNull @Min(5) @Max(100) Integer pageSize,
            @RequestParam(value = "needTotalElements") @NotNull boolean needTotalElements,
            @RequestParam(value = "search", required = false) @Size(min = 3) String key
    ) {
        return patientServiceInArea.getPatients(
                getId(request), areaId,
                pageIndex, pageSize, key,
                needTotalElements
        );
    }

    @GetMapping(value = "get-patients-excel-report/{areaId}")
    @Operation(
            summary = "گرفتن خروجی اکسل لبستی از بیماران موجود در منطقه مدنظر توسط مسئول پذیرش"
    )
    public void getPatientsExcelReport(
            HttpServletRequest request,
            HttpServletResponse response,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestParam(value = "search", required = false) @Size(min = 3) String key
    ) {
        patientServiceInArea.getPatientsExcelReport(
                getId(request), areaId, key,
                response
        );
    }

    @GetMapping(value = "getInsuranceList/{areaId}")
    @ResponseBody
    @Operation(
            summary = "گرفتن لبستی از بیماران موجود در منطقه مدنظر توسط مسئول بیمه"
    )
    public ResponseEntity<HashMap> getInsuranceList(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestParam(required = false, value = "justHasInsurance") Boolean justHasInsurance,
            @RequestParam(required = false, value = "justHasNotInsurance") Boolean justHasNotInsurance,
            @RequestParam(value = "pageIndex") @NotNull @Min(0) @Max(10000) Integer pageIndex,
            @RequestParam(value = "pageSize") @NotNull @Min(5) @Max(100) Integer pageSize,
            @RequestParam(required = false, value = "search") @Size(min = 3) String key,
            @RequestParam(value = "needTotalElements") @NotNull boolean needTotalElements
    ) {
        return patientServiceInArea.getInsuranceList(
                getId(request), areaId, justHasInsurance, justHasNotInsurance,
                pageIndex, pageSize, key, needTotalElements
        );
    }

    @GetMapping(value = "getTrainList/{areaId}")
    @ResponseBody
    @Operation(
            summary = "گرفتن لیست آموزش از بیماران موجود در منطقه مدنظر توسط مسئول آموزش"
    )
    public ResponseEntity<HashMap> getTrainList(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @RequestParam(required = false, value = "justAdult") Boolean justAdult,
            @RequestParam(required = false, value = "justChildren") Boolean justChildren,
            @RequestParam(required = false, value = "justTrained") Boolean justTrained,
            @RequestParam(required = false, value = "justNotTrained") Boolean justNotTrained,
            @RequestParam(value = "pageIndex") @NotNull @Min(0) @Max(10000) Integer pageIndex,
            @RequestParam(value = "pageSize") @NotNull @Min(5) @Max(100) Integer pageSize,
            @RequestParam(required = false, value = "search") @Size(min = 3) String key,
            @RequestParam(value = "needTotalElements") @NotNull boolean needTotalElements
    ) {
        return patientServiceInArea.getTrainList(
                getId(request), areaId, justAdult, justChildren,
                justTrained, justNotTrained, pageIndex, pageSize,
                key, needTotalElements
        );
    }

    @PutMapping(value = "setPatientTrainStatus/{areaId}/{patientId}")
    @Operation(
            summary = "ست کردن وضعیت آموزش یک بیمار در منطقه خاص توسط مسئول آموزش"
    )
    public void setPatientTrainStatus(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestParam(value = "hasTrained") Boolean hasTrained
    ) {
        patientServiceInArea.setPatientTrainStatus(
                getId(request), areaId, patientId, hasTrained
        );
    }

    @PutMapping(value = "setPatientTrainFrom/{areaId}/{patientId}")
    @Operation(
            summary = "ست کردن فرم آموزش یک بیمار در منطقه خاص توسط مسئول آموزش"
    )
    public void setPatientTrainFrom(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestBody @Valid TrainFormData trainFormData
    ) {
        patientServiceInArea.setPatientTrainFrom(
                getId(request), areaId, patientId, trainFormData
        );
    }

    @GetMapping(value = "getPatientTrainFrom/{areaId}/{patientId}")
    @Operation(
            summary = "گرفتن فرم آموزش یک بیمار در منطقه"
    )
    public ResponseEntity<TrainForm> getPatientTrainFrom(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        TokenInfo fullTokenInfo = getFullTokenInfo(request);
        return patientServiceInArea.getPatientTrainFrom(
                fullTokenInfo.getUserId(), areaId, patientId,
                fullTokenInfo.getAccesses().contains(Access.GROUP) ? fullTokenInfo.getGroupId() : null
        );
    }


    @GetMapping(value = "getPatientReferrals/{areaId}/{patientId}")
    @Operation(
            summary = "گرفتن ارجاعاتی که یک بیمار در کل منطقه داشته است"
    )
    public ResponseEntity<List<PatientReferral>> getPatientReferrals(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        return patientServiceInArea.getPatientReferrals(
                getId(request), areaId, patientId
        );
    }

    @PutMapping(value = "setPatientInsuranceStatus/{areaId}/{patientId}")
    @Operation(
            summary = "ست کردن وضعیت بیمه یک بیمار در منطقه خاص توسط مسئول بیمه گر"
    )
    public void setPatientInsuranceStatus(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestParam(value = "insurance") Insurance insurance
    ) {
        patientServiceInArea.setPatientInsuranceStatus(
                getId(request), areaId, patientId, insurance
        );
    }

    @PutMapping(value = "addReferralForPatientByOwner/{areaId}/{patientId}/{moduleId}")
    @Operation(
            summary = "ارجاع یک بیمار توسط مسئول منطقه به یک ماژول خاص"
    )
    public void addReferralForPatientByOwner(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @RequestBody(required = false) @Valid PatientReferralData data
    ) {
        patientServiceInArea.addReferralForPatientByOwner(
                getId(request), areaId, patientId, moduleId, data != null ? data.getDesc() : null
        );
    }

    @PutMapping(value = "addReferralForPatient/{areaId}/{srcModuleId}/{destModuleId}/{patientId}")
    @Operation(
            summary = "ارجاع یک بیمار توسط دکتر به یک ماژول دیگر"
    )
    public void addReferralForPatient(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId srcModuleId,
            @PathVariable @ObjectIdConstraint ObjectId destModuleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestBody(required = false) @Valid PatientReferralData data
    ) {
        TokenInfo fullTokenInfo = getFullTokenInfo(request);
        patientServiceInArea.addReferralForPatient(
                fullTokenInfo.getAccesses().contains(Access.GROUP)
                        ? fullTokenInfo.getGroupId()
                        : fullTokenInfo.getUserId(),
                areaId, patientId, srcModuleId, destModuleId,
                data != null ? data.getDesc() : null,
                fullTokenInfo.getAccesses().contains(Access.GROUP)
        );
    }

    @PutMapping(value = "addReferralForPatientByTrainer/{areaId}/{destModuleId}/{patientId}")
    @Operation(
            summary = "ارجاع یک بیمار توسط مسئول آموزش به یک ماژول دیگر"
    )
    public void addReferralForPatient(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId destModuleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestBody(required = false) @Valid PatientReferralData data
    ) {
        patientServiceInArea.addReferralForPatient(
                getId(request), areaId, patientId, null,
                destModuleId, data != null ? data.getDesc() : null,
                false
        );
    }

    @PutMapping(value = "addReferralForPatientBySubModule/{areaId}/{moduleId}/{subModuleId}/{patientId}")
    @Operation(
            summary = "ارجاع یک بیمار توسط دکتر در یک ساب ماژول که ماژول مقصد توسط سیستم تشخیص داده می شود"
    )
    public void addReferralForPatientBySubModule(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @PathVariable @ObjectIdConstraint ObjectId subModuleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        TokenInfo fullTokenInfo = getFullTokenInfo(request);
        patientServiceInArea.addReferralForPatientBySubModule(
                fullTokenInfo.getAccesses().contains(Access.GROUP)
                        ? fullTokenInfo.getGroupId()
                        : fullTokenInfo.getUserId(),
                areaId, patientId, moduleId, subModuleId,
                fullTokenInfo.getAccesses().contains(Access.GROUP)
        );
    }

    @RequestMapping(
            method = RequestMethod.PUT,
            value = "setPatientForm/{areaId}/{moduleId}/{subModuleId}/{patientId}",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    @Operation(
            summary = "ست کردن فرم بیمار توسط پزشک در یک ماژول خاص در یک منطقه"
    )
    public void setPatientForm(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @PathVariable @ObjectIdConstraint ObjectId subModuleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            @RequestParam(name = "forms") String tmp,
            @RequestPart(name = "files", required = false) MultipartFile[] files
    ) {
//        @Valid @Size(min = 1) ValidList<PatientFormData> forms
        try {
            List<PatientFormData> forms = new ObjectMapper().readValue(tmp, new TypeReference<>() {
            });
            if (forms.isEmpty())
                throw new InvalidFieldsException("form size is 0");

            TokenInfo fullTokenInfo = getFullTokenInfo(request);
            patientServiceInArea.setPatientForm(
                    fullTokenInfo.getAccesses().contains(Access.GROUP)
                            ? fullTokenInfo.getGroupId()
                            : fullTokenInfo.getUserId(),
                    areaId, moduleId,
                    subModuleId, patientId, forms,
                    files,fullTokenInfo.getAccesses().contains(Access.GROUP)
            );
        } catch (Exception x) {
            throw new InvalidFieldsException(x.getMessage());
        }
    }

    @GetMapping(value = "getPatientForm/{areaId}/{moduleId}/{subModuleId}/{patientId}")
    @Operation(
            summary = "گرفتن فرم بیمار توسط پزشک در یک ماژول خاص در یک منطقه"
    )
    public ResponseEntity<List<PatientAnswer>> getPatientForm(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId areaId,
            @PathVariable @ObjectIdConstraint ObjectId moduleId,
            @PathVariable @ObjectIdConstraint ObjectId subModuleId,
            @PathVariable @ObjectIdConstraint ObjectId patientId
    ) {
        TokenInfo fullTokenInfo = getFullTokenInfo(request);
        return patientServiceInArea.getPatientForm(
                fullTokenInfo.getAccesses().contains(Access.GROUP)
                        ? fullTokenInfo.getGroupId()
                        : fullTokenInfo.getUserId(),
                areaId, moduleId, subModuleId, patientId
        );
    }


    @GetMapping(value = "patientReport/{patientId}")
    @Operation(
            summary = "گرفتن فرم بیمار توسط پزشک در یک ماژول خاص در یک منطقه"
    )
    public void patientReport(
            HttpServletRequest request,
            @PathVariable @ObjectIdConstraint ObjectId patientId,
            HttpServletResponse response
    ) {
        patientServiceInArea.patientReport(
                patientId, null, response, getFullTokenInfo(request)
        );
    }

    @GetMapping("/patientReportPdf/{patientId}")
    public void patientReportPdf(
            @PathVariable ObjectId patientId,
            @RequestParam(required = false) ObjectId areaId,
            HttpServletResponse response
    ) throws IOException {

        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(InvalidIdException::new);

        List<PatientsInArea> patientForms;
        if (areaId != null) {
            Optional<PatientsInArea> form = patientsInAreaRepository
                    .findByAreaIdAndPatientId(areaId, patientId);
            patientForms = form.map(Collections::singletonList)
                    .orElse(Collections.emptyList());
        } else {
            patientForms = patientsInAreaRepository.findByPatientId(patientId);
        }

        byte[] pdf = pdfReportService.generatePdf(patient, patientForms);

        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition",
                "inline; filename=\"patientReport-" + patientId + ".pdf\"");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf);
        response.getOutputStream().flush();
    }
}
