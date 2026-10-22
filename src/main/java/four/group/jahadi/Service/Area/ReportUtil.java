package four.group.jahadi.Service.Area;

import four.group.jahadi.Enums.Module.QuestionType;
import four.group.jahadi.Models.Area.PatientAnswer;
import four.group.jahadi.Models.Area.PatientForm;
import four.group.jahadi.Models.Area.PatientJoinArea;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Models.Question.MultiAnswerQuestion;
import four.group.jahadi.Models.Question.Question;
import four.group.jahadi.Models.Question.SimpleQuestion;
import four.group.jahadi.Models.Question.TableQuestion;
import four.group.jahadi.Models.User;
import four.group.jahadi.Utility.PairValue;
import four.group.jahadi.Utility.Utility;
import org.apache.poi.hssf.util.HSSFColor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.bson.types.ObjectId;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

import javax.servlet.ServletOutputStream;
import javax.servlet.http.HttpServletResponse;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class ReportUtil {

    static CellStyle createMultiAnswerCellStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.TOP);
        return style;
    }

    private static void writeMultiAnswerCells(
            MultiAnswerQuestion question, PatientForm form, Row row,
            Map<ObjectId, Integer> columns, int incRowStep, CellStyle style
    ) {
        if (question.getQuestions() == null) return;
        List<PatientAnswer> answers = form == null || form.getAnswers() == null
                ? Collections.emptyList() : form.getAnswers();
        for (Question child : question.getQuestions()) {
            Integer column = columns.get(child.getId());
            if (column == null) continue;
            SimpleQuestion field = (SimpleQuestion) child;
            List<String> lines = new ArrayList<>();
            for (PatientAnswer answer : answers) {
                if (answer == null || !Objects.equals(answer.getQuestionId(), child.getId())
                        || answer.getAnswer() == null || answer.getAnswer().toString().isEmpty())
                    continue;
                String value = answer.getAnswer().toString();
                if (field.getOptions() != null) {
                    for (PairValue option : field.getOptions()) {
                        if (Objects.equals(Objects.toString(option.getKey(), null), value) && option.getValue() != null) {
                            value = option.getValue().toString();
                            break;
                        }
                    }
                }
                lines.add((lines.size() + 1) + ") " + value);
            }
            String text = String.join("\n", lines);
            Cell cell = row.createCell(column);
            cell.setCellValue(text);
            cell.setCellStyle(style);
            if (!text.isEmpty()) {
                int width = Math.max(1, row.getSheet().getColumnWidth(column) / 256);
                int visualLines = Arrays.stream(text.split("\\R", -1))
                        .mapToInt(line -> Math.max(1, (line.length() + width - 1) / width)).sum();
                float height = Math.min(409, row.getSheet().getDefaultRowHeightInPoints() * visualLines);
                row.setHeightInPoints(Math.max(row.getHeightInPoints(), height));
            }
            if (incRowStep > 1)
                mergeCell(row.getSheet(), row, column);
        }
    }

    private static void mergeCell(Sheet sheet, Row r, int cellIdx) {
        sheet.addMergedRegion(new CellRangeAddress(
                r.getRowNum(), r.getRowNum() + 1,
                cellIdx, cellIdx
        ));
    }

    private static Row createNewPatientRow(
            Sheet sheet, Patient wantedPatient,
            int incRowStep, Boolean isRecepted
    ) {
        Row r = sheet.createRow(sheet.getLastRowNum() + 1);
        r.createCell(0).setCellValue(wantedPatient.getName());
        r.createCell(1).setCellValue(wantedPatient.getPhone());
        r.createCell(2).setCellValue(wantedPatient.getIdentifier());
        r.createCell(3).setCellValue(wantedPatient.getPatientNo());
        r.createCell(4).setCellValue(wantedPatient.getBirthDate() == null ? "" : Utility.convertUTCDateToJalaliDate(wantedPatient.getBirthDate()));
        r.createCell(5).setCellValue(wantedPatient.getInsurance().getFaTranslate());
        r.createCell(6).setCellValue(wantedPatient.getAgeType().getFaTranslate());
        r.createCell(7).setCellValue(wantedPatient.getSex().getFaTranslate());
        r.createCell(8).setCellValue(Boolean.TRUE.equals(isRecepted) ? "پذیرش شده" : "پذیرش نشده");

        if (incRowStep > 1) {
            for (int i = 0; i < 9; i++)
                mergeCell(sheet, r, i);
        }
        return r;
    }

    private static void addDoctorInfoToPatientRow(
            PatientForm patientForm,
            Row patientRow,
            Optional<User> doc,
            int subModuleStartIdx,
            int incRowStep,
            Sheet sheet,
            String receptedAt
    ) {
        if (patientForm != null && doc.isPresent()) {
            patientRow.createCell(subModuleStartIdx).setCellValue(doc.get().getName());
            patientRow.createCell(subModuleStartIdx + 1).setCellValue(receptedAt);
        } else {
            patientRow.createCell(subModuleStartIdx).setCellValue("");
            patientRow.createCell(subModuleStartIdx + 1).setCellValue("");
        }

        if (incRowStep > 1) {
            mergeCell(sheet, patientRow, subModuleStartIdx);
            mergeCell(sheet, patientRow, subModuleStartIdx + 1);
        }
    }

    static void addPatientRowForSpecificSubModule(
            int subModuleStartIdx,
            List<PatientJoinArea> patients,
            Sheet sheet,
            HashMap<ObjectId, Row> patientsRow,
            List<User> doctors,
            final int incRowStep,
            ObjectId moduleId,
            ObjectId subModuleId,
            List<Question> subModuleQuestions,
            HashMap<ObjectId, Integer> questionsColIdx,
            HashMap<ObjectId, ObjectId> pp,
            CellStyle multiAnswerStyle
    ) {
        patients.forEach(patient -> {
            AtomicReference<Row> patientRow = new AtomicReference<>();
            patient.getReferrals()
                    .stream()
                    .filter(patientReferral -> patientReferral.getModuleId().equals(moduleId))
                    .forEach(patientReferral -> {
                        PatientForm patientForm = null;
                        if (patientReferral.getForms() != null) {
                            for (int i = 0; i < patientReferral.getForms().size(); i++) {
                                if (patientReferral.getForms().get(i).getSubModuleId().equals(subModuleId)) {
                                    patientForm = patientReferral.getForms().get(i);
                                    break;
                                }
                            }
                        }
                        if (patientsRow.containsKey(patientReferral.getId()))
                            patientRow.set(patientsRow.get(patientReferral.getId()));
                        else {
                            Row r = createNewPatientRow(sheet, patient.getPatientInfo(), incRowStep,
                                    patientReferral.isRecepted()
                            );
                            patientsRow.put(patientReferral.getId(), r);
                            patientRow.set(r);
                            pp.put(patient.getPatientInfo().getId(), patientReferral.getId());
                        }

                        final int patientRowNum = patientRow.get().getRowNum();
                        PatientForm finalPatientForm = patientForm;

                        addDoctorInfoToPatientRow(
                                patientForm,
                                patientRow.get(),
                                patientForm == null
                                        ? Optional.empty()
                                        : doctors
                                        .stream()
                                        .filter(user -> Objects.equals(finalPatientForm.getDoctorId(), user.getId()))
                                        .findFirst(),
                                subModuleStartIdx,
                                incRowStep, sheet,
                                patientForm == null || patientForm.getCreatedAt() == null
                                        ? ""
                                        : Utility.convertUTCDateToJalali(patientForm.getCreatedAt())
                        );

                        subModuleQuestions.forEach(question -> {
                            if (!questionsColIdx.containsKey(question.getId()))
                                return;

                            if (question.getQuestionType() == QuestionType.MULTI_ANSWER) {
                                writeMultiAnswerCells((MultiAnswerQuestion) question, finalPatientForm,
                                        patientRow.get(), questionsColIdx, incRowStep, multiAnswerStyle);
                                return;
                            }

                            Optional<PatientAnswer> patientAnswer1 = finalPatientForm == null
                                    ? Optional.empty()
                                    : finalPatientForm.getAnswers()
                                    .stream()
                                    .filter(patientAnswer -> patientAnswer.getQuestionId().equals(question.getId()))
                                    .findFirst();

                            Cell cell = patientRow.get().createCell(questionsColIdx.get(question.getId()));

                            if (
                                    patientAnswer1.isPresent() &&
                                            (
                                                    question.getQuestionType().equals(QuestionType.SIMPLE) ||
                                                            question.getQuestionType().equals(QuestionType.CHECK_LIST)
                                            ) && ((SimpleQuestion) question).getOptions() != null
                            ) {
                                ((SimpleQuestion) question).getOptions()
                                        .stream()
                                        .filter(pairValue -> pairValue.getKey().equals(
                                                patientAnswer1.get().getAnswer().toString()
                                        )).findFirst().ifPresent(pairValue ->
                                                cell.setCellValue(pairValue.getValue().toString())
                                        );
                            } else if (question.getQuestionType().equals(QuestionType.TABLE)) {
                                TableQuestion tableQuestion = (TableQuestion) question;

                                for (int i = 0; i < tableQuestion.getRowsCount(); i++) {
                                    final Row r;
                                    AtomicReference<Cell> lastCell = new AtomicReference<>(cell);
                                    if (sheet.getRow(patientRowNum + i) == null)
                                        r = sheet.createRow(patientRowNum + i);
                                    else
                                        r = sheet.getRow(patientRowNum + i);

                                    if (tableQuestion.getFirstColumn() != null) {
                                        if (i > 0) {
                                            Cell c = r.createCell(lastCell.get().getColumnIndex());
                                            c.setCellValue(tableQuestion.getFirstColumn().get(i));
                                        } else
                                            cell.setCellValue(tableQuestion.getFirstColumn().get(i));
                                    }

                                    int finalI = i;
                                    int headerSize = tableQuestion.getFirstColumn() != null
                                            ? tableQuestion.getHeaders().size() - 1
                                            : tableQuestion.getHeaders().size();

                                    patientAnswer1.ifPresent(patientAnswer -> {
                                        Arrays.stream(patientAnswer.getAnswer().toString().split("__", -1))
                                                .skip((long) finalI * headerSize)
                                                .limit(headerSize)
                                                .forEach(s -> {
                                                    Cell c = r.createCell(lastCell.get().getColumnIndex() + 1);
                                                    c.setCellValue(s);
                                                    lastCell.set(c);
                                                });
                                    });
                                }
                            } else
                                patientAnswer1.ifPresent(patientAnswer -> cell.setCellValue(patientAnswer.getAnswer().toString()));

                            if (incRowStep > 1 && !question.getQuestionType().equals(QuestionType.TABLE))
                                mergeCell(sheet, patientRow.get(), cell.getColumnIndex());
                        });

//                        if (incRowStep > 1)
//                            rowIdx.set(rowIdx.get() + incRowStep - 1);
                    });
        });
    }

    static void addPatientRowForSpecificSubModule(
            int subModuleStartIdx,
            Patient wantedPatient,
            List<PatientForm> forms,
            boolean isRecepted,
            Sheet sheet,
            HashMap<ObjectId, Row> patientsRow,
            List<User> doctors,
            final int incRowStep,
            ObjectId referId,
            ObjectId subModuleId,
            List<Question> subModuleQuestions,
            HashMap<ObjectId, Integer> questionsColIdx,
            CellStyle multiAnswerStyle
    ) {
        AtomicReference<Row> patientRow = new AtomicReference<>();

        PatientForm patientForm = null;
        if (forms != null) {
            for (int i = 0; i < forms.size(); i++) {
                if (forms.get(i).getSubModuleId().equals(subModuleId)) {
                    patientForm = forms.get(i);
                    break;
                }
            }
        }
        if (patientsRow.containsKey(referId))
            patientRow.set(patientsRow.get(referId));
        else {
            Row r = createNewPatientRow(
                    sheet, wantedPatient, incRowStep,
                    isRecepted
            );
            patientsRow.put(referId, r);
            patientRow.set(r);
        }

        final int patientRowNum = patientRow.get().getRowNum();
        PatientForm finalPatientForm = patientForm;

        addDoctorInfoToPatientRow(
                patientForm,
                patientRow.get(),
                patientForm == null
                        ? Optional.empty()
                        : doctors
                        .stream()
                        .filter(user -> Objects.equals(finalPatientForm.getDoctorId(), user.getId()))
                        .findFirst(),
                subModuleStartIdx,
                incRowStep, sheet,
                patientForm == null || patientForm.getCreatedAt() == null
                        ? ""
                        : Utility.convertUTCDateToJalali(patientForm.getCreatedAt())
        );

        subModuleQuestions.forEach(question -> {
            if (!questionsColIdx.containsKey(question.getId()))
                return;

            if (question.getQuestionType() == QuestionType.MULTI_ANSWER) {
                writeMultiAnswerCells((MultiAnswerQuestion) question, finalPatientForm,
                        patientRow.get(), questionsColIdx, incRowStep, multiAnswerStyle);
                return;
            }

            Optional<PatientAnswer> patientAnswer1 = finalPatientForm == null
                    ? Optional.empty()
                    : finalPatientForm.getAnswers()
                    .stream()
                    .filter(patientAnswer -> patientAnswer.getQuestionId().equals(question.getId()))
                    .findFirst();

            Cell cell = patientRow.get().createCell(questionsColIdx.get(question.getId()));

            if (
                    patientAnswer1.isPresent() &&
                            (
                                    question.getQuestionType().equals(QuestionType.SIMPLE) ||
                                            question.getQuestionType().equals(QuestionType.CHECK_LIST)
                            ) && ((SimpleQuestion) question).getOptions() != null
            ) {
                ((SimpleQuestion) question).getOptions()
                        .stream()
                        .filter(pairValue -> pairValue.getKey().equals(
                                patientAnswer1.get().getAnswer().toString()
                        )).findFirst().ifPresent(pairValue ->
                                cell.setCellValue(pairValue.getValue().toString())
                        );
            } else if (question.getQuestionType().equals(QuestionType.TABLE)) {
                TableQuestion tableQuestion = (TableQuestion) question;

                for (int i = 0; i < tableQuestion.getRowsCount(); i++) {
                    final Row r;
                    AtomicReference<Cell> lastCell = new AtomicReference<>(cell);
                    if (sheet.getRow(patientRowNum + i) == null)
                        r = sheet.createRow(patientRowNum + i);
                    else
                        r = sheet.getRow(patientRowNum + i);

                    if (tableQuestion.getFirstColumn() != null) {
                        if (i > 0) {
                            Cell c = r.createCell(lastCell.get().getColumnIndex());
                            c.setCellValue(tableQuestion.getFirstColumn().get(i));
                        } else
                            cell.setCellValue(tableQuestion.getFirstColumn().get(i));
                    }

                    int finalI = i;
                    int headerSize = tableQuestion.getFirstColumn() != null
                            ? tableQuestion.getHeaders().size() - 1
                            : tableQuestion.getHeaders().size();

                    patientAnswer1.ifPresent(patientAnswer -> {
                        Arrays.stream(patientAnswer.getAnswer().toString().split("__", -1))
                                .skip((long) finalI * headerSize)
                                .limit(headerSize)
                                .forEach(s -> {
                                    Cell c = r.createCell(lastCell.get().getColumnIndex() + 1);
                                    c.setCellValue(s);
                                    lastCell.set(c);
                                });
                    });
                }
            } else
                patientAnswer1.ifPresent(patientAnswer -> cell.setCellValue(patientAnswer.getAnswer().toString()));

            if (incRowStep > 1 && !question.getQuestionType().equals(QuestionType.TABLE))
                mergeCell(sheet, patientRow.get(), cell.getColumnIndex());
        });
    }

    public static void prepareHttpServletResponse(HttpServletResponse response, Workbook workbook, String reportName) {
        response.setContentType("application/vnd.ms-excel");
        response.setHeader(
                HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.builder("attachment").filename(reportName + ".xlsx").build().toString()
        );
        try {
            ServletOutputStream outputStream = response.getOutputStream();
            workbook.write(outputStream);
            response.setStatus(HttpStatus.OK.value());
            response.flushBuffer();
        } catch (Exception e) {
            response.setStatus(HttpStatus.INTERNAL_SERVER_ERROR.value());
        }
    }

    public static Workbook createWorkbook(List<String> headers) {
        Workbook workbook = new XSSFWorkbook();
        Sheet sheet = workbook.createSheet();
        Row row = sheet.createRow(0);
        CellStyle parentCellStyle = workbook.createCellStyle();
        parentCellStyle.setAlignment(HorizontalAlignment.CENTER);
        Font font = workbook.createFont();
        font.setColor(HSSFColor.HSSFColorPredefined.RED.getIndex());
        font.setBold(true);
        parentCellStyle.setFont(font);
        AtomicInteger counter = new AtomicInteger(0);

        headers.forEach(header -> {
            if (header.contains("توضیح") || header.contains("شرح"))
                sheet.setColumnWidth(counter.get(), 256 * 100);
            else
                sheet.setColumnWidth(counter.get(), 256 * Math.max(header.length(), 20));

            Cell cell = row.createCell(counter.getAndIncrement());
            cell.setCellStyle(parentCellStyle);
            cell.setCellValue(header);
        });

        return workbook;
    }
}
