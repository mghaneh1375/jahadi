package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.Models.*;
import four.group.jahadi.Models.Area.*;
import four.group.jahadi.Models.Dental.DentalRecord;
import four.group.jahadi.Models.Module;
import four.group.jahadi.Models.Question.*;
import four.group.jahadi.Service.Area.DentalExcelWriter;

import four.group.jahadi.Utility.Utility;

import java.io.*;
import java.time.*;
import java.util.*;
import java.util.List;
import java.util.function.Function;

import org.bson.types.ObjectId;
import org.springframework.web.util.HtmlUtils;

/**
 * Saved, registration-scoped clinical report. All record text crosses the escaping boundary in
 * text().
 */
public final class DentalReportPdfBuilder {
    private final StringBuilder out = new StringBuilder();
    private final Function<String, User> people;
    private boolean patientGrid;
    private boolean patientHeader;
    private int patientCells;

    private DentalReportPdfBuilder(Function<String, User> people) {
        this.people = people;
    }

    public static String html(
            Patient patient,
            String trip,
            String area,
            PatientsInArea registration,
            DentalRecord record,
            Map<ObjectId, Module> definitions,
            List<PatientDrug> drugs,
            List<ExternalReferralService> services,
            Function<String, User> people) {
        DentalReportPdfBuilder b = new DentalReportPdfBuilder(people);
        b.out
                .append(
                        "<html dir='rtl'><head><meta charset='utf-8'><style>"
                                + "body{font-family:vazirmatn;direction:rtl;font-size:10pt;line-height:1.75;color:#334155}h1{font-size:18pt;color:#0f766e}h2{font-size:13pt;color:#0f766e;border-bottom:0.3mm"
                                + " solid"
                                + " #cbd5e1;padding-bottom:2mm;margin-top:5mm}h3{font-size:11pt;color:#334155;margin-top:4mm}p{margin:1.4mm"
                                + " 0;overflow-wrap:break-word}.meta{font-size:9pt;color:#64748b}.entry{border-right:0.7mm"
                                + " solid #cbd5e1;padding-right:3mm;margin:3mm 0}"
                                + ".legend{font-size:7pt;line-height:1.4}table{border-collapse:collapse;width:100%;direction:rtl}td,th{padding:2mm;border:0.2mm solid #cbd5e1;vertical-align:top}th{background-color:#e6f5f2;color:#115e59} .patient-header{border:0.5mm solid #000}.patient-header td{border:0;color:#000;padding:3mm}.patient-info td{width:33.33%;background-color:#fff;font-size:11pt}.actions{font-size:8pt;line-height:1.6}.actions td{word-wrap:break-word}</style></head><body><htmlpageheader"
                                + " name='dentalHeader'><div"
                                + " style='font-family:vazirmatn;font-size:8pt;color:#64748b;text-align:right'>گزارش"
                                + " دندانپزشکی | ")
                .append(text(patient.getName()))
                .append(" | پرونده: ")
                .append(text(patient.getPatientNo()))
                .append(
                        "</div></htmlpageheader><sethtmlpageheader name='dentalHeader' page='ALL' value='on'"
                                + "/><htmlpagefooter name='dentalFooter'><div"
                                + " style='font-family:vazirmatn;text-align:center;font-size:8pt'>گزارش داده‌های"
                                + " ذخیره‌شده دندانپزشکی <span dir='ltr'>{PAGENO} /"
                                + " {nbpg}</span></div></htmlpagefooter><sethtmlpagefooter name='dentalFooter'"
                                + " value='on'/>");
        b.out.append("<table style='direction:ltr;border-bottom:0.4mm solid #334155'><tr>")
                .append("<td style='border:0;width:24%;text-align:left;vertical-align:middle'><img width='110' src='")
                .append(logo("dental-left-logo")).append("'/></td>")
                .append("<td style='border:0;width:52%;text-align:center;vertical-align:middle;direction:rtl'>")
                .append("<img width='290' src='").append(logo("dental-calligraphy")).append("'/></td>")
                .append("<td style='border:0;width:24%;text-align:right;vertical-align:middle'><img width='125' src='")
                .append(logo("dental-right-logo")).append("'/></td></tr></table>");
        b.out.append("<table class='patient-info patient-header'><tbody>");
        b.patientGrid = true;
        b.patientHeader = true;
        b.line("نام و نام خانوادگی", patient.getName());
        b.line("کد ملی/اتباع", patient.getIdentifier());
        b.line("شماره پرونده", patient.getPatientNo());
        b.line("نام پدر", patient.getFatherName());
        b.line("تاریخ تولد", patient.getBirthDate() == null ? null : Utility.convertUTCDateToJalaliDate(patient.getBirthDate()));
        b.line("", "");
        b.line("شماره تماس", patient.getPhone());
        b.line("نوع بیمه", patient.getInsurance() == null ? null : patient.getInsurance().getFaTranslate());
        b.line("تاریخ", Utility.convertUTCDateToJalaliDate(LocalDateTime.now(ZoneId.of("Asia/Tehran"))));
        b.patientHeader = false;
        b.out.append("</tbody></table><table class='patient-info'><tbody>");
        b.line("اردو", trip);
        b.line("منطقه", area);
        b.line("ثبت در منطقه", date(registration.getCreatedAt()));
        b.line("نوبت ثبت‌شده", registration.getTurn());
        b.line("زمان تهیه گزارش", date(LocalDateTime.now(ZoneId.of("Asia/Tehran"))));
        b.line("دندان‌بندی", "CHILD".equals(record.getDentition()) ? "شیری" : "دائمی");
        b.line("تعداد تصویربرداری ثبت‌شده", record.getImagingCount());
        b.line("تصاویر ذخیره‌شده", safe(record.getImages()).size());
        while (b.patientCells % 3 != 0) {
            b.out.append("<td></td>");
            b.patientCells++;
            if (b.patientCells % 3 == 0) b.out.append("</tr>");
        }
        b.patientGrid = false;
        b.out.append("</tbody></table>");
        b.chunk();
        b.heading("مراجعات دندانپزشکی");
        for (var ref : safe(registration.getReferrals()))
            if (Objects.equals(ref.getModuleId(), objectId(record.getModuleId()))) {
                b.line("ارجاع", date(ref.getCreatedAt()));
                b.line("ارجاع‌دهنده", b.person(ref.getReferBy(), null));
                b.line("وضعیت پذیرش", ref.isRecepted() ? "پذیرش شده" : "در انتظار پذیرش");
                b.line("زمان پذیرش", date(ref.getReceptedAt()));
                b.line("شرح ارجاع", ref.getDesc());
                b.chunk();
            }
        b.heading("غربالگری دندانپزشکی");
        boolean screening = false;
        for (var ref : safe(registration.getReferrals())) {
            Module m = definitions.get(ref.getModuleId());
            if (m == null || !"DENTAL_SCREENING".equals(m.getSemanticKey())) continue;
            for (var f : safe(ref.getForms()))
                if ((findSubmodule(m, f.getSubModuleId()) != null && "DENTAL_SCREENING".equals(findSubmodule(m, f.getSubModuleId()).getSemanticKey()))) {
                    screening = true;
                    b.form(f, findSubmodule(m, f.getSubModuleId()), null);
                }
        }
        if (!screening) b.line("وضعیت", "پاسخ ذخیره‌شده‌ای در غربالگری دندانپزشکی موجود نیست");
        if (record.isDiseaseHistory()
                || present(record.getReason())
                || present(record.getDiseaseDescription())
                || present(record.getMedications())) {
            b.heading("اطلاعات قدیمی ذخیره‌شده — منبع: پرونده دندانپزشکی");
            b.line("علت مراجعه", record.getReason());
            b.line("سابقه بیماری دارد", record.isDiseaseHistory() ? "بله" : "خیر");
            b.line("شرح بیماری", record.getDiseaseDescription());
            b.line("داروهای مصرفی", record.getMedications());
        }
        b.chunk();
        b.heading("نمودار دندان‌ها — FDI");
        b.out
                .append("<img style='width:186mm' src='")
                .append(DentalChartRenderer.png(DentalChartRenderer.render(record)))
                .append("'/>");
        b.chunk();
        b.out.append(
                "<p class='legend'>رنگ یکدست: انجام‌شده | هاشور سفید: انجام‌نشده / در انتظار | نشان سبز"
                        + " دوربین: دارای تصویر</p>");
        b.out.append("<p class='legend'>");
        for (var color : DentalChartRenderer.COLORS.entrySet())
            b.out.append("<span style='background-color:").append(color.getValue())
                    .append("'>&nbsp;&nbsp;&nbsp;</span>&nbsp;")
                    .append(text(DentalExcelWriter.label(color.getKey()))).append("&nbsp; | &nbsp;");
        b.out.append("</p>");
        b.line(
                "راهنما",
                "اقدامات همه دندان‌ها روی تمام نمودار نمایش داده می‌شوند. اقدامات تکراری در فهرست جزئیات"
                        + " جداگانه حفظ شده‌اند.");
        b.chunk();
        for (boolean done : new boolean[]{true, false}) {
            b.heading(done ? "اقدامات انجام‌شده" : "اقدامات انجام‌نشده / در انتظار");
            int i = 0;
            b.out.append("<table class='actions'><thead><tr><th width='5%'>ردیف</th><th width='9%'>دندان</th><th width='20%'>اقدام / جزئیات</th><th width='30%'>درمانگر / زمان</th><th width='36%'>توضیحات</th></tr></thead><tbody>");
            for (var a : safe(record.getActions()))
                if (a.isDone() == done) {
                    b.out.append("<tr><td>").append(++i).append("</td><td>")
                            .append(text(a.getTooth() == null ? "همه دندان‌ها" : a.getTooth()))
                            .append("</td><td>").append(text(DentalExcelWriter.label(a.getType())));
                    if (a.getMaterial() != null)
                        b.out.append("<br/>نوع ترمیم: ").append(text(DentalExcelWriter.label(a.getMaterial())));
                    if (a.getSurfaces() != null) b.out.append("<br/>سطوح: ").append(text(a.getSurfaces()));
                    if (a.getCanals() != null) b.out.append("<br/>کانال: ").append(text(a.getCanals()));
                    if (a.getSurgeryType() != null)
                        b.out.append("<br/>جراحی: ").append(text(DentalExcelWriter.label(a.getSurgeryType())));
                    b.out.append("</td><td>").append(text(b.person(a.getClinicianId(), a.getClinicianName())))
                            .append("<br/>ثبت: ").append(text(date(a.getCreatedAt())));
                    if (a.getUpdatedAt() != null) b.out.append("<br/>ویرایش: ").append(text(date(a.getUpdatedAt())))
                            .append("<br/>").append(text(b.person(a.getUpdatedBy(), null)));
                    b.out.append("</td><td>").append(text(a.getNotes())).append("</td></tr>");
                }
            if (i == 0) b.out.append("<tr><td colspan='5'>اقدامی ثبت نشده است</td></tr>");
            b.out.append("</tbody></table>");
            b.chunk();
        }
        b.heading("رضایت‌نامه ذخیره‌شده");
        if (record.getConsentAt() == null) b.line("وضعیت", "رضایت‌نامه ثبت نشده است");
        else {
            b.line("نام بیمار هنگام ثبت", record.getConsentPatientName());
            b.line("متن کامل ذخیره‌شده", record.getConsentText());
            b.line("ثبت‌کننده", "PATIENT_MOBILE".equals(record.getConsentSource())
                ? "تأیید بیمار با برنامه همراه" : b.person(record.getConsentBy(), null));
            if (record.getConsentReceiptId() != null) b.line("شناسه رسید رضایت", record.getConsentReceiptId().toHexString());
            b.line("زمان ثبت رضایت", date(record.getConsentAt()));
        }
        b.chunk();
        b.heading("نسخه‌های دارویی — منبع: دندانپزشکی");
        if (drugs.isEmpty()) b.line("وضعیت", "نسخه‌ای ثبت نشده است");
        for (var d : drugs) {
            b.out.append("<h3>").append(text(d.getDrugName())).append("</h3>");
            b.line("زمان تجویز", date(d.getCreatedAt()));
            b.line("تجویزکننده", b.person(d.getDoctorId(), null));
            b.line("تعداد تجویزشده", d.getSuggestCount());
            b.line("مقدار مصرف", d.getAmountOfUse() == null ? null : d.getAmountOfUse().getFaTranslate());
            b.line("طریقه مصرف", d.getHowToUse() == null ? null : d.getHowToUse().getFaTranslate());
            b.line("زمان مصرف", d.getUseTime() == null ? null : d.getUseTime().getFaTranslate());
            b.line("توضیحات نسخه", d.getDescription());
            b.line("وضعیت تحویل", d.isDedicated() ? "تحویل شده" : "تحویل نشده");
            b.line("داروی تحویل‌شده", d.getGivenDrugName());
            b.line("تعداد تحویل‌شده", d.getGiveCount());
            b.line("زمان تحویل", date(d.getGiveAt()));
            b.line("تحویل‌دهنده", b.person(d.getGiverId(), null));
            b.line("توضیحات تحویل", d.getGiveDescription());
            b.chunk();
        }
        b.heading("ارجاعات خارج و پیگیری");
        boolean external = false;
        for (var ref : safe(registration.getReferrals())) {
            Module m = definitions.get(ref.getModuleId());
            if (m == null
                    || !("DENTAL_SCREENING".equals(m.getSemanticKey())
                    || Objects.equals(m.getId(), objectId(record.getModuleId())))) continue;
            for (var f : safe(ref.getForms())) {
                SubModule sm = findSubmodule(m, f.getSubModuleId());
                if (sm != null
                        && ("ارجاع به مراکز درمانی".equals(sm.getName())
                        || "ارجاع خارج".equals(sm.getName()))) {
                    external = true;
                    b.form(f, sm, m.getName());
                } else if (sm == null
                        && Objects.equals(m.getId(), objectId(record.getModuleId()))
                        && !(findSubmodule(m, f.getSubModuleId()) != null && "DENTAL_SCREENING".equals(findSubmodule(m, f.getSubModuleId()).getSemanticKey()))) {
                    external = true;
                    b.line(
                            "فرم تاریخی دندانپزشکی",
                            "تعریف این فرم در دسترس نیست؛ پاسخ‌های ذخیره‌شده با شناسه پرسش نمایش داده می‌شوند.");
                    b.form(f, null, m.getName());
                }
            }
        }
        for (var s : services) {
            external = true;
            Module source = definitions.get(s.getModuleId());
            b.line("منبع خدمت پیگیری", source == null ? s.getModuleId() : source.getName());
            b.line("خدمت", s.getService());
            b.line("ثبت‌کننده", b.person(s.getCreatedBy(), null));
            b.line("زمان ثبت خدمت", date(s.getCreatedAt()));
            b.line("زمان ارائه خدمت", date(s.getDate()));
            b.line("محل", s.getLocation());
            b.line("هزینه کل", s.getTotalCost());
            b.line("پرداخت بیمار", s.getUserPaid());
            b.line("پرداخت جهادی", s.getJahadiPaid());
            b.line("هزینه بیمارستان", s.getHospitalCost());
            b.line("شرح مراجعه", s.getComeDescription());
            b.line("شرح عدم مراجعه", s.getNotComingDescription());
            b.line("تعداد تماس مراجعه", s.getComeCallingCount());
            b.line("تعداد تماس عدم مراجعه", s.getNotComingCallingCount());
            for (var payment : safe(s.getPayments())) {
                b.line("تاریخ پرداخت", date(payment.getDate()));
                b.line("مبلغ پرداخت", payment.getAmount());
                b.line("شرح پرداخت", payment.getAction());
            }
            for (var call : safe(s.getCallHistories())) {
                b.line("نوبت تماس", call.getCounter());
                b.line("زمان تماس", date(call.getCreatedAt()));
                b.line("پاسخ تماس", call.getAnswered() == null ? null : call.getAnswered() ? "بله" : "خیر");
                b.line("شرح تماس", call.getDescription());
            }
            b.chunk();
        }
        if (!external) b.line("وضعیت", "ارجاع خارج یا پیگیری ثبت نشده است");
        b.chunk();
        return b.out.append("</body></html>").toString();
    }

