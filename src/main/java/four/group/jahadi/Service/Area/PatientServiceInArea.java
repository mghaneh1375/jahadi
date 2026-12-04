package four.group.jahadi.Service.Area;

import com.mongodb.DuplicateKeyException;
import four.group.jahadi.DTO.ModuleForms.PatientFormData;
import four.group.jahadi.DTO.Patient.GroupPatientFilter;
import four.group.jahadi.DTO.Patient.InquiryPatientData;
import four.group.jahadi.DTO.Patient.PatientData;
import four.group.jahadi.DTO.Patient.TrainFormData;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Utility.PatientAge;
import four.group.jahadi.Enums.IdentifierType;
import four.group.jahadi.Enums.Insurance;
import four.group.jahadi.Enums.Module.AnswerType;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Exception.InvalidFieldsException;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.*;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.Area.GroupPatientsRepository;
import four.group.jahadi.Repository.Area.impl.GroupPatientAreaOption;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Service.ExcelService;
import four.group.jahadi.Service.SerialNumberService;
import four.group.jahadi.Utility.FileUtils;
import four.group.jahadi.Utility.PairValue;
import four.group.jahadi.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static four.group.jahadi.Service.Area.AreaUtils.findModule;
import static four.group.jahadi.Service.Area.AreaUtils.findStartedArea;
import static four.group.jahadi.Service.Area.ReportUtil.prepareHttpServletResponse;
import static four.group.jahadi.Utility.FileUtils.removeFile;
import static four.group.jahadi.Utility.FileUtils.uploadFile;
import static four.group.jahadi.Utility.StaticValues.ONE_MB;

@Service
@RequiredArgsConstructor
public class PatientServiceInArea {

    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.data.mongodb.core.MongoTemplate dentalMongo;

    public final static String UPLOAD_FOLDER = "patients_docs";
    private final PatientsInAreaRepository patientsInAreaRepository;
    private final GroupPatientsRepository groupPatientsRepository;
    private final ModuleRepository moduleRepository;
    private final PatientRepository patientRepository;
    private final TripRepository tripRepository;
    private final ExcelService excelService;
    private final ReportServiceInArea reportServiceInArea;
    private final SerialNumberService serialNumberService;

    @Value("${custom.application.mode}")
    private String appMode;

    private final static List<String> PATIENTS_EXCEL_COLS = List.of(
            "نام و نام خانوادگی",
            "ملیت",
            "جنسیت",
            "کدملی/کد اتباع",
            "شماره تلفن",
            "نام پدر",
            "بیمه",
            "وضعیت سنی",
            "تاریخ تولد",
            "شغل",
            "شماره پرونده"
    );

    public ResponseEntity<HashMap> getPatients(
            ObjectId userId, ObjectId areaId,
            Integer pageIndex, Integer pageSize,
            String searchKey, boolean needTotalSize
    ) {
        //todo: check finalize
        Trip trip = tripRepository.findActiveByAreaIdAndResponsibleId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
        List<PatientJoinArea> list = patientsInAreaRepository.findPatientsByAreaId(
                areaId, pageIndex * pageSize, pageSize, searchKey
        );
        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("patients", list);

        if (needTotalSize) {
            Long totalElements = patientsInAreaRepository.countPatientsByAreaId(
                    areaId, searchKey
            );
            hashMap.put("totalElements", totalElements == null ? 0 : totalElements);
        }

        return new ResponseEntity<>(
                hashMap,
                HttpStatus.OK
        );
    }

    public ResponseEntity<HashMap> getGroupPatients(
            ObjectId groupId, GroupPatientFilter filter,
            Integer pageIndex, Integer pageSize, boolean needTotalSize
    ) {
        GroupPatientsRepository.PatientPage page = groupPatientsRepository.findPatients(
                groupId, filter, pageIndex * pageSize, pageSize, needTotalSize);
        HashMap<String, Object> response = new HashMap<>();
        response.put("patients", page.getPatients());
        if (needTotalSize) response.put("totalElements", page.getTotalElements());
        return ResponseEntity.ok(response);
    }

    public ResponseEntity<List<GroupPatientAreaOption>> getGroupPatientFilterAreas(ObjectId groupId) {
        return ResponseEntity.ok(groupPatientsRepository.findFilterAreas(groupId));
    }

