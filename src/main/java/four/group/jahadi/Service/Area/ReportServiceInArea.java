package four.group.jahadi.Service.Area;

import four.group.jahadi.DTO.Area.PatientDrugJoinDto;
import four.group.jahadi.Enums.AgeType;
import four.group.jahadi.Enums.Module.DeliveryStatus;
import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Exception.InvalidIdException;
import four.group.jahadi.Exception.NotAccessException;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Question.CheckListGroupQuestion;
import four.group.jahadi.Models.Question.GroupQuestion;
import four.group.jahadi.Models.Question.Question;
import four.group.jahadi.Models.Question.TableQuestion;
import four.group.jahadi.Repository.Area.PatientsDrugRepository;
import four.group.jahadi.Repository.Area.PatientsInAreaRepository;
import four.group.jahadi.Repository.ModuleRepository;
import four.group.jahadi.Repository.PatientRepository;
import four.group.jahadi.Repository.TripRepository;
import four.group.jahadi.Repository.UserRepository;
import four.group.jahadi.Service.ExcelService;
import four.group.jahadi.Service.GroupReportService;
import four.group.jahadi.Utility.Utility;
import lombok.RequiredArgsConstructor;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static four.group.jahadi.Service.Area.AreaUtils.findArea;
import static four.group.jahadi.Service.Area.ReportUtil.prepareHttpServletResponse;
import static four.group.jahadi.Service.ExcelService.commonPatuientExcelTitles;
import static four.group.jahadi.Service.ExcelService.isMergedCell;

@Service
@RequiredArgsConstructor
public class ReportServiceInArea {

    private final TripRepository tripRepository;
    private final ModuleRepository moduleRepository;
    private final UserRepository userRepository;
    private final PatientsInAreaRepository patientsInAreaRepository;
    private final PatientsDrugRepository patientsDrugRepository;
    private final ExcelService excelService;
    private final PatientRepository patientRepository;
    private final GroupReportService groupReportService;
    @org.springframework.beans.factory.annotation.Autowired
    private DentalExcelWriter dentalExcelWriter;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.data.mongodb.core.MongoTemplate dentalMongo;