    private void form(PatientForm f, SubModule sm, String source) {
        if (source != null) line("منبع", source);
        line("فرم", sm == null ? f.getSubModuleId() : sm.getName());
        line("ثبت‌کننده", person(f.getDoctorId(), null));
        line("زمان ثبت فرم", date(f.getCreatedAt()));
        Map<ObjectId, SimpleQuestion> questions = new HashMap<>();
        if (sm != null) collect(sm.getQuestions(), questions);

        for (var a : safe(f.getAnswers())) {
            SimpleQuestion q = questions.get(a.getQuestionId());
            Object value = a.getAnswer();
            line(
                    q == null ? "پاسخ ذخیره‌شده (" + a.getQuestionId() + ")" : q.getQuestion(),
                    answer(q, value));
            if (a.getDesc() != null) line("توضیح پاسخ", a.getDesc());
            if (a.getReason() != null) line("علت", a.getReason());
            if (a.getReport() != null) line("گزارش", a.getReport());
        }
        if (f.getExternalReferralTrackingStatus() != null)
            line("وضعیت پیگیری", f.getExternalReferralTrackingStatus().getFaTranslate());
        if (f.getExternalReferralTrackingStatusLastModifiedAt() != null)
            line("آخرین تغییر پیگیری", date(f.getExternalReferralTrackingStatusLastModifiedAt()));
        chunk();
    }