    public void getPatientsExcelReport(
            ObjectId userId, ObjectId areaId,
            String searchKey, HttpServletResponse response
    ) {
        Trip trip = tripRepository.findActiveByAreaIdAndResponsibleId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
        List<PatientJoinArea> list = patientsInAreaRepository.findPatientsByAreaId(
                areaId, 0, Integer.MAX_VALUE, searchKey
        );

        Workbook patients = excelService.createExcel(Collections.singletonList("بیماران"));
        Sheet sheet = patients.getSheetAt(0);
        excelService.writeExcelHeader(
                sheet, PATIENTS_EXCEL_COLS
        );

        AtomicInteger atomicInteger = new AtomicInteger(1);
        list.forEach(item -> {
            Row row = sheet.createRow(atomicInteger.getAndIncrement());
            int cellIdx = 0;
            Cell cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getName());
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getIdentifierType() == null
                    ? ""
                    : item.getPatientInfo().getIdentifierType().equals(IdentifierType.NATIONAL_CODE) ? "ایرانی" : "اتباع"
            );
            cell = row.createCell(cellIdx++);
            cell.setCellValue(
                    item.getPatientInfo().getSex() == null
                            ? ""
                            : item.getPatientInfo().getSex().getFaTranslate()
            );
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getIdentifier());
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getPhone());
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getFatherName());
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getInsurance() == null
                    ? ""
                    : item.getPatientInfo().getInsurance().getFaTranslate()
            );
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getAgeType() == null
                    ? ""
                    : item.getPatientInfo().getAgeType().getFaTranslate()
            );
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getBirthDate() == null ? "" : Utility.convertUTCDateToJalaliDate(item.getPatientInfo().getBirthDate()));
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getJob());
            cell = row.createCell(cellIdx++);
            cell.setCellValue(item.getPatientInfo().getPatientNo());
        });

        prepareHttpServletResponse(
                response, patients, "patients"
        );
    }

    public ResponseEntity<HashMap> getInsuranceList(
            ObjectId userId, ObjectId areaId,
            Boolean justHasInsurance, Boolean justHasNotInsurance,
            Integer pageIndex, Integer pageSize,
            String key, boolean needTotalElements
    ) {
        if (justHasInsurance == null)
            justHasInsurance = false;

        if (justHasNotInsurance == null)
            justHasNotInsurance = false;

        if (!justHasInsurance && !justHasNotInsurance) throw new InvalidFieldsException("incorrect filter");

        Trip trip = tripRepository.findActiveByAreaIdAndInsurancerId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
        List<PatientJoinArea> patientsInArea;

        if (justHasInsurance)
            patientsInArea = patientsInAreaRepository.findPatientsHasInsuranceByAreaId(areaId, pageIndex * pageSize, pageSize, key);
        else
            patientsInArea = patientsInAreaRepository.findPatientsNotHasInsuranceByAreaId(areaId, pageIndex * pageSize, pageSize, key);

        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("patients", patientsInArea);

        if (needTotalElements) {
            Long totalSize = justHasInsurance
                    ? patientsInAreaRepository.countPatientsHasInsuranceByAreaId(
                    areaId, key
            ) :
                    patientsInAreaRepository.countPatientsNotHasInsuranceByAreaId(
                            areaId, key
                    );
            hashMap.put("totalElements", totalSize == null ? 0 : totalSize);
        }

        return new ResponseEntity<>(hashMap, HttpStatus.OK);
    }

    public ResponseEntity<HashMap> getTrainList(
            ObjectId userId, ObjectId areaId,
            Boolean justAdult, Boolean justChildren,
            Boolean justTrained, Boolean justNotTrained,
            Integer pageIndex, Integer pageSize,
            String key, boolean needTotalElements
    ) {
        if (justTrained == null)
            justTrained = false;

        if (justNotTrained == null)
            justNotTrained = false;

        if (justAdult == null)
            justAdult = false;

        if (justChildren == null)
            justChildren = false;

        if (!justAdult && !justChildren)
            throw new InvalidFieldsException("لطفا فیلتر سن را وارد نمایید");

        if (!justTrained && !justNotTrained)
            throw new InvalidFieldsException("لطفا فیلتر آموزش را وارد نمایید");

        Trip trip = tripRepository.findActiveByAreaIdAndResponsibleId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
        List<PatientJoinArea> patientsInArea = patientsInAreaRepository.findPatientsByAreaIdByTrainStatusAndAgeType(
                areaId, justTrained, justAdult ? "ADULT" : "CHILD", pageIndex * pageSize, pageSize, key
        );

        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("patients", patientsInArea);

        if (needTotalElements) {
            Long totalSize = patientsInAreaRepository.countPatientsByAreaIdByTrainStatusAndAgeType(
                    areaId, justTrained, justAdult ? "ADULT" : "CHILD", key
            );
            hashMap.put("totalElements", totalSize == null ? 0 : totalSize);
        }

        return new ResponseEntity<>(hashMap, HttpStatus.OK);
    }

    @CacheEvict(value = "inquiryPatient", allEntries = true)
    public Patient updatePatient(
            ObjectId patientId, ObjectId userId,
            ObjectId areaId, PatientData patientData
    ) {
        Patient patient = patientRepository.findById(patientId).orElseThrow(InvalidIdException::new);
//        if (!patientsInAreaRepository.existByAreaIdAndPatientId(areaId, patientId))
//            throw new NotAccessException();

        Trip trip = tripRepository.findActiveByAreaIdAndDispatcherId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);
        findStartedArea(trip, areaId, false);

        LocalDateTime birthDate = PatientAge.birthDate(patientData.getBirthDate());
        patient.setAgeType(PatientAge.classify(birthDate));
        patient.setJob(patientData.getJob());
        patient.setSex(patientData.getSex());
        patient.setPhone(patientData.getPhone());
        patient.setName(patientData.getName());
        patient.setFatherName(patientData.getFatherName());
        patient.setIdentifier(patientData.getIdentifier());
        patient.setIdentifierType(patientData.getIdentifierType());
        patient.setInsurance(patientData.getInsurance());
        patient.setBirthDate(birthDate);

        patientRepository.save(patient);
        return patient;
    }

    @CacheEvict(value = "inquiryPatient", allEntries = true)
    public ResponseEntity<PatientJoinArea> createPatientAndAddToRegion(ObjectId userId, ObjectId areaId, PatientData patientData) {
        Trip trip = tripRepository.findActiveByAreaIdAndDispatcherId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area area = findStartedArea(trip, areaId, false);
        if(Objects.equals(Boolean.TRUE, area.getStopReception())) {
            throw new InvalidFieldsException("پذیرش بیمار متوقف شده است");
        }

        if (patientRepository.countByIdentifierAndIdentifierType(
                patientData.getIdentifier(), patientData.getIdentifierType()
        ) > 0) {
            throw new InvalidFieldsException("اطلاعات بیمار پیش از این وارد شده است");
        }

        try {
            LocalDateTime birthDate = PatientAge.birthDate(patientData.getBirthDate());
            Patient newPatient = Patient.builder().ageType(PatientAge.classify(birthDate))
                    .job(patientData.getJob())
                    .sex(patientData.getSex())
                    .phone(patientData.getPhone())
                    .name(patientData.getName())
                    .fatherName(patientData.getFatherName())
                    .identifier(patientData.getIdentifier())
                    .identifierType(patientData.getIdentifierType())
                    .insurance(patientData.getInsurance())
                    .patientNo(
                            serialNumberService.generate(area.getSerialPrefix(), area.getId().toString(), 4)
                    )
                    .birthDate(birthDate)
                    .build();

            patientRepository.insert(newPatient);
            ObjectId oId = doAddPatientToRegion(area, newPatient.getId(), newPatient.getAgeType());

            return ResponseEntity.ok(
                    PatientJoinArea
                            .builder()
                            .patientInfo(newPatient)
                            .createdAt(LocalDateTime.now())
                            .trained(false)
                            .id(oId)
                            .build()
            );
        } catch (DuplicateKeyException e) {
            throw new InvalidFieldsException("اطلاعات بیمار پیش از این وارد شده است");
        }
    }

    private ObjectId doAddPatientToRegion(Area area, ObjectId patientId, AgeType ageType) {
        PatientsInArea patientInArea = PatientsInArea.builder()
                .patientId(patientId)
                .areaId(area.getId())
                .trained(false)
                .build();

        patientsInAreaRepository.insert(patientInArea);
        return patientInArea.getId();
    }

    @CacheEvict(value = "inquiryPatient", allEntries = true)
    public ResponseEntity<PatientJoinArea> addPatientToRegion(ObjectId userId, ObjectId areaId, ObjectId patientId) {
        Trip trip = tripRepository.findActiveByAreaIdAndDispatcherId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area area = findStartedArea(trip, areaId, false);
        Patient patient = patientRepository.findById(patientId).orElseThrow(InvalidIdException::new);

//        if (patientsInAreaRepository.existByAreaIdAndPatientId(areaId, patientId))
//            throw new InvalidFieldsException("فرد مورد نظر پیش از این افزوده شده است");
        Optional<PatientsInArea> patientsInAreaOptional = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId);
        ObjectId oId;
        LocalDateTime createdAt;
        Boolean trained;

        if (patientsInAreaOptional.isEmpty()) {
            oId = doAddPatientToRegion(area, patientId, patient.getAgeType());
            createdAt = LocalDateTime.now();
            trained = false;
        } else {
            oId = patientsInAreaOptional.get().getId();
            createdAt = patientsInAreaOptional.get().getCreatedAt();
            trained = patientsInAreaOptional.get().getTrained();
            if (trained == null) trained = false;
        }

        return ResponseEntity.ok(PatientJoinArea
                .builder()
                .patientInfo(patient)
                .createdAt(createdAt)
                .trained(trained)
                .id(oId)
                .build()
        );
    }

    @Cacheable(cacheNames = "inquiryPatient", key = "#userId + '_' + #areaId + '_' + #patientData.identifier + '_' + #groupId")
    public ResponseEntity<Patient> inquiryPatient(
            ObjectId userId, ObjectId areaId,
            InquiryPatientData patientData,
            ObjectId groupId
    ) {
        if (groupId != null)
            tripRepository.findByGroupIdAndAreaId(groupId, areaId).orElseThrow(NotAccessException::new);
        else
            tripRepository.findActiveByAreaIdAndResponsibleId(areaId, userId, Utility.getCurrLocalDateTime())
                    .orElseThrow(NotAccessException::new);

        Patient patient = patientRepository.findByIdentifierAndIdentifierType(
                patientData.getIdentifier(), patientData.getIdentifierType()
        ).orElseGet(() -> null);

        return new ResponseEntity<>(patient, HttpStatus.OK);
    }

    public List<PatientReferral> doAddReferral(
            List<PatientReferral> referrals,
            ObjectId moduleId,
            boolean addDuplicate,
            String desc,
            ObjectId referBy
    ) {

        if (referrals == null)
            referrals = new ArrayList<>();

        List<PatientReferral> wantedPatientReferral =
                referrals.stream().filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                        .collect(Collectors.toList());

        if (wantedPatientReferral.stream().anyMatch(patientReferral -> !patientReferral.isRecepted()) ||
                (!addDuplicate && wantedPatientReferral.size() > 0)
        )
            return referrals;

        referrals.add(
                (PatientReferral) PatientReferral
                        .builder()
                        .moduleId(moduleId)
                        .desc(desc)
                        .referBy(referBy)
                        .build().createId()
        );

        return referrals;
    }

    public void addReferralForPatientByOwner(
            ObjectId ownerId, ObjectId areaId,
            ObjectId patientId, ObjectId moduleId,
            String desc
    ) {
        Trip trip = tripRepository.findByAreaIdAndOwnerId(areaId, ownerId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, false);
        foundArea.getModules().stream().filter(module ->
                module.getModuleId().equals(moduleId)).findFirst().orElseThrow(InvalidIdException::new);

        PatientsInArea patientInArea = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        patientInArea.setReferrals(
                doAddReferral(
                        patientInArea.getReferrals(),
                        moduleId,
                        true,
                        desc, null
                )
        );
        patientsInAreaRepository.save(patientInArea);
    }

    public void addReferralForPatient(
            ObjectId userId, ObjectId areaId,
            ObjectId patientId, ObjectId srcModuleId,
            ObjectId destModuleId, String desc,
            boolean isPrivilegeAccess
    ) {
        Trip trip = tripRepository.findByAreaIdAndResponsibleId(areaId, userId)
                .orElseThrow(NotAccessException::new);
        Area foundArea = findStartedArea(trip, areaId, false);

        if (srcModuleId != null) {
            ModuleInArea srcModuleInArea = findModule(foundArea, srcModuleId,
                    isPrivilegeAccess ? null : userId, null
            );
            Module srcModule = moduleRepository.findById(srcModuleInArea.getModuleId()).orElseThrow(UnknownError::new);
            if (!srcModule.isReferral())
                throw new InvalidFieldsException("در این ماژول امکان ارجاع دهی وجود ندارد");
        } else if (foundArea.getTrainers() == null ||
                (!foundArea.getTrainers().contains(userId) && !foundArea.getOwnerId().equals(userId))
        )
            throw new NotAccessException();

        foundArea
                .getModules().stream()
                .filter(moduleIter -> moduleIter.getModuleId().equals(destModuleId))
                .findFirst().orElseThrow(InvalidIdException::new);

        PatientsInArea patientInArea = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        patientInArea.setReferrals(
                doAddReferral(
                        patientInArea.getReferrals(),
                        destModuleId,
                        true,
                        desc, userId
                )
        );
        patientsInAreaRepository.save(patientInArea);
    }

    public void addReferralForPatientBySubModule(
            ObjectId userId, ObjectId areaId,
            ObjectId patientId, ObjectId srcModuleId,
            ObjectId srcSubModuleId, boolean isPrivilegeAccess
    ) {
        Module module = moduleRepository.findById(srcModuleId).orElseThrow(InvalidIdException::new);
        SubModule subModule = module.getSubModules()
                .stream()
                .filter(subModuleItr -> subModuleItr.getId().equals(srcSubModuleId))
                .findFirst()
                .orElseThrow(InvalidIdException::new);

        if (!subModule.isReferral())
            throw new InvalidFieldsException("در این بخش امکان ارجاع دهی وجود ندارد");

        Trip trip = tripRepository.findByAreaIdAndResponsibleId(areaId, userId)
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, isPrivilegeAccess);
        findModule(
                foundArea,
                srcModuleId,
                foundArea.getOwnerId().equals(userId) || isPrivilegeAccess ? null : userId
                , null
        );

        PatientsInArea patientInArea = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        patientInArea
                .getReferrals()
                .stream()
                .filter(patientReferral -> patientReferral.getModuleId().equals(srcModuleId))
                .findFirst().orElseThrow(NotAccessException::new);

        Set<ObjectId> destinationIds = new LinkedHashSet<>();
        if ("غربالگری پایه".equals(module.getName()) && "غربالگری مامایی".equals(subModule.getName())) {
            for (String destinationName : List.of("مامایی", "متخصص زنان")) {
                Module destination = moduleRepository.findByName(destinationName);
                if (destination != null && destination.getId() != null)
                    destinationIds.add(destination.getId());
            }
        } else if (subModule.getReferTo() != null) {
            destinationIds.add(subModule.getReferTo());
        }

        destinationIds.retainAll(foundArea.getModules().stream()
                .map(ModuleInArea::getModuleId)
                .collect(Collectors.toSet()));
        if (destinationIds.isEmpty()) {
            if ("DENTAL_SCREENING".equals(module.getSemanticKey()))
                throw new InvalidFieldsException("ماژول دندانپزشکی به این منطقه اختصاص داده نشده است");
            return;
        }

        for (ObjectId destinationId : destinationIds) {
            patientInArea.setReferrals(
                    doAddReferral(
                            patientInArea.getReferrals(),
                            destinationId,
                            true,
                            null, userId
                    )
            );
        }
        patientsInAreaRepository.save(patientInArea);
    }

    public void setPatientTrainFrom(
            ObjectId userId, ObjectId areaId,
            ObjectId patientId, TrainFormData data
    ) {

        Trip trip = tripRepository.findActiveByAreaIdAndTrainerId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, false);
        if (!foundArea.getOwnerId().equals(userId) &&
                (
                        foundArea.getTrainers() == null ||
                                !foundArea.getTrainers().contains(userId)
                )
        )
            throw new NotAccessException();

        PatientsInArea patient = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        patient.setTrainForm(
                TrainForm
                        .builder()
                        .shepesh(data.getShepesh())
                        .weight(data.getWeight())
                        .height(data.getHeight())
                        .description(data.getDescription())
                        .recvShampoo(data.getRecvShampoo())
                        .recvCulturePackage(data.getRecvCulturePackage())
                        .BMI(data.getWeight() / Math.pow(data.getHeight() / 100.0, 2))
                        .build()
        );
        patientsInAreaRepository.save(patient);
    }

    public ResponseEntity<TrainForm> getPatientTrainFrom(
            ObjectId userId, ObjectId areaId,
            ObjectId patientId, ObjectId groupId
    ) {
        Trip trip;
        if (groupId != null)
            trip = tripRepository.findByGroupIdAndAreaId(groupId, areaId)
                    .orElseThrow(NotAccessException::new);
        else
            trip = tripRepository.findActiveByAreaIdAndTrainerId(areaId, userId, Utility.getCurrLocalDateTime())
                    .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
//        if (!foundArea.getOwnerId().equals(userId) &&
//                (
//                        foundArea.getTrainers() == null ||
//                                !foundArea.getTrainers().contains(userId)
//                )
//        )
//            throw new NotAccessException();

        PatientsInArea patient = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        return new ResponseEntity<>(patient.getTrainForm(), HttpStatus.OK);
    }


    public ResponseEntity<List<PatientReferral>> getPatientReferrals(ObjectId userId, ObjectId areaId, ObjectId patientId) {

        Trip trip = tripRepository.findActiveByAreaIdAndResponsibleId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, false);
        PatientsInArea patient = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);

        List<PatientReferral> referrals = patient.getReferrals();
        if (referrals == null)
            return new ResponseEntity<>(new ArrayList<>(), HttpStatus.OK);

        List<ModuleInArea> modules = foundArea.getModules();
        HashMap<ObjectId, PairValue> moduleNames = new HashMap<>();

        referrals.forEach(patientReferral -> {
            patientReferral.setForms(null);
            if (moduleNames.containsKey(patientReferral.getModuleId())) {
                patientReferral.setModuleName(moduleNames.get(patientReferral.getModuleId()).getKey().toString());
                patientReferral.setModuleTabName(moduleNames.get(patientReferral.getModuleId()).getValue().toString());
            } else {
                modules.stream().filter(module -> module.getModuleId().equals(patientReferral.getModuleId()))
                        .findFirst().ifPresent(module -> {
                            patientReferral.setModuleName(module.getModuleName());
                            moduleNames.put(module.getModuleId(), new PairValue(module.getModuleName(), module.getModuleTabName()));
                        });
            }
        });

        return new ResponseEntity<>(referrals, HttpStatus.OK);
    }

    public void setPatientTrainStatus(
            ObjectId userId, ObjectId areaId,
            ObjectId patientId, Boolean hasTrained
    ) {
        Trip trip = tripRepository.findActiveByAreaIdAndTrainerId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, false);
        if (!foundArea.getOwnerId().equals(userId) &&
                (
                        foundArea.getTrainers() == null ||
                                !foundArea.getTrainers().contains(userId)
                )
        )
            throw new NotAccessException();

        PatientsInArea patient = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId)
                .orElseThrow(InvalidIdException::new);
        patient.setTrained(hasTrained);

        if (hasTrained) {
            foundArea.getModules().stream()
                    .filter(module ->
                            module.getModuleName().equals("غربالگری پایه") ||
                                    module.getModuleName().equals("غربالگری روان") ||
                                    module.getModuleName().equals("غربالگری دندانپزشکی")
                    )
                    .forEach(module -> patient.setReferrals(
                            doAddReferral(
                                    patient.getReferrals(),
                                    module.getModuleId(),
                                    false,
                                    null, null
                            )
                    ));
        }

        patientsInAreaRepository.save(patient);
    }

    public void setPatientInsuranceStatus(
            ObjectId userId, ObjectId areaId, ObjectId patientId, Insurance insuranceStatus
    ) {
        Trip trip = tripRepository.findActiveByAreaIdAndInsurancerId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        Area foundArea = findStartedArea(trip, areaId, false);
        if (!foundArea.getOwnerId().equals(userId) &&
                (
                        foundArea.getInsurancers() == null ||
                                !foundArea.getInsurancers().contains(userId)
                )
        )
            throw new NotAccessException();

        if (!patientsInAreaRepository.existByAreaIdAndPatientId(areaId, patientId))
            throw new InvalidIdException();

        Patient patient = patientRepository.findById(patientId)
                .orElseThrow(InvalidIdException::new);

        patient.setInsurance(insuranceStatus);
        patientRepository.save(patient);
    }

    public ResponseEntity<HashMap<String, Object>> getModulePatients(
            ObjectId userId, ObjectId areaId, ObjectId moduleId,
            String search,
            Boolean justRecepted, Boolean justUnRecepted,
            int pageIndex, int pageSize,
            Boolean needTotalElements
    ) {
        if (justRecepted == null)
            justRecepted = false;

        if (justUnRecepted == null)
            justUnRecepted = false;

        if (!justRecepted && !justUnRecepted)
            throw new InvalidFieldsException("لطفا فیلتر پذیرش را وارد نمایید");

        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
                areaId, userId, moduleId
        ).orElseThrow(NotAccessException::new);

        Area area = AreaUtils.findStartedArea(trip, areaId, false);
        ModuleInArea moduleInArea = AreaUtils.findModule(
                area, moduleId,
                null, null
//              todo:
//                userId.equals(area.getOwnerId()) ? null : userId,
//                userId.equals(area.getOwnerId()) ? null : userId
        );

        List<PatientJoinArea> patients;
        Long totalElements = 0L;

        if (justRecepted) {
            patients = patientsInAreaRepository.findReceptedPatientsListInModuleByAreaId(
                    areaId, moduleId, pageIndex * pageSize, pageSize, search
            );
            if (needTotalElements) {
                if (search == null) {
                    totalElements = patientsInAreaRepository.countReceptedPatientsInModuleByAreaId(
                            areaId, moduleId
                    );
                } else {
                    totalElements = patientsInAreaRepository.countReceptedPatientsInModuleByAreaId(
                            areaId, moduleId, search
                    );
                }
            }
        } else {
            patients = patientsInAreaRepository.findUnReceptedPatientsListInModuleByAreaId(
                    areaId, moduleId, pageIndex * pageSize, pageSize, search
            );
            if (needTotalElements) {
                if (search == null) {
                    totalElements = patientsInAreaRepository.countUnReceptedPatientsInModuleByAreaId(
                            areaId, moduleId
                    );
                } else {
                    totalElements = patientsInAreaRepository.countUnReceptedPatientsInModuleByAreaId(
                            areaId, moduleId, search
                    );
                }
            }
        }

        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("moduleName", moduleInArea.getModuleName());
        hashMap.put("patients", patients);
        hashMap.put("totalElements", totalElements == null ? 0 : totalElements);

        return new ResponseEntity<>(hashMap, HttpStatus.OK);
    }

    public void setReceptionStatusOfPatient(
            ObjectId userId, ObjectId areaId,
            ObjectId moduleId, ObjectId patientId, boolean isRecepted
    ) {
        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
                areaId, userId, moduleId
        ).orElseThrow(NotAccessException::new);

        Area area = AreaUtils.findStartedArea(trip, areaId, false);
        AreaUtils.findModule(
                area, moduleId,
                userId.equals(area.getOwnerId()) ? null : userId,
                userId.equals(area.getOwnerId()) ? null : userId
        );

        PatientsInArea patientInArea =
                patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId).orElseThrow(InvalidIdException::new);

        if (patientInArea.getReferrals() == null)
            throw new InvalidIdException();

        Optional<PatientReferral> optionalPatientReferral =
                patientInArea.getReferrals().stream()
                        .filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                        .reduce((first, second) -> second);

        if (optionalPatientReferral.isEmpty())
            throw new InvalidIdException();

        PatientReferral wantedReferral = optionalPatientReferral.get();
        wantedReferral.setRecepted(isRecepted);
        if (isRecepted)
            wantedReferral.setReceptedAt(LocalDateTime.now());

        patientsInAreaRepository.save(patientInArea);
    }

    public boolean getReceptionStatusOfPatient(
            ObjectId areaId, ObjectId moduleId, ObjectId patientId
    ) {
        PatientsInArea patientInArea =
                patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId).orElseThrow(InvalidIdException::new);

        if (patientInArea.getReferrals() == null)
            return false;

        Optional<PatientReferral> optionalPatientReferral =
                patientInArea.getReferrals().stream()
                        .filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                        .reduce((first, second) -> second);

        if (optionalPatientReferral.isEmpty())
            return false;

        PatientReferral wantedReferral = optionalPatientReferral.get();
        return wantedReferral.isRecepted();
    }

    private List<ObjectId> getMandatoryQuestionIds(List<Question> questions) {

        List<ObjectId> mandatoryQuestionIds = questions.stream()
                .filter(question ->
                        (question.getQuestionType().equals(QuestionType.SIMPLE) && ((SimpleQuestion) question).getRequired()) ||
                                (question.getQuestionType().equals(QuestionType.TABLE) && ((TableQuestion) question).getRequired())
                )
                .map(Question::getId).collect(Collectors.toList());

        mandatoryQuestionIds.addAll(
                questions.stream()
                        .filter(question -> question.getQuestionType().equals(QuestionType.CHECK_LIST) && question instanceof SimpleQuestion && ((SimpleQuestion) question).getRequired())
                        .map(question -> question.getId())
                        .collect(Collectors.toList())
        );

        mandatoryQuestionIds.addAll(
                questions.stream()
                        .filter(question -> question.getQuestionType().equals(QuestionType.CHECK_LIST) && question instanceof CheckListGroupQuestion)
                        .map(question -> ((CheckListGroupQuestion) question).getQuestions())
                        .flatMap(List::stream)
                        .filter(SimpleQuestion::getRequired)
                        .map(Question::getId)
                        .collect(Collectors.toList())
        );

        mandatoryQuestionIds.addAll(
                questions.stream()
                        .filter(question -> question.getQuestionType().equals(QuestionType.GROUP))
                        .map(question -> ((GroupQuestion) question).getQuestions())
                        .flatMap(List::stream)
                        .filter(question ->
                                (question.getQuestionType().equals(QuestionType.SIMPLE) && ((SimpleQuestion) question).getRequired()) ||
                                        (question.getQuestionType().equals(QuestionType.TABLE) && ((TableQuestion) question).getRequired())
                        )
                        .map(Question::getId)
                        .collect(Collectors.toList())
        );

        mandatoryQuestionIds.addAll(
                questions.stream()
                        .filter(question -> question.getQuestionType().equals(QuestionType.MULTI_ANSWER))
                        .map(question -> ((MultiAnswerQuestion) question).getQuestions())
                        .flatMap(List::stream)
                        .filter(question ->
                                question.getQuestionType().equals(QuestionType.SIMPLE) && ((SimpleQuestion) question).getRequired()
                        )
                        .map(Question::getId)
                        .collect(Collectors.toList())
        );

        return mandatoryQuestionIds;
    }

    private HashMap<ObjectId, A> getSubModuleAllQuestions(List<Question> questions) {
        HashMap<ObjectId, A> allQuestions = new HashMap<>();
        questions.stream()
                .filter(question ->
                        question.getQuestionType().equals(QuestionType.SIMPLE))
                .forEach(question -> {
                    SimpleQuestion simpleQuestion = ((SimpleQuestion) question);
                    allQuestions.put(
                            question.getId(),
                            A.builder()
                                    .questionType(QuestionType.SIMPLE)
                                    .canWriteDesc(simpleQuestion.getCanWriteDesc())
                                    .required(simpleQuestion.getRequired())
                                    .answerType(simpleQuestion.getAnswerType())
                                    .options(
                                            simpleQuestion.getOptions() == null ? null :
                                                    simpleQuestion.getOptions().stream().map(PairValue::getKey).collect(Collectors.toList())
                                    )
                                    .build()
                    );
                });

        questions.stream()
                .filter(question ->
                        question.getQuestionType().equals(QuestionType.TABLE))
                .forEach(question -> {
                    TableQuestion tableQuestion = (TableQuestion) question;
                    allQuestions.put(
                            question.getId(),
                            A.builder()
                                    .required(tableQuestion.getRequired())
                                    .questionType(QuestionType.TABLE)
                                    .rows(tableQuestion.getRowsCount())
                                    .cols(
                                            tableQuestion.getFirstColumn() != null && tableQuestion.getFirstColumn().size() > 0
                                                    ? tableQuestion.getHeaders().size() - 1
                                                    : tableQuestion.getHeaders().size()
                                    )
                                    .answerType(tableQuestion.getAnswerType())
                                    .build()
                    );
                });

        questions.stream()
                .filter(question -> question.getQuestionType().equals(QuestionType.CHECK_LIST))
                .forEach(checkListQuestion -> {
                    if (checkListQuestion instanceof CheckListGroupQuestion) {
                        CheckListGroupQuestion checkListGroupQuestion = ((CheckListGroupQuestion) checkListQuestion);
                        List<Object> options = checkListGroupQuestion.getOptions().stream().map(PairValue::getKey).map(Object::toString).collect(Collectors.toList());

                        checkListGroupQuestion.getQuestions()
                                .forEach(question -> {
                                    A a = A.builder()
                                            .required(question.getRequired())
                                            .questionType(QuestionType.CHECK_LIST)
                                            .answerType(AnswerType.TICK)
                                            .canWriteDesc(checkListGroupQuestion.getCanWriteDesc())
                                            .canWriteReason(checkListGroupQuestion.getCanWriteReason())
                                            .canWriteReport(checkListGroupQuestion.getCanWriteReport())
                                            .canWriteTime(checkListGroupQuestion.getCanWriteTime())
                                            .canWriteSampleInfoDesc(checkListGroupQuestion.getCanWriteSampleInfoDesc())
                                            .canUploadFile(checkListGroupQuestion.getCanUploadFile())
                                            .options(options)
                                            .build();

                                    if (checkListGroupQuestion.getMarkable()) {
                                        a.setParentId(checkListGroupQuestion.getId());
                                        a.setQuestionId(question.getId());
                                        a.setMarks(checkListGroupQuestion.getMarks());
                                    }

                                    allQuestions.put(question.getId(), a);
                                });
                    } else if (checkListQuestion instanceof SimpleQuestion) {
                        SimpleQuestion question = ((SimpleQuestion) checkListQuestion);
                        List<Object> options = question.getOptions().stream().map(PairValue::getKey).map(Object::toString).collect(Collectors.toList());

                        A a = A.builder()
                                .required(question.getRequired())
                                .questionType(QuestionType.CHECK_LIST)
                                .answerType(AnswerType.TICK)
                                .canWriteDesc(question.getCanWriteDesc())
                                .canWriteReason(false)
                                .canWriteReport(false)
                                .canWriteTime(false)
                                .canWriteSampleInfoDesc(false)
                                .canUploadFile(false)
                                .options(options)
                                .build();
                        allQuestions.put(question.getId(), a);
                    }
                });

        List<Question> groupQuestions = questions.stream()
                .filter(question -> question.getQuestionType().equals(QuestionType.GROUP))
                .map(question -> ((GroupQuestion) question).getQuestions())
                .flatMap(List::stream)
                .collect(Collectors.toList());

        if (groupQuestions.size() > 0) {
            HashMap<ObjectId, A> tmp = getSubModuleAllQuestions(groupQuestions);
            for (ObjectId id : tmp.keySet())
                allQuestions.put(id, tmp.get(id));
        }

        List<Question> multiAnswerQuestions = questions.stream()
                .filter(question -> question.getQuestionType().equals(QuestionType.MULTI_ANSWER))
                .map(question -> ((MultiAnswerQuestion) question).getQuestions())
                .flatMap(List::stream)
                .collect(Collectors.toList());

        if (multiAnswerQuestions.size() > 0) {
            HashMap<ObjectId, A> tmp = getSubModuleAllQuestions(multiAnswerQuestions);
            for (ObjectId id : tmp.keySet())
                allQuestions.put(id, tmp.get(id));
        }

        return allQuestions;
    }

    public void setPatientForm(
            ObjectId userId, ObjectId areaId,
            ObjectId moduleId, ObjectId subModuleId,
            ObjectId patientId, List<PatientFormData> formData,
            MultipartFile[] files, boolean isPrivilegeAccess
    ) {
        var dentalLock = DentalDefinitionLookup.isScreening(moduleRepository, moduleId, subModuleId) ? DentalPatientLock.get(areaId, patientId) : null;
        if (dentalLock != null) dentalLock.lock();
        try {

        if (files != null) {
            for (MultipartFile file : files) {
                if (file.getSize() > ONE_MB * 5)
                    throw new RuntimeException("حداکثر حجم مجاز 5MB می باشد");
                try {
                    String fileType = (String) FileUtils.getFileType(Objects.requireNonNull(file.getOriginalFilename())).getKey();
                    if (!fileType.equalsIgnoreCase("pdf") &&
                            !fileType.equalsIgnoreCase("image")
                    )
                        throw new RuntimeException("شما تنها مجاز به آپلود فایل های تصویری و PDF می باشد");
                } catch (Exception x) {
                    throw new RuntimeException(x.getMessage());
                }
            }
        }

        Module module = moduleRepository.findById(moduleId).orElseThrow(InvalidIdException::new);
        SubModule wantedSubModule = module.getSubModules().stream().filter(subModule -> subModule.getId().equals(subModuleId)).findFirst().orElseThrow(InvalidIdException::new);

        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
                areaId, userId, moduleId
        ).orElseThrow(NotAccessException::new);

        Area area = AreaUtils.findStartedArea(trip, areaId, isPrivilegeAccess);
        AreaUtils.findModule(
                area, moduleId,
                userId.equals(area.getOwnerId()) || isPrivilegeAccess ? null : userId
        );

        PatientsInArea patientInArea =
                patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId).orElseThrow(InvalidIdException::new);

        Optional<PatientReferral> optionalPatientReferral =
                patientInArea.getReferrals().stream()
                        .filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                        .reduce((first, second) -> second);

        if (optionalPatientReferral.isEmpty())
            throw new RuntimeException("بیمار مدنظر در ماژول مدنظر پذیرش نشده است");

        Map<ObjectId, List<PatientAnswer>> fileCandidates = new HashMap<>();
        if (optionalPatientReferral.get().getForms() != null) {
            optionalPatientReferral.get().getForms().stream()
                .filter(form -> subModuleId.equals(form.getSubModuleId()))
                .findFirst().ifPresent(form -> {
                    if (form.getAnswers() != null) for (PatientAnswer answer : form.getAnswers())
                        if (answer != null && answer.getQuestionId() != null)
                            fileCandidates.computeIfAbsent(answer.getQuestionId(), key -> new ArrayList<>()).add(answer);
                });
        }
        Map<PatientFormData, PatientAnswer> previousFiles = new IdentityHashMap<>();
        for (PatientFormData data : formData) if (data.isRetainExistingFile()) {
            List<PatientAnswer> candidates = fileCandidates.getOrDefault(data.getQuestionId(), Collections.emptyList());
            String token = data.getExistingFileToken();
            PatientAnswer previous = token == null || token.isEmpty()
                ? (candidates.size() == 1 ? candidates.get(0) : null)
                : candidates.stream().filter(answer -> token.equals(answer.getExistingFileToken())).findFirst().orElse(null);
            if (previous == null) throw new RuntimeException("پیوست قبلی یافت نشد یا تغییر کرده است؛ فرم را تازه‌سازی کنید");
            previousFiles.put(data, previous);
        }

        List<ObjectId> mandatoryQuestionIds = getMandatoryQuestionIds(wantedSubModule.getQuestions());
        HashMap<ObjectId, A> allQuestions = getSubModuleAllQuestions(wantedSubModule.getQuestions());

        if (formData.stream()
                .map(PatientFormData::getQuestionId)
                .anyMatch(objectId -> !allQuestions.containsKey(objectId))
        )
            throw new RuntimeException("آی دی سوالات حاوی مقداری است که نامعتبر می باشد");

        if (mandatoryQuestionIds.stream().anyMatch(questionId -> {
            A a = allQuestions.get(questionId);
            Optional<PatientFormData> tmp = formData.stream()
                    .filter(data -> data.getQuestionId().equals(questionId) &&
                            (
                                    (!a.getAnswerType().equals(AnswerType.UPLOAD) &&
                                            data.getAnswer() != null &&
                                            !data.getAnswer().toString().isEmpty()
                                    ) || (a.getAnswerType().equals(AnswerType.UPLOAD) &&
                                            ((data.getFileIndex() != null && data.getFileIndex() >= 0)
                                                || (data.isRetainExistingFile() && previousFiles.containsKey(data)
                                                    && previousFiles.get(data).getUploadedFile() != null)))
                            )
                    ).findFirst();
            return tmp.isEmpty();
        }))
            throw new RuntimeException("لطفا به تمامی سوالات اجباری پاسخ دهید");

        List<PatientAnswer> patientAnswers = new ArrayList<>();
        HashMap<ObjectId, Integer> marks = null;
        List<Integer> seenFileIndices = new ArrayList<>();

        for (PatientFormData data : formData) {
            A a = allQuestions.get(data.getQuestionId());

            if (data.getFileIndex() != null && data.getFileIndex() != -1) {
                if (!a.getCanUploadFile() && !a.getAnswerType().equals(AnswerType.UPLOAD))
                    throw new RuntimeException("برای سوال " + data.getQuestionId() + " نمی توان فایلی آپلود کرد");

                if (files == null || files.length <= data.getFileIndex() || data.getFileIndex() < 0)
                    throw new RuntimeException("فایل سوال " + data.getQuestionId() + " آپلود نشده است");

                if (seenFileIndices.contains(data.getFileIndex()))
                    throw new RuntimeException("فایل شماره " + data.getFileIndex() + " دوبار استفاده شده است");

                seenFileIndices.add(data.getFileIndex());
            }

            if (data.getAnswer() == null || data.getAnswer().toString().isEmpty())
                continue;

            if (a.getQuestionType().equals(QuestionType.TABLE)) {
                String[] splited = data.getAnswer().toString().split("__", -1);
                if (splited.length != a.getCols() * a.getRows())
                    throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " معتبر نیست");

                for (String split : splited) {
                    if (a.getAnswerType().equals(AnswerType.NUMBER) &&
                            !Utility.isNumeric(split)
                    )
                        throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " باید عدد باشد");

                    if (a.getAnswerType().equals(AnswerType.DOUBLE)) {
                        try {
                            Double.parseDouble(split);
                        } catch (Exception x) {
                            throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " باید عدد اعشاری باشد");
                        }
                    }
                }

            } else {
                switch (a.getAnswerType()) {
                    case NUMBER:
                        if (!(data.getAnswer() instanceof Number) && !Utility.isNumeric(data.getAnswer().toString()))
                            throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " باید عدد باشد");
                        break;
                    case TICK:
                        List<String> options = a.getOptions()
                                .stream().map(Object::toString).collect(Collectors.toList());

                        if (!options.contains(data.getAnswer().toString()))
                            throw new RuntimeException("گزینه انتخاب شده برای سوال " + data.getQuestionId().toString() + " معتبر نمی باشد");

                        if (a.getQuestionType().equals(QuestionType.CHECK_LIST) &&
                                a.getMarks() != null && a.getMarks().containsKey(data.getAnswer().toString())
                        ) {

                            if (marks == null)
                                marks = new HashMap<>();

                            if (marks.containsKey(a.getParentId()))
                                marks.put(a.getParentId(), marks.get(a.getParentId()) + a.getMarks().get(data.getAnswer().toString()));
                            else
                                marks.put(a.getParentId(), a.getMarks().get(data.getAnswer().toString()));
                        }
                        break;
                    case TEXT:
                        if (data.getAnswer().toString().length() > 100)
                            throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " باید حداکثر 100 کاراکتر باشد");
                        break;
                    case LONG_TEXT:
                        if (data.getAnswer().toString().length() > 1000)
                            throw new RuntimeException("پاسخ به سوال " + data.getQuestionId().toString() + " باید حداکثر 1000 کاراکتر باشد");
                        break;
                }
            }
        }

        Map<Integer, String> filenames = new HashMap<>();
        for (PatientFormData data : formData) {
            if (data.getFileIndex() != null && data.getFileIndex() != -1) {
                String filename = uploadFile(appMode, files[data.getFileIndex()], UPLOAD_FOLDER);
                if (filename == null) {
                    for (String file : filenames.values())
                        removeFile(appMode, file, UPLOAD_FOLDER);
                    throw new RuntimeException("خطای ناشناخته هنگام بارگداری فایل");
                }
                filenames.put(data.getFileIndex(), filename);
            }
        }

        for (PatientFormData data : formData) {
            A a = allQuestions.get(data.getQuestionId());

            if (
                    (
                            !a.getAnswerType().equals(AnswerType.UPLOAD) && (
                                    data.getAnswer() == null || data.getAnswer().toString().isEmpty()
                            )
                    ) ||
                            (
                                    a.getAnswerType().equals(AnswerType.UPLOAD) &&
                                            (data.getFileIndex() == null || data.getFileIndex() == -1)
                                                && !(data.isRetainExistingFile()
                                                    && previousFiles.containsKey(data)
                                                    && previousFiles.get(data).getUploadedFile() != null)
                            )
            )
                continue;

            PatientAnswer patientAnswer = PatientAnswer
                    .builder()
                    .questionId(data.getQuestionId())
                    .build();

            if (a.getAnswerType().equals(AnswerType.UPLOAD)) {
                patientAnswer.setUploadedFile(filenames.get(data.getFileIndex()));
                if (patientAnswer.getUploadedFile() == null && data.isRetainExistingFile())
                    patientAnswer.setUploadedFile(previousFiles.get(data).getUploadedFile());
            }
            else
                patientAnswer.setAnswer(data.getAnswer());

            if (a.getCanWriteDesc() && data.getDesc() != null &&
                    !data.getDesc().isEmpty())
                patientAnswer.setDesc(data.getDesc());

            if (a.getCanWriteReason() && data.getReason() != null &&
                    !data.getReason().isEmpty())
                patientAnswer.setReason(data.getReason());

            if (a.getCanWriteReport() && data.getReport() != null &&
                    !data.getReport().isEmpty())
                patientAnswer.setReport(data.getReport());

            if (a.getCanWriteTime() && data.getTime() != null &&
                    !data.getTime().isEmpty())
                patientAnswer.setTime(data.getTime());

            if (a.getCanWriteSampleInfoDesc() && data.getSampleInfoDesc() != null &&
                    !data.getSampleInfoDesc().isEmpty())
                patientAnswer.setSampleInfoDesc(data.getSampleInfoDesc());

            if (a.getCanUploadFile() && data.getFileIndex() != null &&
                    data.getFileIndex() != -1 && filenames.containsKey(data.getFileIndex())
            )
                patientAnswer.setAdditionalUploadedFile(filenames.get(data.getFileIndex()));
            else if (a.getCanUploadFile() && data.isRetainExistingFile()
                    && previousFiles.containsKey(data))
                patientAnswer.setAdditionalUploadedFile(previousFiles.get(data).getAdditionalUploadedFile());

            patientAnswers.add(patientAnswer);
        }

        if (DentalDefinitionLookup.isScreening(moduleRepository, moduleId, subModuleId)) {
            String requested = patientAnswers.stream().filter(a -> DentalDefinitionLookup.isDentition(moduleRepository, moduleId, subModuleId, a.getQuestionId())).map(a -> String.valueOf(a.getAnswer())).findFirst().orElseGet(() -> patientRepository.findById(patientId).map(p -> p.getAgeType() == null ? "ADULT" : p.getAgeType().name()).orElse("ADULT"));
            if (requested != null) {
                for (var record : dentalMongo.find(org.springframework.data.mongodb.core.query.Query.query(org.springframework.data.mongodb.core.query.Criteria.where("registrationId").is(patientInArea.getId().toString())), four.group.jahadi.Models.Dental.DentalRecord.class)) {
                    if ((!record.getActions().isEmpty() || !record.getImages().isEmpty()) && !requested.equals(record.getDentition())) throw new RuntimeException("پس از ثبت اقدام یا تصویر امکان تغییر دندان‌بندی نیست");
                }
            }
        }
        PatientReferral wantedReferral = optionalPatientReferral.get();
        PatientForm newPatientForm = (PatientForm) PatientForm
                .builder()
                .subModuleId(subModuleId)
                .answers(patientAnswers)
                .doctorId(userId)
                .build().createId();

        if (marks != null)
            newPatientForm.setMark(marks);

        List<PatientForm> patientForms = wantedReferral.getForms();
        if (patientForms == null)
            patientForms = new ArrayList<>();

        Optional<PatientForm> existPatientForm =
                patientForms.stream().filter(patientForm -> patientForm.getSubModuleId().equals(subModuleId)).findFirst();

        if (existPatientForm.isPresent()) {
            existPatientForm.get().setAnswers(patientAnswers);
            if (marks != null)
                existPatientForm.get().setMark(marks);
        } else
            patientForms.add(newPatientForm);

        wantedReferral.setForms(patientForms);
        patientsInAreaRepository.save(patientInArea);
        } finally { if (dentalLock != null) dentalLock.unlock(); }
    }

    public ResponseEntity<List<PatientAnswer>> getPatientForm(
            ObjectId userId, ObjectId areaId,
            ObjectId moduleId, ObjectId subModuleId,
            ObjectId patientId
    ) {
        PatientsInArea patientInArea = patientsInAreaRepository.findByAreaIdAndPatientId(
                areaId, patientId
        ).orElseThrow(InvalidIdException::new);

        Module wantedModule = moduleRepository.findById(moduleId).orElseThrow(RuntimeException::new);
        SubModule wantedSubModule = wantedModule.getSubModules().stream().filter(subModule -> subModule.getId().equals(subModuleId))
                .findFirst().orElseThrow(RuntimeException::new);

        ObjectId wantedModuleId = moduleId;
        ObjectId wantedSubModuleId = subModuleId;

        if (wantedSubModule.getReadOnlyModuleId() != null &&
                wantedSubModule.getReadOnlySubModuleId() != null
        ) {
            wantedModuleId = wantedSubModule.getReadOnlyModuleId();
            wantedSubModuleId = wantedSubModule.getReadOnlySubModuleId();
        }

        ObjectId finalWantedModuleId = wantedModuleId;
        Optional<PatientReferral> optionalPatientReferral =
                patientInArea.getReferrals().stream()
                        .filter(patientReferral -> patientReferral.getModuleId().equals(finalWantedModuleId))
                        .reduce((first, second) -> second);

        if (optionalPatientReferral.isEmpty() ||
                optionalPatientReferral.get().getForms() == null
        )
            throw new RuntimeException("فرمی برای این ماژول ثبت نشده است");

        Trip trip = tripRepository.findByAreaIdAndResponsibleIdAndModuleId(
                areaId, userId, moduleId
        ).orElseThrow(NotAccessException::new);

        Area area = AreaUtils.findStartedArea(trip, areaId, false);
        AreaUtils.findModule(
                area, moduleId,
                null
//              todo: userId.equals(area.getOwnerId()) ? null : userId
        );

        ObjectId finalWantedSubModuleId = wantedSubModuleId;
        PatientForm wantedPatientForm =
                optionalPatientReferral.get()
                        .getForms().stream()
                        .filter(patientForm -> patientForm.getSubModuleId().equals(finalWantedSubModuleId))
                        .reduce((first, second) -> second)
                        .stream().findFirst()
                        .orElseThrow(() -> new RuntimeException("فرمی برای این ماژول ثبت نشده است"));

        List<PatientAnswer> finalAnswers = new ArrayList<>();
        Optional<Question> multiAnswerQuestion = wantedSubModule
                .getQuestions()
                .stream()
                .filter(question -> question.getQuestionType().equals(QuestionType.MULTI_ANSWER)).findFirst();

        if(multiAnswerQuestion.isPresent()) {
            List<ObjectId> qIds = ((MultiAnswerQuestion)multiAnswerQuestion.get())
                    .getQuestions()
                    .stream()
                    .map(Question::getId)
                    .collect(Collectors.toList());

            List<PatientAnswer> thisQuestionAnswers = wantedPatientForm.getAnswers().stream()
                    .filter(patientAnswer -> qIds.contains(patientAnswer.getQuestionId()))
                    .collect(Collectors.toList());

            finalAnswers.addAll(
                    wantedPatientForm.getAnswers()
                            .stream()
                            .filter(patientAnswer -> !qIds.contains(patientAnswer.getQuestionId()))
                            .collect(Collectors.toList())
            );

            HashMap<ObjectId, Integer> qCounters = new HashMap<>();
            List<List<PatientAnswer>> structuredAnswers = new ArrayList<>();
            for(PatientAnswer patientAnswer : thisQuestionAnswers) {
                int index = -1;
                List<PatientAnswer> tmp;

                if(qCounters.containsKey(patientAnswer.getQuestionId())) {
                    index = qCounters.get(patientAnswer.getQuestionId());
                }

                index++;
                qCounters.put(patientAnswer.getQuestionId(), index);
                if(index < structuredAnswers.size()) {
                    tmp = structuredAnswers.get(index);
                }
                else {
                    tmp = new ArrayList<>();
                }
                tmp.add(patientAnswer);

                if(index >= structuredAnswers.size()) {
                    structuredAnswers.add(tmp);
                }
            }

            finalAnswers.add(
                    PatientAnswer
                            .builder()
                            .questionId(multiAnswerQuestion.get().getId())
                            .answer(structuredAnswers)
                            .build()
            );
        }
        else {
            finalAnswers.addAll(wantedPatientForm.getAnswers());
        }

        if (wantedPatientForm.getMark() != null)
            for (ObjectId key : wantedPatientForm.getMark().keySet())
                finalAnswers.add(
                        PatientAnswer
                                .builder()
                                .questionId(key)
                                .answer("__mark__" + wantedPatientForm.getMark().get(key))
                                .build()
                );

        return new ResponseEntity<>(
                finalAnswers,
                HttpStatus.OK
        );
    }

    public void removePatientFromArea(ObjectId userId, ObjectId areaId, ObjectId patientId) {
        Trip trip = tripRepository.findActiveByAreaIdAndDispatcherId(areaId, userId, Utility.getCurrLocalDateTime())
                .orElseThrow(NotAccessException::new);

        findStartedArea(trip, areaId, false);
        patientRepository.findById(patientId)
                .orElseThrow(InvalidIdException::new);

        patientsInAreaRepository.deleteByAreaIdAndPatientId(areaId, patientId);
    }

    public void patientReport(
            ObjectId patientId, ObjectId areaId,
            HttpServletResponse response
    ) {
        patientReport(patientId, areaId, response, null);
    }

    public void patientReport(ObjectId patientId, ObjectId areaId, HttpServletResponse response, TokenInfo caller) {
        Patient patient = patientRepository.findById(patientId).orElseThrow(InvalidIdException::new);
        List<PatientsInArea> patientForms = null;
        if (areaId != null) {
            Optional<PatientsInArea> form = patientsInAreaRepository.findByAreaIdAndPatientId(areaId, patientId);
            if (form.isPresent())
                patientForms = Collections.singletonList(form.get());
        } else patientForms = patientsInAreaRepository.findByPatientId(patientId);

        if (patientForms == null)
            return;

        HashMap<ObjectId, HashMap<ObjectId, List<PatientForm>>> forms = new HashMap<>();
        HashMap<ObjectId, HashMap<ObjectId, Boolean>> referralsInfoPerModuleId = new HashMap<>();

        patientForms.forEach(patientForm -> {
            patientForm.getReferrals().forEach(patientReferral -> {
                if (!forms.containsKey(patientReferral.getModuleId())) {
                    forms.put(
                            patientReferral.getModuleId(),
                            new HashMap<>() {{
                                put(
                                        patientReferral.getId(),
                                        patientReferral.getForms()
                                );
                            }}
                    );
                    referralsInfoPerModuleId.put(
                            patientReferral.getModuleId(),
                            new HashMap<>() {{
                                put(
                                        patientReferral.getId(),
                                        patientReferral.isRecepted()
                                );
                            }}
                    );
                } else {
                    forms.get(patientReferral.getModuleId()).put(patientReferral.getId(), patientReferral.getForms());
                    referralsInfoPerModuleId.get(patientReferral.getModuleId())
                            .put(patientReferral.getId(), patientReferral.isRecepted());
                }
            });
        });

        List<Module> modules = moduleRepository.findAllById(new ArrayList<>(forms.keySet()));
        List<String> modulesName = modules.stream()
                .map(module -> module.getName().replace("/", " "))
                .collect(Collectors.toList());

        Workbook workbook = excelService.createExcel(modulesName);
        AtomicBoolean a = new AtomicBoolean(false);
        for (int i = 0; i < modules.size(); i++) {
            if ("DENTAL".equals(modules.get(i).getKind())) {
                for (var registration : patientForms) {
                    if (!reportServiceInArea.mayExportDental(caller, registration.getAreaId(), modules.get(i).getId())) continue;
                    var joined = PatientJoinArea.builder().id(registration.getId()).patientInfo(patient).referrals(registration.getReferrals()).build();
                    reportServiceInArea.dentalReport(registration.getAreaId(), modules.get(i), workbook.getSheetAt(i), Collections.singletonList(joined));
                }
                continue;
            }
            reportServiceInArea.getPatientReport(
                    patient, modules.get(i), workbook.getSheetAt(i),
                    forms.get(modules.get(i).getId()),
                    referralsInfoPerModuleId.get(modules.get(i).getId())
            );
        }
        prepareHttpServletResponse(response, workbook, "patientReport");
    }
}