    public boolean mayExportDental(TokenInfo caller, ObjectId areaId, ObjectId moduleId) {
        if (caller == null) return false;
        if (caller.getAccesses().contains(four.group.jahadi.Enums.Access.ADMIN)) return true;
        if (caller.getAccesses().contains(four.group.jahadi.Enums.Access.GROUP) && caller.getGroupId()!=null
            && tripRepository.findByGroupIdAndAreaId(caller.getGroupId(),areaId).isPresent()) return true;
        var trip=tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new);
        var area=findArea(trip,areaId);
        return Objects.equals(area.getOwnerId(),caller.getUserId()) || area.getModules().stream().anyMatch(m -> moduleId.equals(m.getModuleId()) && m.getMembers()!=null && m.getMembers().contains(caller.getUserId()));
    }

    public void dentalReport(ObjectId areaId, Module module, Sheet summary, List<PatientJoinArea> patients) {
        Sheet details = summary.getWorkbook().getSheetAt(summary.getWorkbook().getNumberOfSheets()-1);
        if (summary.getPhysicalNumberOfRows() == 0) {
            details = dentalExcelWriter.actionsSheet(summary.getWorkbook());
            dentalExcelWriter.headers(summary, details);
        }
        final Sheet actions = details;
        var records = dentalMongo.find(org.springframework.data.mongodb.core.query.Query.query(
            org.springframework.data.mongodb.core.query.Criteria.where("areaId").is(areaId.toString()).and("moduleId").is(module.getId().toString())),
            four.group.jahadi.Models.Dental.DentalRecord.class);
        Map<String, four.group.jahadi.Models.Dental.DentalRecord> byRegistration = new HashMap<>();
        records.forEach(record -> byRegistration.put(record.getRegistrationId(), record));
        var trip = tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new);
        var area = findArea(trip, areaId);
        var drugs = patientsDrugRepository.findByFiltersJoinWithDrug(areaId, module.getId());
        for (var registration : patients) {
            var relevant = registration.getReferrals() == null ? Collections.<PatientReferral>emptyList() : registration.getReferrals().stream()
                .filter(ref -> module.getId().equals(ref.getModuleId())).collect(Collectors.toList());
            if (relevant.isEmpty() && !byRegistration.containsKey(registration.getId().toString())) continue;
            var scoped = PatientJoinArea.builder().id(registration.getId()).patientInfo(registration.getPatientInfo()).referrals(relevant).build();
            List<String> prescriptions = new ArrayList<>();
            if (drugs != null) for (var drug : drugs) if (registration.getPatientInfo() != null && registration.getPatientInfo().getId().equals(drug.getPatientId()))
                prescriptions.add((prescriptions.size()+1)+") "+(drug.getDrugInfo()==null?"":drug.getDrugInfo().getName())+"؛ دوز: "+(drug.getDrugInfo()==null?"":drug.getDrugInfo().getDose())+"؛ تجویز: "+drug.getSuggestCount()+"؛ تحویل: "+drug.getGiveCount()+"؛ "+Objects.toString(drug.getDescription(),""));
            List<String> referrals = new ArrayList<>();
            if (module.getSubModules() != null) for (var sub : module.getSubModules()) if (sub.getName()!=null && sub.getName().contains("ارجاع به مراکز درمانی"))
                for (var ref : relevant) if (ref.getForms()!=null) for (var form : ref.getForms()) if (sub.getId().equals(form.getSubModuleId()) && form.getAnswers()!=null) {
                    List<String> parts = new ArrayList<>();
                    for (var answer : form.getAnswers()) if (answer.getAnswer()!=null) parts.add((sub.getQuestions()==null ? "" : sub.getQuestions().stream().filter(q -> Objects.equals(q.getId(),answer.getQuestionId())).map(q -> q instanceof four.group.jahadi.Models.Question.SimpleQuestion ? ((four.group.jahadi.Models.Question.SimpleQuestion)q).getQuestion()+": " : "").findFirst().orElse(""))+answer.getAnswer().toString());
                    referrals.add((referrals.size()+1)+") "+String.join("؛ ",parts));
                }
            dentalExcelWriter.append(summary, actions, scoped, byRegistration.get(registration.getId().toString()), trip.getName(), area.getName(), String.join("\n",prescriptions), String.join("\n",referrals));
        }
    }


    public void getPatientReport(
            Patient patient, Module module, Sheet sheet,
            HashMap<ObjectId, List<PatientForm>> patientForms,
            HashMap<ObjectId, Boolean> referralsInfo
    ) {
        HashMap<ObjectId, List<Question>> subModulesQuestions = new HashMap<>();
        AtomicInteger incRowStep = new AtomicInteger(1);

        module.getSubModules()
                .forEach(subModule -> {
                    subModulesQuestions.put(subModule.getId(), new ArrayList<>());
                    subModule
                            .getQuestions()
                            .forEach(question -> {
                                if (question.getQuestionType().equals(QuestionType.TABLE))
                                    return;
                                if (question.getQuestionType().equals(QuestionType.GROUP)) {
                                    ((GroupQuestion) question).getQuestions()
                                            .stream().filter(question1 -> !question1.getQuestionType().equals(QuestionType.TABLE))
                                            .forEach(question1 -> {
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                if (question.getQuestionType().equals(QuestionType.CHECK_LIST) &&
                                        question instanceof CheckListGroupQuestion
                                ) {
                                    CheckListGroupQuestion q = (CheckListGroupQuestion) question;
                                    q.getQuestions()
                                            .forEach(question1 -> {
                                                question1.setOptions(q.getOptions());
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                subModulesQuestions.get(subModule.getId()).add(question);
                            });
                    subModule
                            .getQuestions()
                            .forEach(question -> {
                                if (!question.getQuestionType().equals(QuestionType.TABLE) &&
                                        !question.getQuestionType().equals(QuestionType.GROUP)
                                )
                                    return;
                                if (question.getQuestionType().equals(QuestionType.GROUP)) {
                                    ((GroupQuestion) question).getQuestions()
                                            .stream().filter(question1 -> question1.getQuestionType().equals(QuestionType.TABLE))
                                            .forEach(question1 -> {
                                                if (((TableQuestion) question1).getFirstColumn() != null)
                                                    incRowStep.set(Math.max(((TableQuestion) question1).getFirstColumn().size(), incRowStep.get()));
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                subModulesQuestions.get(subModule.getId()).add(question);
                            });
                });

        List<ObjectId> subModuleIds = module.getSubModules()
                .stream()
                .map(SubModule::getId)
                .collect(Collectors.toList());

        excelService.writeExcelHeader(sheet, commonPatuientExcelTitles);

        Workbook wb = sheet.getWorkbook();
        CellStyle parentCellStyle = wb.createCellStyle();
        parentCellStyle.setAlignment(HorizontalAlignment.CENTER);
        Font font = wb.createFont();
        font.setFontHeight((short) 300);
        font.setColor(HSSFColor.HSSFColorPredefined.BLACK.getIndex());
        font.setBold(true);
        parentCellStyle.setFont(font);

        int startIdx = 9;
        int maxRowIdx = 1;
        HashMap<ObjectId, HashMap<ObjectId, Integer>> questionsColIdx = new HashMap<>();
        HashMap<ObjectId, Integer> startIndicesHistory = new HashMap<>();
        for (int z = 0; z < module.getSubModules().size(); z++) {
            SubModule subModule = module.getSubModules().get(z);
            startIndicesHistory.put(subModule.getId(), startIdx);
            questionsColIdx.put(subModule.getId(), new HashMap<>());

            short[] output = excelService.writeSubModuleFirstHeader(
                    sheet, parentCellStyle, subModule, startIdx, maxRowIdx,
                    questionsColIdx.get(subModule.getId())
            );
            maxRowIdx = output[0];
            short lastCellNum = output[1];
            for (int i = startIdx; i < lastCellNum; i++) {
                CellRangeAddress mergedCell = isMergedCell(1, i, sheet);
                if (mergedCell == null)
                    sheet.setColumnWidth(i, 18 * 255);
                else
                    mergedCell.forEach(cellAddress -> sheet.setColumnWidth(cellAddress.getColumn(), 18 * 255));
            }
            startIdx = lastCellNum;
        }

        if (maxRowIdx > 1) {
            for (int i = 2; i <= maxRowIdx; i++)
                sheet.createRow(i);
            for (int i = 9; i < sheet.getRow(1).getLastCellNum(); i++) {
                CellRangeAddress mergedCell = isMergedCell(1, i, sheet);
                if (mergedCell == null) {
                    sheet.addMergedRegion(
                            new CellRangeAddress(
                                    1, maxRowIdx,
                                    i, i
                            )
                    );
                }
            }
        }

        for (int i = 0; i < 9; i++) {
            sheet.addMergedRegion(
                    new CellRangeAddress(
                            0, maxRowIdx, i, i
                    )
            );
        }
        for (int z = 0; z < module.getSubModules().size(); z++) {
            SubModule subModule = module.getSubModules().get(z);
            excelService.writeSubModuleSecondHeader(
                    sheet, subModule, startIndicesHistory.get(subModule.getId())
            );
        }

        if (patientForms == null) return;
        Set<ObjectId> doctorIds = new HashSet<>();
        if (patientForms != null) {
            for (ObjectId oId : patientForms.keySet()) {
                if (patientForms.get(oId) == null)
                    continue;
                patientForms.get(oId).forEach(patientForm -> {
                    if (patientForm != null)
                        doctorIds.add(patientForm.getDoctorId());
                });
            }
        }

        CellStyle multiAnswerStyle = ReportUtil.createMultiAnswerCellStyle(wb);
        subModuleIds.forEach(subModuleId -> {
            for (ObjectId referId : patientForms.keySet()) {
                ReportUtil.addPatientRowForSpecificSubModule(
                        startIndicesHistory.get(subModuleId),
                        patient,
                        patientForms.get(referId),
                        referralsInfo.get(referId),
                        sheet,
                        new HashMap<>(),
                        userRepository.findJustNameByIdsIn(new ArrayList<>(doctorIds)),
                        incRowStep.get(),
                        referId,
                        subModuleId,
                        subModulesQuestions.get(subModuleId),
                        questionsColIdx.get(subModuleId),
                        multiAnswerStyle
                );
            }
        });
    }

    public void getModuleReport(
            ObjectId areaId, Module module,
            Sheet sheet, List<PatientJoinArea> patientsJoinArea,
            List<User> doctors
    ) {
        if ("DENTAL".equals(module.getKind())) { dentalReport(areaId, module, sheet, patientsJoinArea); return; }
        ObjectId moduleId = module.getId();
        HashMap<ObjectId, List<Question>> subModulesQuestions = new HashMap<>();
        AtomicInteger incRowStep = new AtomicInteger(1);

        module.getSubModules()
                .forEach(subModule -> {
                    subModulesQuestions.put(subModule.getId(), new ArrayList<>());
                    subModule
                            .getQuestions()
                            .forEach(question -> {
                                if (question.getQuestionType().equals(QuestionType.TABLE))
                                    return;
                                if (question.getQuestionType().equals(QuestionType.GROUP)) {
                                    ((GroupQuestion) question).getQuestions()
                                            .stream().filter(question1 -> !question1.getQuestionType().equals(QuestionType.TABLE))
                                            .forEach(question1 -> {
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                if (question.getQuestionType().equals(QuestionType.CHECK_LIST) &&
                                        question instanceof CheckListGroupQuestion
                                ) {
                                    CheckListGroupQuestion q = (CheckListGroupQuestion) question;
                                    q.getQuestions()
                                            .forEach(question1 -> {
                                                question1.setOptions(q.getOptions());
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                subModulesQuestions.get(subModule.getId()).add(question);
                            });
                    subModule
                            .getQuestions()
                            .forEach(question -> {
                                if (!question.getQuestionType().equals(QuestionType.TABLE) &&
                                        !question.getQuestionType().equals(QuestionType.GROUP)
                                )
                                    return;
                                if (question.getQuestionType().equals(QuestionType.GROUP)) {
                                    ((GroupQuestion) question).getQuestions()
                                            .stream().filter(question1 -> question1.getQuestionType().equals(QuestionType.TABLE))
                                            .forEach(question1 -> {
                                                if (((TableQuestion) question1).getFirstColumn() != null)
                                                    incRowStep.set(Math.max(((TableQuestion) question1).getFirstColumn().size(), incRowStep.get()));
                                                subModulesQuestions.get(subModule.getId()).add(question1);
                                            });
                                    return;
                                }
                                subModulesQuestions.get(subModule.getId()).add(question);
                            });
                });

        List<ObjectId> subModuleIds = module.getSubModules().stream().map(SubModule::getId)
                .collect(Collectors.toList());

        excelService.writeExcelHeader(sheet, commonPatuientExcelTitles);
        Row row = sheet.getRow(0);
        Workbook wb = row.getSheet().getWorkbook();

        CellStyle parentCellStyle = wb.createCellStyle();
        parentCellStyle.setAlignment(HorizontalAlignment.CENTER);
        Font font = wb.createFont();
        font.setFontHeight((short) 300);
        font.setColor(HSSFColor.HSSFColorPredefined.BLACK.getIndex());
        font.setBold(true);
        parentCellStyle.setFont(font);

        int startIdx = 9;
        int maxRowIdx = 1;
        HashMap<ObjectId, HashMap<ObjectId, Integer>> questionsColIdx = new HashMap<>();
        HashMap<ObjectId, Integer> startIndicesHistory = new HashMap<>();
        for (int z = 0; z < module.getSubModules().size(); z++) {
            SubModule subModule = module.getSubModules().get(z);
            startIndicesHistory.put(subModule.getId(), startIdx);
            questionsColIdx.put(subModule.getId(), new HashMap<>());

            short[] output = excelService.writeSubModuleFirstHeader(
                    sheet, parentCellStyle, subModule, startIdx, maxRowIdx,
                    questionsColIdx.get(subModule.getId())
            );
            maxRowIdx = output[0];
            short lastCellNum = output[1];

            for (int i = startIdx; i < lastCellNum; i++) {
                CellRangeAddress mergedCell = isMergedCell(1, i, sheet);
                if (mergedCell == null)
                    sheet.setColumnWidth(i, 18 * 255);
                else
                    mergedCell.forEach(cellAddress -> sheet.setColumnWidth(cellAddress.getColumn(), 18 * 255));
            }
            startIdx = lastCellNum;
        }

        Row firstRow = sheet.getRow(1);
        String[] drugCols = new String[]{
                "نام دارو تجویز شده",
                "دُز دارو تجویز شده",
                "تعداد دارو تجویز شده",
                "تعداد دارو تحویل شده",
                "تحویل دهنده دارو",
                "توضیح تجویز دارو"
        };

        Row moduleHeaderRow = sheet.getRow(0);
        Cell cell1 = moduleHeaderRow.createCell(startIdx);
        cell1.setCellStyle(parentCellStyle);
        cell1.setCellValue("داروخانه");
        sheet.addMergedRegion(
                new CellRangeAddress(
                        0, 0,
                        startIdx, startIdx + drugCols.length - 1
                )
        );

        for (String drugCol : drugCols) {
            firstRow.createCell(startIdx).setCellValue(drugCol);
            sheet.setColumnWidth(startIdx++, 18 * 255);
        }

        final int expStartIndex = startIdx;
        if(module.isCanSuggestExperiment()) {
            String[] expCols = new String[]{
                    "نام خدمت / خدمات"
            };

            Cell cellTmp = moduleHeaderRow.createCell(startIdx);
            cellTmp.setCellStyle(parentCellStyle);
            cellTmp.setCellValue("فرم نسخه آزمایشگاه");
//            sheet.addMergedRegion(
//                    new CellRangeAddress(
//                            0, 0,
//                            startIdx, startIdx + expCols.length - 1
//                    )
//            );

            for (String expCol : expCols) {
                firstRow.createCell(startIdx).setCellValue(expCol);
                sheet.setColumnWidth(startIdx++, 80 * 255);
            }
        }

        if (maxRowIdx > 1) {
            for (int i = 2; i <= maxRowIdx; i++)
                sheet.createRow(i);
            for (int i = 9; i < sheet.getRow(1).getLastCellNum(); i++) {
                CellRangeAddress mergedCell = isMergedCell(1, i, sheet);
                if (mergedCell == null) {
                    sheet.addMergedRegion(
                            new CellRangeAddress(
                                    1, maxRowIdx,
                                    i, i
                            )
                    );
                }
            }
        }

        for (int i = 0; i < 9; i++) {
            sheet.addMergedRegion(
                    new CellRangeAddress(
                            0, maxRowIdx, i, i
                    )
            );
        }

        for (int z = 0; z < module.getSubModules().size(); z++) {
            SubModule subModule = module.getSubModules().get(z);
            excelService.writeSubModuleSecondHeader(
                    sheet, subModule, startIndicesHistory.get(subModule.getId())
            );
        }

        if (patientsJoinArea.isEmpty())
            return;

        HashMap<ObjectId, Row> patientsRow = new HashMap<>();
        HashMap<ObjectId, ObjectId> pp = new HashMap<>();

        CellStyle multiAnswerStyle = ReportUtil.createMultiAnswerCellStyle(wb);
        subModuleIds.forEach(subModuleId -> {
            ReportUtil.addPatientRowForSpecificSubModule(
                    startIndicesHistory.get(subModuleId),
                    patientsJoinArea,
                    sheet,
                    patientsRow,
                    doctors,
                    incRowStep.get(),
                    moduleId,
                    subModuleId,
                    subModulesQuestions.get(subModuleId),
                    questionsColIdx.get(subModuleId),
                    pp,
                    multiAnswerStyle
            );
        });

        List<PatientDrugJoinModel> drugs = patientsDrugRepository.findByFiltersJoinWithDrug(areaId, moduleId);
        patientsRow.forEach((refId, row1) -> {
            drugs
                    .stream()
                    .filter(model -> pp.containsKey(model.getPatientId()) && pp.get(model.getPatientId()).equals(refId))
                    .findFirst()
                    .ifPresent(model -> {
                        int lastCellNo = row1.getLastCellNum();
                        row1.createCell(lastCellNo++).setCellValue(model.getDrugInfo().getName());
                        row1.createCell(lastCellNo).setCellValue(model.getDrugInfo().getDose());
                        row1.createCell(++lastCellNo).setCellValue(model.getSuggestCount());
                        row1.createCell(++lastCellNo).setCellValue(model.getGiveCount() == null ? 0 : model.getGiveCount());
                        row1.createCell(++lastCellNo).setCellValue(model.getGiverInfo() == null ? "" : model.getGiverInfo());
                        row1.createCell(++lastCellNo).setCellValue(model.getDescription());
                    });
        });

        if(module.isCanSuggestExperiment()) {
            List<PatientReferral> patientReferrals = patientsJoinArea
                    .stream()
                    .map(PatientJoinArea::getReferrals)
                    .filter(Objects::nonNull)
                    .flatMap(List::stream)
                    .filter(patientReferral -> patientReferral.getExperiments() != null && patientReferral.getExperiments().size() > 0)
                    .collect(Collectors.toList());

            patientsRow.forEach((refId, row1) -> {
                patientReferrals
                        .stream()
                        .filter(patientReferral -> patientReferral.getId().equals(refId))
                        .findFirst()
                        .ifPresent(patientJoinArea -> {
                            row1.createCell(expStartIndex).setCellValue(
                                    patientJoinArea
                                            .getExperiments()
                                            .stream()
                                            .map(experiment -> experiment.getExperiment().getFaTranslate() + " ( " + "علت تجویز: " + experiment.getDescription() + " ) ")
                                            .collect(Collectors.joining(" - "))
                            );
                        });
            });
        }
    }

    public void getReceptionReport(List<PatientJoinArea> patients, Sheet sheet) {
        Row row = sheet.createRow(0);
        Workbook wb = row.getSheet().getWorkbook();
        CellStyle parentCellStyle = wb.createCellStyle();
        parentCellStyle.setAlignment(HorizontalAlignment.CENTER);
        Font font = wb.createFont();
        font.setColor(HSSFColor.HSSFColorPredefined.RED.getIndex());
        font.setBold(true);
        parentCellStyle.setFont(font);
        LocalDate curr = LocalDate.now();

        String[] headers = new String[]{
                "نام بیمار", "نام پدر", "سن", "تاریخ تولد", "جنسیت",
                "شماره همراه", "شناسه", "شغل", "شماره پرونده"
        };

        int counter = 0;
        for (String header : headers) {
            Cell c = row.createCell(counter++);
            c.setCellStyle(parentCellStyle);
            c.setCellValue(header);
        }
        counter = 1;
        for (PatientJoinArea patientsInArea : patients) {
            Patient patient = patientsInArea.getPatientInfo();
            Row row1 = sheet.createRow(counter++);
            int index = 0;

            row1.createCell(index++).setCellValue(patient.getName());
            row1.createCell(index++).setCellValue(patient.getFatherName());
            row1.createCell(index++).setCellValue(Utility.convertUTCDateToJalaliDate(patient.getBirthDate()));
            row1.createCell(index++).setCellValue(Period.between(patient.getBirthDate().toLocalDate(), curr).getYears());
            row1.createCell(index++).setCellValue(patient.getSex().getFaTranslate());
            row1.createCell(index++).setCellValue(patient.getPhone());
            row1.createCell(index++).setCellValue(patient.getIdentifier());
            row1.createCell(index++).setCellValue(patient.getJob());
            row1.createCell(index++).setCellValue(patient.getPatientNo());
        }
    }

    public void getChildTrainReport(List<PatientJoinArea> patients, Sheet sheet) {
        Row row = sheet.createRow(0);
        Workbook wb = row.getSheet().getWorkbook();
        CellStyle parentCellStyle = wb.createCellStyle();
        parentCellStyle.setAlignment(HorizontalAlignment.CENTER);
        Font font = wb.createFont();
        font.setColor(HSSFColor.HSSFColorPredefined.RED.getIndex());
        font.setBold(true);
        parentCellStyle.setFont(font);
        LocalDate curr = LocalDate.now();

        String[] headers = new String[]{
                "نام بیمار", "نام پدر", "جنسیت",
                "شماره همراه", "شناسه", "شماره پرونده",
                "قد", "وزن", "BMI", "شپش", "بسته فرهنگی",
                "شامپو"
        };

        int counter = 0;
        for (String header : headers) {
            Cell c = row.createCell(counter++);
            c.setCellStyle(parentCellStyle);
            c.setCellValue(header);
        }
        counter = 1;
        for (PatientJoinArea patientInArea : patients) {
            Patient patient = patientInArea.getPatientInfo();
            Row row1 = sheet.createRow(counter++);
            int index = 0;

            row1.createCell(index++).setCellValue(patient.getName());
            row1.createCell(index++).setCellValue(patient.getFatherName());
            row1.createCell(index++).setCellValue(patient.getSex().getFaTranslate());
            row1.createCell(index++).setCellValue(patient.getPhone());
            row1.createCell(index++).setCellValue(patient.getIdentifier());
            row1.createCell(index++).setCellValue(patient.getPatientNo());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getHeight());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getWeight());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getBMI());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getShepesh().getFaTranslate());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getRecvCulturePackage());
            row1.createCell(index++).setCellValue(patientInArea.getTrainForm().getRecvShampoo());
        }
    }

    private Area findReportArea(ObjectId userId_groupId, boolean isGroupAccess,
                                ObjectId groupId, ObjectId areaId) {
        if(userId_groupId != null && !isGroupAccess) {
            if(groupReportService.getGroupReporterUsers(groupId).contains(userId_groupId)) {
                isGroupAccess = true;
                userId_groupId = groupId;
            }
        }

        Trip wantedTrip = userId_groupId == null ?
                tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new)
                : isGroupAccess
                ? tripRepository.findByGroupIdAndAreaId(userId_groupId, areaId).orElseThrow(NotAccessException::new)
                : tripRepository.findByAreaIdAndOwnerId(areaId, userId_groupId).orElseThrow(NotAccessException::new);

        return isGroupAccess || userId_groupId == null
                ? findArea(wantedTrip, areaId)
                : findArea(wantedTrip, areaId, userId_groupId);
    }

    public void getAreaReport(
            ObjectId userId_groupId, boolean isGroupAccess,
            ObjectId groupId,
            final ObjectId areaId, final ObjectId wantedModuleId,
            HttpServletResponse response
    ) {
        getAreaReportForModules(userId_groupId, isGroupAccess, groupId, areaId,
                wantedModuleId == null ? null : Collections.singletonList(wantedModuleId), response);
    }

    public void getAreaReportForModules(ObjectId userId_groupId, boolean isGroupAccess, ObjectId groupId,
                                       ObjectId areaId, List<ObjectId> moduleIds, HttpServletResponse response) {
        Area area = findReportArea(userId_groupId, isGroupAccess, groupId, areaId);
        Set<ObjectId> selected = moduleIds == null ? Collections.emptySet() : new LinkedHashSet<>(moduleIds);
        boolean allModules = selected.isEmpty();
        Set<ObjectId> available = area.getModules().stream().map(ModuleInArea::getModuleId).collect(Collectors.toSet());
        if (!available.containsAll(selected)) throw new InvalidIdException();

        List<String> staticModules = List.of(
                "پذیرش", "آموزش کودکان"
        );

        Workbook workbook = excelService.createExcel(
                (
                        allModules
                                ? Stream.of(staticModules, area.getModules()).flatMap(Collection::stream)
                                : area.getModules().stream().filter(module -> selected.contains(module.getModuleId()))
                ).map(module -> module instanceof ModuleInArea
                        ? ((ModuleInArea) module).getModuleName().replace("/", " ")
                        : module.toString()
                ).collect(Collectors.toList())
        );

        List<PatientJoinArea> patientsInArea = patientsInAreaRepository.findPatientsByAreaId(areaId);
        if (allModules) {
            for (String staticModule : staticModules) {
                Sheet sheet = null;
                for (int j = 0; j < workbook.getNumberOfSheets(); j++) {
                    if (workbook.getSheetAt(j).getSheetName().equals(staticModule)) {
                        sheet = workbook.getSheetAt(j);
                        break;
                    }
                }
                if (sheet != null) {
                    switch (staticModule) {
                        case "پذیرش":
                            getReceptionReport(patientsInArea, sheet);
                            break;
                        case "آموزش کودکان":
                            getChildTrainReport(
                                    patientsInArea
                                            .stream()
                                            .filter(patient -> patient.getTrainForm() != null && patient.getPatientInfo().getAgeType().equals(AgeType.CHILD))
                                            .collect(Collectors.toList()),
                                    sheet
                            );
                            break;
                    }
                }
            }
        }


        Set<ObjectId> doctorIds = new HashSet<>();
        patientsInArea.forEach(patientJoinArea -> {
            if(patientJoinArea.getReferrals() == null) return;
            patientJoinArea.getReferrals().forEach(patientReferral -> {
                if (patientReferral.getForms() != null)
                    patientReferral.getForms()
                            .forEach(patientForm -> doctorIds.add(patientForm.getDoctorId()));
                if (allModules && patientReferral.getExperiments() != null)
                    patientReferral.getExperiments().stream().filter(Objects::nonNull)
                            .forEach(experiment -> doctorIds.add(experiment.getDoctorId()));
            });
        });

        doctorIds.remove(null);
        List<User> doctors = doctorIds.isEmpty() ? Collections.emptyList()
                : userRepository.findJustNameByIdsIn(new ArrayList<>(doctorIds));

        for (int z = 0; z < area.getModules().size(); z++) {
            ModuleInArea areaModule = area.getModules().get(z);
            ObjectId moduleId = areaModule.getModuleId();
            if (!allModules && !selected.contains(moduleId))
                continue;

            moduleRepository.findById(moduleId).ifPresent(module -> {
                Sheet sheet = null;
                for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                    if (workbook.getSheetAt(i).getSheetName().equals(areaModule.getModuleName().replace("/", " "))) {
                        sheet = workbook.getSheetAt(i);
                        break;
                    }
                }
                if (sheet != null)
                    getModuleReport(
                            areaId, module, sheet,
                            patientsInArea.stream()
                                    .filter(patientJoinArea -> patientJoinArea.getReferrals() != null &&
                                            patientJoinArea.getReferrals()
                                                    .stream()
                                                    .anyMatch(patientReferral -> Objects.equals(patientReferral.getModuleId(), module.getId())))
                                    .collect(Collectors.toList()),
                            doctors
                    );
            });
        }

        if (allModules)
            addLaboratoryReport(workbook, patientsInArea, area.getModules(), doctors);

        prepareHttpServletResponse(response, workbook, "moduleReport");
    }

    private void addLaboratoryReport(
            Workbook workbook, List<PatientJoinArea> patients,
            List<ModuleInArea> areaModules, List<User> doctors
    ) {
        String baseName = "درخواست‌های آزمایشگاه";
        String sheetName = baseName;
        int suffix = 2;
        while (workbook.getSheet(sheetName) != null)
            sheetName = baseName + " (" + suffix++ + ")";
        Sheet sheet = workbook.createSheet(sheetName);
        sheet.setRightToLeft(true);
        List<String> headers = List.of(
                "نام بیمار", "کدملی/اتباع بیمار", "شماره پرونده", "شماره همراه",
                "نام آزمایش", "بخش درخواست‌کننده", "پزشک درخواست‌کننده", "زمان درخواست", "علت درخواست"
        );
        excelService.writeExcelHeader(sheet, headers);
        sheet.removeRow(sheet.getRow(1));
        for (int i = 0; i < headers.size(); i++)
            sheet.setColumnWidth(i, (i == headers.size() - 1 ? 50 : 25) * 256);

        Map<ObjectId, String> doctorNames = new HashMap<>();
        doctors.forEach(doctor -> doctorNames.put(doctor.getId(), doctor.getName()));
        Map<ObjectId, String> moduleNames = new HashMap<>();
        areaModules.forEach(module -> moduleNames.put(module.getModuleId(), module.getModuleName()));
        Set<ObjectId> missingModuleIds = new HashSet<>();
        for (PatientJoinArea patient : patients) {
            if (patient.getReferrals() == null) continue;
            for (PatientReferral referral : patient.getReferrals()) {
                if (referral.getExperiments() != null && !referral.getExperiments().isEmpty()
                        && referral.getModuleId() != null && moduleNames.get(referral.getModuleId()) == null)
                    missingModuleIds.add(referral.getModuleId());
            }
        }
        if (!missingModuleIds.isEmpty())
            moduleRepository.findByIds(new ArrayList<>(missingModuleIds))
                    .forEach(module -> moduleNames.put(module.getId(), module.getName()));

        int rowIndex = 1;
        for (PatientJoinArea registration : patients) {
            if (registration.getReferrals() == null) continue;
            Patient patient = registration.getPatientInfo();
            for (PatientReferral referral : registration.getReferrals()) {
                if (referral.getExperiments() == null) continue;
                for (PatientExperiment experiment : referral.getExperiments()) {
                    if (experiment == null) continue;
                    Row row = sheet.createRow(rowIndex++);
                    String[] values = {
                            patient.getName(), patient.getIdentifier(), patient.getPatientNo(), patient.getPhone(),
                            experiment.getExperiment() == null ? null : experiment.getExperiment().getFaTranslate(),
                            moduleNames.get(referral.getModuleId()), doctorNames.get(experiment.getDoctorId()),
                            experiment.getCreatedAt() == null ? null
                                    : Utility.convertUTCDateToJalali(experiment.getCreatedAt()),
                            experiment.getDescription()
                    };
                    for (int i = 0; i < values.length; i++)
                        row.createCell(i).setCellValue(values[i] == null ? "" : values[i]);
                }
            }
        }
    }

    private final static List<String> patientDrugsReportHeaders =
            new ArrayList<>() {
                {
                    add("نام بیمار");
                    add("کدملی/اتباع بیمار");
                    add("نام دارو تجویز شده");
                    add("تعداد دارو تجویز شده");
                    add("نوع دارو تجویز شده");
                    add("دُز دارو تجویز شده");
                    add("شرکت سازنده دارو تجویز شده");
                    add("زمان مصرف دارو تجویز شده");
                    add("مقدار مصرف دارو تجویز شده");
                    add("نحوه مصرف دارو تجویز شده");
                    add("توضیحات تجویز");
                    add("دکتر تجویز کننده");
                    add("زمان تجویز");
                    add("نام دارو تحویل شده");
                    add("تعداد دارو تحویل شده");
                    add("نام تحویل دهنده");
                    add("زمان تحویل");
                    add("توضیح تحویل");
                }
            };

    private final static List<String> drugsReportHeaders =
            new ArrayList<>() {
                {
                    add("نام دارو");
                    add("تعداد کل موجود در اردو");
                    add("تعداد تجویز شده");
                    add("تعداد تحویل شده به بیمار");
                    add("تعداد باقی مانده");
                }
            };

    public void getPatientDrugReport(
            ObjectId userId_groupId, boolean isGroupAccess,
            final ObjectId areaId, ObjectId groupId, ObjectId doctorId,
            DeliveryStatus deliveryStatus, ObjectId drugId,
            LocalDateTime startAdviceAt, LocalDateTime endAdviceAt,
            LocalDateTime startGiveAt, LocalDateTime endGiveAt,
            ObjectId giverId,
            HttpServletResponse response
    ) {
        if(userId_groupId != null && !isGroupAccess) {
            if(groupReportService.getGroupReporterUsers(groupId).contains(userId_groupId)) {
                isGroupAccess = true;
                userId_groupId = groupId;
            }
        }

        Trip wantedTrip = userId_groupId == null ?
                tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new)
                : isGroupAccess
                ? tripRepository.findByGroupIdAndAreaId(userId_groupId, areaId).orElseThrow(NotAccessException::new)
                : tripRepository.findByAreaIdAndOwnerId(areaId, userId_groupId).orElseThrow(NotAccessException::new);

        if (userId_groupId != null) {
            if (isGroupAccess) findArea(wantedTrip, areaId);
            else findArea(wantedTrip, areaId, userId_groupId);
        }

        List<PatientDrugJoinDto> patientsDrugs =
                patientsDrugRepository.findByFiltersJoinWithDrugAndPatient(
                                areaId, doctorId,
                                deliveryStatus == null ? null : Objects.equals(DeliveryStatus.DELIVERED, deliveryStatus),
                                drugId,
                                startAdviceAt, endAdviceAt,
                                startGiveAt, endGiveAt,
                                giverId, 0, Integer.MAX_VALUE
                        )
                        .stream()
                        .map(PatientDrugJoinDto::mapModelToDto)
                        .collect(Collectors.toList());

        Workbook workbook = ReportUtil.createWorkbook(patientDrugsReportHeaders);

        AtomicInteger counter = new AtomicInteger(1);
        Sheet sheet = workbook.getSheetAt(0);
        patientsDrugs.forEach(patientDrugJoinDto -> {
            Row r = sheet.createRow(counter.getAndIncrement());
            patientDrugJoinDto.fillRowExcelFromDto(r);
        });

        prepareHttpServletResponse(response, workbook, "patientDrugReport");
    }

    public void getAreaDrugReport(
            ObjectId userId_groupId,
            boolean isGroupAccess,
            final ObjectId groupId,
            final ObjectId areaId,
            HttpServletResponse response
    ) {
        if(userId_groupId != null && !isGroupAccess) {
            if(groupReportService.getGroupReporterUsers(groupId).contains(userId_groupId)) {
                isGroupAccess = true;
                userId_groupId = groupId;
            }
        }

        Trip wantedTrip = userId_groupId == null ?
                tripRepository.findByAreaId(areaId).orElseThrow(InvalidIdException::new)
                : isGroupAccess
                ? tripRepository.findByGroupIdAndAreaId(userId_groupId, areaId).orElseThrow(NotAccessException::new)
                : tripRepository.findByAreaIdAndOwnerId(areaId, userId_groupId).orElseThrow(NotAccessException::new);

        if (userId_groupId != null) {
            if (isGroupAccess) findArea(wantedTrip, areaId);
            else findArea(wantedTrip, areaId, userId_groupId);
        }

        List<DrugAggregationModel> info = patientsDrugRepository.findSumOfSuggestPerDrug(areaId);
        Workbook workbook = ReportUtil.createWorkbook(drugsReportHeaders);

        AtomicInteger counter = new AtomicInteger(1);
        Sheet sheet = workbook.getSheetAt(0);
        info.forEach(item -> {
            Row r = sheet.createRow(counter.getAndIncrement());
            r.createCell(0).setCellValue(item.getName());
            r.createCell(1).setCellValue(item.getTotalCount());
            r.createCell(2).setCellValue(item.getSumSuggestCount());
            r.createCell(3).setCellValue(item.getSumGiveCount());
            r.createCell(4).setCellValue(item.getReminder());
        });

        prepareHttpServletResponse(response, workbook, "areaDrugReport");
    }
}