    private static Object answer(SimpleQuestion q, Object value) {
        if (value instanceof Collection<?>) {
            List<String> values = new ArrayList<>();
            for (Object item : (Collection<?>) value) values.add(String.valueOf(answer(q, item)));
            return String.join("، ", values);
        }
        if (q != null)
            for (var option : safe(q.getOptions()))
                if (Objects.equals(String.valueOf(option.getKey()), String.valueOf(value)))
                    return option.getValue();
        if (value instanceof Boolean) return (Boolean) value ? "بله" : "خیر";
        return value;
    }

    private static void collect(
            List<? extends Question> questions, Map<ObjectId, SimpleQuestion> into) {
        for (var q : safe(questions)) {
            if (q instanceof SimpleQuestion) into.put(q.getId(), (SimpleQuestion) q);
            else if (q instanceof GroupQuestion) collect(((GroupQuestion) q).getQuestions(), into);
            else if (q instanceof ListQuestion) collect(((ListQuestion) q).getQuestions(), into);
            else if (q instanceof MultiAnswerQuestion)
                collect(((MultiAnswerQuestion) q).getQuestions(), into);
            else if (q instanceof CheckListGroupQuestion)
                collect(((CheckListGroupQuestion) q).getQuestions(), into);
        }
    }

    private static SubModule findSubmodule(Module m, ObjectId id) {
        for (var sm : safe(m.getSubModules())) if (Objects.equals(sm.getId(), id)) return sm;
        return null;
    }

