package four.group.jahadi.Service.Area;

import four.group.jahadi.Models.Area.PatientJoinArea;
import four.group.jahadi.Models.Area.PatientReferral;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Utility.Utility;
import java.time.LocalDateTime;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.springframework.stereotype.Component;

/** Writes registration summaries and normalized, filterable dental actions. */
@Component
public class DentalExcelWriter {

    private static final Map<String, String> LABELS = new HashMap<>();

    static {
        String[][] pairs = {
            { "SCALING", "جرم‌گیری" },
            { "FLUORIDE", "فلورایدتراپی" },
            { "RESTORATION", "ترمیم" },
            { "ROOT_CANAL", "درمان ریشه" },
            { "SURGERY", "جراحی" },
            { "SSC", "روکش SSC" },
            { "PULPOTOMY", "پالپوتومی" },
            { "SEALANT", "فیشورسیلنت" },
            { "COMPOSITE", "کامپوزیت" },
            { "AMALGAM", "آمالگام" },
            { "SOFT_IMPACTED", "نهفته بافت نرم" },
            { "HARD_IMPACTED", "نهفته بافت سخت" },
            { "ERUPTED", "آشکار" },
        };
        for (String[] pair : pairs) LABELS.put(pair[0], pair[1]);
    }

    public static String label(String key) {
        return key == null ? "" : LABELS.getOrDefault(key, key);
    }

    public static String date(String value) {
        if (value == null) return "";
        try {
            return Utility.convertUTCDateToJalali(LocalDateTime.parse(value));
        } catch (java.time.format.DateTimeParseException ex) {
            return value;
        }
    }

    public Sheet actionsSheet(Workbook workbook) {
        String base = "اقدامات دندانپزشکی",
            name = base;
        int i = 2;
        while (workbook.getSheet(name) != null) name = base + " (" + i++ + ")";
        return workbook.createSheet(name);
    }

    public void headers(Sheet summary, Sheet actions) {
        header(summary, new String[] {
            "نام بیمار",
            "شماره همراه",
            "کدملی/اتباع",
            "شماره پرونده",
            "تاریخ تولد",
            "بیمه",
            "سن",
            "جنسیت",
            "پذیرش شده/نشده",
            "دندان‌بندی",
            "تعداد تصویربرداری",
            "تعداد تصاویر بارگذاری‌شده",
            "اقدامات انجام‌شده",
            "اقدامات انجام‌نشده",
            "نسخه‌ها",
            "ارجاعات خارج",
        });
        header(actions, new String[] {
            "نام بیمار",
            "کدملی/اتباع",
            "شماره پرونده",
            "دندان",
            "اقدام",
            "وضعیت",
            "نوع ترمیم",
            "تعداد سطوح",
            "تعداد کانال‌ها",
            "نوع جراحی",
            "توضیحات",
            "درمانگر",
            "تاریخ ثبت",
        });
    }

    private void header(Sheet sheet, String[] names) {
        sheet.setRightToLeft(false);
        sheet.createFreezePane(0, 1);
        Row row = sheet.createRow(0);
        CellStyle style = sheet.getWorkbook().createCellStyle();
        Font font = sheet.getWorkbook().createFont();
        font.setBold(true);
        style.setFont(font);
        style.setWrapText(true);
        style.setAlignment(HorizontalAlignment.CENTER);
        for (int i = 0; i < names.length; i++) {
            Cell c = row.createCell(i);
            c.setCellValue(names[i]);
            c.setCellStyle(style);
            sheet.setColumnWidth(i, 24 * 256);
        }
        sheet.setAutoFilter(new CellRangeAddress(0, 0, 0, names.length - 1));
    }

    private void row(Sheet sheet, Object... values) {
        Row row = sheet.createRow(sheet.getLastRowNum() + 1);
        CellStyle style = null;
        Workbook wb = sheet.getWorkbook();
        for (int j = 0; j < wb.getNumCellStyles(); j++) {
            CellStyle candidate = wb.getCellStyleAt(j);
            if (
                candidate.getWrapText() &&
                candidate.getVerticalAlignment() == VerticalAlignment.TOP &&
                candidate.getFontIndexAsInt() == 0
            ) {
                style = candidate;
                break;
            }
        }
        if (style == null) {
            style = wb.createCellStyle();
            style.setWrapText(true);
            style.setVerticalAlignment(VerticalAlignment.TOP);
        }
        row.setHeightInPoints(60);
        for (int i = 0; i < values.length; i++) {
            Cell cell = row.createCell(i);
            Object value = values[i];
            if (value instanceof Number) cell.setCellValue(
                ((Number) value).doubleValue()
            );
            else cell.setCellValue(value == null ? "" : value.toString());
            cell.setCellStyle(style);
        }
        sheet.setAutoFilter(
            new CellRangeAddress(0, sheet.getLastRowNum(), 0, values.length - 1)
        );
    }

    public void append(
        Sheet summary,
        Sheet details,
        PatientJoinArea registration,
        DentalRecord record,
        String trip,
        String area,
        String prescriptions,
        String referrals
    ) {
        var patient = registration.getPatientInfo();
        if (patient == null) return;
        List<DentalRecord.Action> actions =
            record == null || record.getActions() == null
                ? Collections.emptyList()
                : record.getActions();
        List<PatientReferral> refs =
            registration.getReferrals() == null
                ? Collections.emptyList()
                : registration.getReferrals();
        boolean received =
            !refs.isEmpty() && refs.get(refs.size() - 1).isRecepted();
        row(
            summary,
            patient.getName(),
            patient.getPhone(),
            patient.getIdentifier(),
            patient.getPatientNo(),
            patient.getBirthDate() == null
                ? ""
                : Utility.convertUTCDateToJalaliDate(patient.getBirthDate()),
            patient.getInsurance() == null
                ? ""
                : patient.getInsurance().getFaTranslate(),
            patient.getBirthDate() == null
                ? ""
                : java.time.Period.between(
                      patient.getBirthDate().toLocalDate(),
                      java.time.LocalDate.now()
                  ).getYears(),
            patient.getSex() == null
                ? ""
                : patient.getSex().name().equals("MALE")
                  ? "مرد"
                  : "زن",
            received ? "پذیرش شده" : "پذیرش نشده",
            record == null
                ? ""
                : "CHILD".equals(record.getDentition())
                  ? "شیری"
                  : "دائمی",
            record == null ? "" : record.getImagingCount(),
            record == null
                ? 0
                : record.getImages() == null
                  ? 0
                  : record.getImages().size(),
            actions.stream().filter(DentalRecord.Action::isDone).count(),
            actions
                .stream()
                .filter(a -> !a.isDone())
                .count(),
            prescriptions,
            referrals
        );
        for (var action : actions)
            row(
                details,
                patient.getName(),
                patient.getIdentifier(),
                patient.getPatientNo(),
                        action.getTooth() == null ? "همه دندان‌ها" : action.getTooth(),
                label(action.getType()),
                action.isDone() ? "انجام شده" : "انجام نشده",
                label(action.getMaterial()),
                action.getSurfaces(),
                action.getCanals(),
                label(action.getSurgeryType()),
                action.getNotes(),
                action.getClinicianName(),
                date(action.getCreatedAt())
            );
    }
}
