package app.asar.staff;

import android.widget.*;
import org.json.*;

final class PatientWorkflow {
  private final WorkspaceFragment ui;

  PatientWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  String area() {
    return ui.model.area;
  }

  static String draftKey(String method, String path, JSONObject body) {
    String key = method + ":" + path;
    if (path.startsWith(ExternalReferralWorkflow.ROOT) && body.has("formId"))
      key +=
          ":"
              + body.optString("areaId")
              + ":"
              + body.optString("patientId")
              + ":"
              + body.optString("formId");
    if (path.startsWith("/api/jahadgar/drug/addAllToDrugsList/"))
      key += ":" + body.optString("drugId");
    if (path.startsWith("/api/jahadgar/drug/giveDrugToPatient/"))
      key += ":" + body.optString("drugId", "original");
    if (path.startsWith("/api/jahadgar/equipment/addAllEquipmentsToArea/"))
      key += ":" + body.optString("equipmentId");
    if (path.startsWith("/api/region/dental/")
        && path.contains("/actions?")
        && body.optString("id").isEmpty())
      key += ":" + body.optString("type") + ":" + body.optString("tooth", "all");
    return key;
  }

  void lookup() {
    ui.layout("ثبت بیمار", () -> ui.patients("", 0), null);
    try {
      JSONObject schema =
          StaffApi.obj(
              "identifier",
              NativeEditor.field("کد ملی / شناسه اتباع", "text", true),
              "identifierType",
              NativeEditor.options("نوع شناسه", "NATIONAL_CODE", "کد ملی", "SRG", "شناسه اتباع"));
      NativeEditor editor = new NativeEditor(ui, new JSONObject(), schema);
      editor.render();
      ui.button(
          "جستجوی اطلاعات قبلی",
          () -> {
            try {
              JSONObject body = editor.read(true);
              ui.task(
                  () ->
                      ui.model.api.json(
                          "POST", "/api/region/patient/inquiryPatient/" + area(), body),
                  result -> {
                    if (result instanceof JSONObject) {
                      JSONObject patient = (JSONObject) result;
                      ui.layout("بیمار موجود", this::lookup, null);
                      ui.text(patient.optString("name"));
                      ui.button(
                          "افزودن به این اردو",
                          () ->
                              ui.mutate(
                                  "PUT",
                                  "/api/region/patient/addPatientToRegion/"
                                      + area()
                                      + "/"
                                      + patient.optString("id"),
                                  null,
                                  () -> ui.patients("", 0)));
                    } else create(body);
                  });
            } catch (Exception e) {
              error(e);
            }
          });
      ui.button(
          "ثبت اطلاعات بیمار جدید / پیش‌نویس",
          () -> {
            try {
              create(editor.read(true));
            } catch (Exception e) {
              error(e);
            }
          });
    } catch (Exception e) {
      error(e);
    }
  }

  void create(JSONObject identity) throws Exception {
    JSONObject schema =
        StaffApi.obj(
            "name",
            NativeEditor.field("نام و نام خانوادگی", "text", true),
            "fatherName",
            NativeEditor.field("نام پدر", "text", true),
            "phone",
            NativeEditor.field("شماره همراه", "text", true),
            "birthDate",
            NativeEditor.field("تاریخ تولد", "date", true),
            "sex",
            NativeEditor.options("جنسیت", "MALE", "آقا", "FEMALE", "خانم"),
            "insurance",
            insuranceOptions(),
            "job",
            NativeEditor.nullableText("شغل"));
    editor(
        "ثبت بیمار جدید",
        "PUT",
        "/api/region/patient/createPatientAndAddToRegion/" + area(),
        identity,
        schema,
        () -> ui.patients("", 0));
  }

  void editPatient(JSONObject patient) throws Exception {
    JSONObject body = new JSONObject();
    for (String key :
        new String[] {
          "name", "fatherName", "phone", "sex", "insurance", "identifier", "identifierType", "job"
        }) body.put(key, patient.opt(key));
    body.put("birthDate", StaffDates.patientBirthMillis(patient.optString("birthDate")));
    JSONObject schema =
        StaffApi.obj(
            "name",
            NativeEditor.field("نام و نام خانوادگی", "text", true),
            "fatherName",
            NativeEditor.field("نام پدر", "text", true),
            "phone",
            NativeEditor.field("شماره همراه", "text", true),
            "birthDate",
            NativeEditor.field("تاریخ تولد", "date", true),
            "sex",
            NativeEditor.options("جنسیت", "MALE", "آقا", "FEMALE", "خانم"),
            "insurance",
            insuranceOptions(),
            "identifier",
            NativeEditor.field("کد ملی / شناسه اتباع", "text", true),
            "identifierType",
            NativeEditor.options("نوع شناسه", "NATIONAL_CODE", "کد ملی", "SRG", "شناسه اتباع"),
            "job",
            NativeEditor.nullableText("شغل"));
    editor(
        "ویرایش اطلاعات بیمار",
        "PUT",
        "/api/region/patient/updatePatient/" + patient.optString("id") + "/" + area(),
        body,
        schema,
        () -> ui.patients("", 0));
  }