    private String person(ObjectId id, String snapshot) {
        return person(id == null ? null : id.toString(), snapshot);
    }

    private String person(String id, String snapshot) {
        User user = people.apply(id);
        String name =
                snapshot != null && !snapshot.isBlank()
                        ? snapshot
                        : user == null ? "نام در دسترس نیست" : user.getName();
        return name
                + (user != null && user.getField() != null && !user.getField().isBlank()
                ? " — رشته / تخصص موجود: " + user.getField()
                : "");
    }

    private void heading(String value) {
        out.append("<h2>").append(text(value)).append("</h2>");
    }

    private void line(String label, Object value) {
        if (patientGrid) {
            if (patientCells % 3 == 0) out.append("<tr>");
            out.append("<td><b>").append(text(label)).append(patientHeader ? ": </b>" : "</b><br/>").append(text(value)).append("</td>");
            if (++patientCells % 3 == 0) out.append("</tr>");
            return;
        }
        out.append("<p><b>").append(text(label)).append(": </b>").append(text(value)).append("</p>");
    }

    private void chunk() {
        out.append("<!--pdf-chunk-->");
    }

    public static String text(Object value) {
        return value == null || value.toString().isBlank()
                ? "—"
                : HtmlUtils.htmlEscape(value.toString()).replace("\r\n", "\n").replace("\n", "<br/>");
    }

    public static String date(LocalDateTime value) {
        return value == null ? null : Utility.convertUTCDateToJalali(value);
    }

    public static String date(String value) {
        if (value == null) return null;
        try {
            return date(value.endsWith("Z")
                ? LocalDateTime.ofInstant(java.time.Instant.parse(value), ZoneId.of("Asia/Tehran"))
                : LocalDateTime.parse(value));
        } catch (java.time.format.DateTimeParseException e) {
            return value;
        }
    }

    private static ObjectId objectId(String value) {
        return value != null && ObjectId.isValid(value) ? new ObjectId(value) : null;
    }

    private static boolean present(String value) {
        return value != null && !value.isBlank();
    }

    private static <T> List<T> safe(List<T> items) {
        return items == null ? Collections.emptyList() : items;
    }

    private static String logo(String name) {
        try (InputStream input = DentalReportPdfBuilder.class.getResourceAsStream("/pdf/" + name + ".png")) {
            if (input == null) throw new IllegalStateException("Missing dental PDF logo: " + name);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(input.readAllBytes());
        } catch (IOException e) {
            throw new IllegalStateException("Cannot load dental PDF logo", e);
        }
    }
}
