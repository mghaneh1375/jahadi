package app.asar.staff;

import org.json.*;

/**
 * Follow-up access is delegated separately from area ownership. The server checks every operation.
 */
final class ExternalReferralWorkflow {
  static final String ROOT = "/api/jahadgar/external_referrals/";
  private final WorkspaceFragment ui;
  private String area;

  ExternalReferralWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
    area = ui.model.area;
  }

  void open() {
    ui.layout("پیگیری ارجاعات خارج اردو", ui::more, this::open);
    ui.load(
        ROOT + "hasExternalReferralAccess",
        false,
        access -> {
          if (Boolean.TRUE.equals(access)) list(0);
          else ui.text("دسترسی پیگیری ارجاعات برای شما واگذار نشده است");
        });
  }

  void list(int page) {
    if (area.isEmpty()) {
      chooseArea();
      return;
    }
    ui.layout("پیگیری ارجاعات خارج اردو", ui::more, () -> list(page));
    ui.button("تغییر منطقه پیگیری", this::chooseArea);
    ui.button("دریافت گزارش اکسل", () -> ui.files.exportExcel(ROOT + "report/" + area));
    ui.load(
        ROOT
            + "getExternalReferrals/"
            + area
            + "?pageIndex="
            + page
            + "&pageSize=20&needTotalSize=true",
        false,
        value -> {
          JSONObject data = (JSONObject) value;
          JSONArray patients = data.getJSONArray("patients");
          if (patients.length() == 0) ui.text("ارجاعی ثبت نشده است");
          for (int i = 0; i < patients.length(); i++) {
            JSONObject patient = patients.getJSONObject(i);
            ui.button(patient.optString("name"), () -> patient(patient));
          }
          if (page > 0) ui.button("صفحه قبل", () -> list(page - 1));
          if ((page + 1L) * 20 < data.optLong("totalSize"))
            ui.button("صفحه بعد", () -> list(page + 1));
        });
  }

  void chooseArea() {
    DelegatedAreas.choose(
        ui,
        ui::more,
        selected -> {
          area = selected.optString("id");
          list(0);
        });
  }

  void patient(JSONObject patient) {
    ui.layout(patient.optString("name") + " • ارجاعات", () -> list(0), () -> patient(patient));
    ui.load(
        ROOT + "getPatientExternalReferrals/" + area + "/" + patient.optString("id"),
        false,
        value -> {
          JSONArray forms = WorkspaceFragment.rows(value);
          if (forms.length() == 0) ui.text("ارجاعی وجود ندارد");
          for (int i = 0; i < forms.length(); i++) {
            JSONObject form = forms.getJSONObject(i);
            ui.text(
                form.optString("referredFrom")
                    + " ← "
                    + form.optString("referredTo")
                    + "\n"
                    + form.optString("reason")
                    + "\nپزشک: "
                    + form.optString("doctor")
                    + "\n"
                    + form.optString("createdAt")
                    + "\nوضعیت: "
                    + form.optString("status"));
            ui.button(
                "تغییر وضعیت پیگیری",
                () ->
                    edit(
                        "وضعیت پیگیری",
                        ROOT + "setPatientExternalReferralsTrackingStatus",
                        identity(patient, form),
                        StaffApi.obj(
                            "status",
                            NativeEditor.options(
                                "وضعیت",
                                "NOT_COMP_DOC",
                                "نقص مدارک",
                                "USER_NOT_TRACK",
                                "عدم پیگیری بیمار",
                                "SURGERY",
                                "جراحی و بستری",
                                "RAPID_SERV",
                                "خدمات سرپایی")),
                        () -> patient(patient)));
            ui.button("خدمات و سوابق پیگیری", () -> services(patient, form));
          }
        });
  }

  JSONObject identity(JSONObject patient, JSONObject form) {
    return StaffApi.obj(
        "areaId", area, "patientId", patient.optString("id"), "formId", form.optString("formId"));
  }

  String context(JSONObject patient, JSONObject form) {
    return area + "/" + patient.optString("id") + "/" + form.optString("formId");
  }

  void edit(String title, String path, JSONObject body, JSONObject schema, Runnable after) {
    try {
      new PatientWorkflow(ui).editor(title, "PUT", path, body, schema, after);
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  static JSONObject serviceSchema() {
    return StaffApi.obj(
        "service",
        NativeEditor.field("نوع خدمت", "text", true),
        "location",
        NativeEditor.field("محل خدمت", "text", true),
        "date",
        NativeEditor.field("تاریخ خدمت", "date", true),
        "totalCost",
        NativeEditor.field("هزینه کل (ریال)", "number", true),
        "userPaid",
        NativeEditor.field("پرداخت بیمار (ریال)", "number", true),
        "jahadiPaid",
        NativeEditor.field("پرداخت جهادی (ریال)", "number", true),
        "hospitalCost",
        NativeEditor.field("هزینه کسرشده مرکز (ریال)", "number", true),
        "comeDescription",
        NativeEditor.nullableText("شرح مراجعه"),
        "notComingDescription",
        NativeEditor.nullableText("علت عدم مراجعه"),
        "comeCallingCount",
        NativeEditor.field("تعداد تماس برای مراجعه", "number", false),
        "notComingCallingCount",
        NativeEditor.field("تعداد تماس برای عدم مراجعه", "number", false));
  }

  void services(JSONObject patient, JSONObject form) {
    ui.layout("خدمات پیگیری", () -> patient(patient), () -> services(patient, form));
    ui.button(
        "افزودن خدمت",
        () ->
            edit(
                "ثبت خدمت خارج اردو",
                ROOT + "addPatientExternalReferralsService",
                identity(patient, form),
                serviceSchema(),
                () -> services(patient, form)));
    ui.load(
        ROOT + "getPatientExternalReferralsServices/" + context(patient, form),
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          if (list.length() == 0) ui.text("خدمتی ثبت نشده است");
          for (int i = 0; i < list.length(); i++) {
            JSONObject service = list.getJSONObject(i);
            ui.text(
                service.optString("service")
                    + "\n"
                    + service.optString("location")
                    + " • "
                    + service.optString("date")
                    + "\nهزینه کل: "
                    + service.optLong("totalCost")
                    + " ریال\nپرداخت بیمار: "
                    + service.optLong("userPaid")
                    + "\nپرداخت جهادی: "
                    + service.optLong("jahadiPaid")
                    + "\nهزینه مرکز: "
                    + service.optLong("hospitalCost")
                    + "\n"
                    + service.optString("comeDescription")
                    + "\n"
                    + service.optString("notComingDescription"));
            ui.button("پرداخت‌ها و تماس‌ها", () -> history(patient, form, service));
            remove(
                "حذف خدمت",
                ROOT
                    + "removePatientExternalReferralsService/"
                    + context(patient, form)
                    + "/"
                    + service.optString("id"),
                () -> services(patient, form));
          }
        });
  }

  void history(JSONObject patient, JSONObject form, JSONObject service) {
    ui.layout(
        service.optString("service"), () -> services(patient, form), () -> services(patient, form));
    String context = context(patient, form) + "/" + service.optString("id");
    ui.button(
        "ثبت پرداخت",
        () ->
            edit(
                "ثبت سابقه پرداخت",
                ROOT + "addPatientExternalReferralsServicesFinanceHistory/" + context,
                new JSONObject(),
                StaffApi.obj(
                    "action",
                    NativeEditor.field("اقدام انجام‌شده", "text", true),
                    "cardNo",
                    NativeEditor.field("شماره کارت ۱۶ رقمی", "text", true),
                    "amount",
                    NativeEditor.field("مبلغ (ریال)", "number", true),
                    "date",
                    NativeEditor.field("تاریخ پرداخت", "date", true)),
                () -> services(patient, form)));
    JSONArray payments = service.optJSONArray("payments");
    ui.text("سوابق پرداخت");
    if (payments != null)
      for (int i = 0; i < payments.length(); i++) {
        JSONObject row = payments.optJSONObject(i);
        if (row == null) continue;
        ui.text(
            row.optString("action")
                + "\n"
                + row.optLong("amount")
                + " ریال • "
                + row.optString("date")
                + "\n"
                + row.optString("cardNo"));
        remove(
            "حذف پرداخت",
            ROOT
                + "removePatientExternalReferralsServicesFinanceHistory/"
                + context
                + "/"
                + row.optString("id"),
            () -> services(patient, form));
      }
    ui.button(
        "ثبت تماس",
        () ->
            edit(
                "ثبت سابقه تماس",
                ROOT + "addPatientExternalReferralsServicesCallHistory/" + context,
                StaffApi.obj("counter", 1, "answered", false),
                StaffApi.obj(
                    "description",
                    NativeEditor.nullableText("شرح تماس"),
                    "answered",
                    NativeEditor.field("پاسخ داده شد", "boolean", false),
                    "counter",
                    NativeEditor.field("تعداد تماس", "number", true)),
                () -> services(patient, form)));
    JSONArray calls = service.optJSONArray("callHistories");
    ui.text("سوابق تماس");
    if (calls != null)
      for (int i = 0; i < calls.length(); i++) {
        JSONObject row = calls.optJSONObject(i);
        if (row == null) continue;
        ui.text(
            (row.optBoolean("answered") ? "پاسخ داده شد" : "بدون پاسخ")
                + " • تعداد: "
                + row.optInt("counter")
                + "\n"
                + row.optString("description"));
        remove(
            "حذف تماس",
            ROOT
                + "removePatientExternalReferralsServicesCallHistory/"
                + context
                + "/"
                + row.optString("id"),
            () -> services(patient, form));
      }
  }

  void remove(String title, String path, Runnable after) {
    ui.button(
        title,
        () ->
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
                .setMessage(title + " انجام شود؟")
                .setNegativeButton("انصراف", null)
                .setPositiveButton("حذف", (d, w) -> ui.mutate("DELETE", path, null, after))
                .show());
  }
}