  void journey(JSONObject patient) {
    String path = "/api/region/patient/";
    ui.layout("مسیر مراجعات بیمار", () -> ui.patient(patient), () -> journey(patient));
    ui.button(
        "دریافت PDF مسیر مراجعات",
        () ->
            ui.files.exportPdf(
                path + "getPatientJourneyPdf/" + area() + "/" + patient.optString("id")));
    ui.load(
        path + "getPatientJourney/" + area() + "/" + patient.optString("id"),
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          if (list.length() == 0) ui.text("مراجعه‌ای ثبت نشده است");
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            ui.text(
                row.optString("moduleName")
                    + " • "
                    + row.optString("subModuleName")
                    + "\nپزشک: "
                    + row.optString("doctorName")
                    + "\nارجاع: "
                    + row.optString("referAt")
                    + "\nپذیرش: "
                    + row.optString("receptionAt")
                    + "\nثبت فرم: "
                    + row.optString("fillFormAt"));
          }
        });
  }

  void editor(
      String title,
      String method,
      String path,
      JSONObject initial,
      JSONObject schema,
      Runnable after)
      throws Exception {
    String key = draftKey(method, path, initial);
    JSONObject saved = ui.model.repository.drafts().optJSONObject(key);
    JSONObject body = saved == null ? initial : saved.getJSONObject("body");
    ui.layout(title, after, null);
    NativeEditor editor = new NativeEditor(ui, body, schema);
    editor.render();
    Runnable save =
        () -> {
          try {
            JSONObject current = ui.model.repository.drafts().optJSONObject(key);
            boolean uncertain = current != null && current.optBoolean("uncertain");
            ui.model.repository.draft(
                key,
                StaffApi.obj(
                    "title",
                    title,
                    "area",
                    NativeSubmission.area(path, body, area()),
                    "global",
                    NativeSubmission.global(path),
                    "native",
                    true,
                    "method",
                    method,
                    "path",
                    path,
                    "body",
                    editor.read(false),
                    "schema",
                    schema,
                    "uncertain",
                    uncertain));
          } catch (Exception e) {
            error(e);
          }
        };
    editor.changed = save;
    ui.watchInputs(save);
    save.run();
    if (saved != null && saved.optBoolean("uncertain"))
      ui.text(
          "نتیجه ارسال قبلی نامشخص است. ابتدا نتیجه را در سرور بررسی کنید؛ ارسال دوباره این"
              + " پیش‌نویس تا حذف آن متوقف است.");
    ui.button("بررسی اطلاعات جدید", after);
    ui.button("ذخیره پیش‌نویس", save);
    ui.button(
        "ثبت آنلاین",
        () -> {
          try {
            JSONObject prior = ui.model.repository.drafts().optJSONObject(key);
            if (prior != null && prior.optBoolean("uncertain"))
              throw new Exception("ابتدا نتیجه ارسال قبلی را بررسی کنید؛ ارسال تکراری متوقف شد");
            JSONObject value = editor.read(true);
            save.run();
            ui.task(
                () -> {
                  JSONObject access =
                      (JSONObject)
                          ui.model
                              .repository
                              .get(
                                  NativeSubmission.global(path)
                                      ? "/api/user/myInfo"
                                      : "/api/region/user/staticAccesses/" + area(),
                                  true)
                              .get("value");
                  JSONObject persisted = ui.model.repository.drafts().getJSONObject(key);
                  if (!persisted.optString("checkPath").isEmpty()) {
                    Object latest =
                        ui.model
                            .repository
                            .get(persisted.getString("checkPath"), true)
                            .get("value");
                    if (!latest.toString().equals(String.valueOf(persisted.opt("baseline"))))
                      throw new Exception("تنظیمات سرور تغییر کرده است؛ پیش‌نویس حفظ شد");
                  }
                  if (path.startsWith("/api/region/manage/completeArea/"))
                    AreaSetup.validate(value);
                  if (path.startsWith("/api/jahadgar/drug/advice/")) {
                    boolean dispensing =
                        path.substring("/api/jahadgar/drug/advice/".length()).split("/").length
                            == 2;
                    if (dispensing != access.optBoolean("pharmacy"))
                      throw new Exception(
                          "دسترسی داروخانه تغییر کرده است؛ ابتدا صفحه نسخه را دوباره باز کنید");
                  }
                  NativeSubmission request = NativeSubmission.prepare(path, value);
                  return DraftSubmission.run(
                      ui.model.repository,
                      key,
                      () -> ui.model.api.json(method, request.path, request.body));
                },
                v -> {
                  ui.model.repository.discard(key);
                  after.run();
                });
          } catch (Exception e) {
            error(e);
          }
        });
  }

  void refer(JSONObject patient) {
    refer(patient, "", false);
  }

  void refer(JSONObject patient, String fromModule, boolean trainer) {
    ui.layout("ارجاع به خدمات", () -> ui.patient(patient), null);
    ui.load(
        "/api/region/module/getModulesInArea/" + area(),
        false,
        result -> {
          JSONArray modules = WorkspaceFragment.rows(result);
          for (int i = 0; i < modules.length(); i++) {
            JSONObject module = modules.getJSONObject(i);
            ui.button(
                module.optString("moduleName"),
                () -> {
                  try {
                    editor(
                        "ارجاع • " + module.optString("moduleName"),
                        "PUT",
                        trainer
                            ? "/api/region/patient/addReferralForPatientByTrainer/"
                                + area()
                                + "/"
                                + module.optString("moduleId")
                                + "/"
                                + patient.optString("id")
                            : !fromModule.isEmpty()
                                ? "/api/region/patient/addReferralForPatient/"
                                    + area()
                                    + "/"
                                    + fromModule
                                    + "/"
                                    + module.optString("moduleId")
                                    + "/"
                                    + patient.optString("id")
                                : "/api/region/patient/addReferralForPatientByOwner/"
                                    + area()
                                    + "/"
                                    + patient.optString("id")
                                    + "/"
                                    + module.optString("moduleId"),
                        StaffApi.obj("desc", ""),
                        StaffApi.obj("desc", NativeEditor.field("شرح ارجاع", "text", false)),
                        () -> ui.patient(patient));
                  } catch (Exception e) {
                    error(e);
                  }
                });
          }
        });
  }

  void education(JSONObject patient) {
    try {
      editor(
          "وضعیت آموزش • " + patient.optString("name"),
          "PUT",
          "/api/region/patient/setPatientTrainStatus/" + area() + "/" + patient.optString("id"),
          StaffApi.obj("hasTrained", patient.optBoolean("trained")),
          StaffApi.obj("hasTrained", NativeEditor.field("آموزش انجام شده", "boolean", false)),
          () -> new DutyWorkflow(ui).queue("trainer", "", 0, ""));
      ui.button("فرم آموزش و بسته فرهنگی", () -> trainingForm(patient));
      ui.button("ارجاع به خدمات دیگر", () -> refer(patient, "", true));
    } catch (Exception e) {
      error(e);
    }
  }

  void trainingForm(JSONObject patient) {
    ui.layout("فرم آموزش بیمار", () -> education(patient), null);
    ui.load(
        "/api/region/patient/getPatientTrainFrom/" + area() + "/" + patient.optString("id"),
        false,
        value -> {
          JSONObject body = value instanceof JSONObject ? (JSONObject) value : new JSONObject();
          editor(
              "فرم آموزش • " + patient.optString("name"),
              "PUT",
              "/api/region/patient/setPatientTrainFrom/" + area() + "/" + patient.optString("id"),
              body,
              StaffApi.obj(
                  "height",
                  NativeEditor.field("قد (سانتی‌متر)", "number", true),
                  "weight",
                  NativeEditor.field("وزن (کیلوگرم)", "number", true),
                  "shepesh",
                  NativeEditor.options(
                      "وضعیت شپش", "NORMAL", "نرمال", "NIT", "نیت", "BALEGH", "شپش بالغ"),
                  "recvCulturePackage",
                  NativeEditor.field("بسته فرهنگی دریافت کرد", "boolean", false),
                  "recvShampoo",
                  NativeEditor.field("شامپو دریافت کرد", "boolean", false),
                  "description",
                  NativeEditor.field("توضیحات", "text", false)),
              () -> education(patient));
        });
  }

  static JSONObject insuranceOptions() {
    return NativeEditor.options(
        "بیمه",
        "NONE",
        "فاقد بیمه",
        "SALAMAT",
        "سلامت",
        "TAMIN",
        "تأمین اجتماعی",
        "MILITARY",
        "نیروهای مسلح",
        "TAKMIL",
        "تکمیلی");
  }

  void insurance(JSONObject patient) {
    try {
      editor(
          "بیمه • " + patient.optString("name"),
          "PUT",
          "/api/region/patient/setPatientInsuranceStatus/" + area() + "/" + patient.optString("id"),
          StaffApi.obj("insurance", patient.opt("insurance")),
          StaffApi.obj("insurance", insuranceOptions()),
          () -> new DutyWorkflow(ui).queue("insurance", "", 0, ""));
    } catch (Exception e) {
      error(e);
    }
  }

  void error(Exception e) {
    new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
        .setMessage(e.getMessage() == null ? "عملیات ناموفق بود" : e.getMessage())
        .setPositiveButton("بستن", null)
        .show();
  }
}
