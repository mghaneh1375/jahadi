package app.asar.staff;

import android.widget.EditText;
import org.json.*;

final class PharmacyWorkflow {
  private final WorkspaceFragment ui;

  PharmacyWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  String area() {
    return ui.model.area;
  }

  void patient(JSONObject patient, String module) {
    ui.layout("داروها و نسخه", () -> ui.patient(patient), () -> patient(patient, module));
    ui.button("تجویز دارو / ثبت و تحویل", () -> search(patient, module));
    ui.button("داروهای منتخب من", () -> bookmarks(patient, module));
    ui.load(
        "/api/jahadgar/drug/listOfAdvices/" + area() + "?patientId=" + patient.optString("id"),
        false,
        result -> {
          JSONArray groups = WorkspaceFragment.rows(result);
          for (int i = 0; i < groups.length(); i++) {
            JSONArray drugs = groups.getJSONObject(i).optJSONArray("drugs");
            if (drugs == null) continue;
            for (int j = 0; j < drugs.length(); j++) {
              JSONObject drug = drugs.getJSONObject(j);
              ui.text(
                  drug.optString("drugName")
                      + "\nتعداد: "
                      + drug.optInt("suggestCount")
                      + "\n"
                      + drug.optString("amountOfUseFa")
                      + " • "
                      + drug.optString("howToUseFa")
                      + " • "
                      + drug.optString("useTimeFa")
                      + "\n"
                      + drug.optString("description")
                      + "\n"
                      + (drug.optBoolean("dedicated") ? "تحویل شده" : "تحویل نشده"));
              if (drug.optBoolean("dedicated"))
                ui.text(
                    "داروی تحویلی: "
                        + drug.optString("givenDrugName", drug.optString("drugName"))
                        + "\nتعداد تحویل: "
                        + drug.optInt("giveCount")
                        + "\n"
                        + drug.optString("giveDescription"));
              if (!drug.optBoolean("dedicated")
                  && drug.optString("doctorId").equals(ui.model.account))
                ui.button(
                    "حذف نسخه • " + drug.optString("drugName"),
                    () ->
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                                ui.requireContext())
                            .setMessage("این داروی تجویزشده حذف شود؟")
                            .setNegativeButton("انصراف", null)
                            .setPositiveButton(
                                "حذف",
                                (d, w) ->
                                    ui.mutate(
                                        "DELETE",
                                        "/api/jahadgar/drug/removeAdvice/" + drug.optString("id"),
                                        null,
                                        () -> patient(patient, module)))
                            .show());
              if (ui.model.permissions.optBoolean("pharmacy") && !drug.optBoolean("dedicated")) {
                ui.button("تحویل داروی جایگزین", () -> search(patient, module, drug));
                ui.button(
                    "تحویل • " + drug.optString("drugName"),
                    () -> {
                      try {
                        new PatientWorkflow(ui)
                            .editor(
                                "تحویل دارو",
                                "PUT",
                                "/api/jahadgar/drug/giveDrugToPatient/"
                                    + area()
                                    + "/"
                                    + drug.optString("id"),
                                StaffApi.obj(
                                    "amount", drug.optInt("suggestCount"), "description", ""),
                                StaffApi.obj(
                                    "amount",
                                    NativeEditor.field("تعداد تحویل", "number", true),
                                    "description",
                                    NativeEditor.field("توضیحات تحویل", "text", false)),
                                () -> patient(patient, module));
                      } catch (Exception e) {
                        new PatientWorkflow(ui).error(e);
                      }
                    });
              }
            }
          }
        });
  }

  void search(JSONObject patient, String module) {
    search(patient, module, null);
  }

  void search(JSONObject patient, String module, JSONObject advice) {
    ui.layout("انتخاب دارو", () -> patient(patient, module), null);
    EditText key = ui.input("نام دارو (حداقل ۳ حرف)", "", false);
    ui.button(
        "جستجو",
        () ->
            ui.load(
                "/api/region/drug/search/"
                    + area()
                    + "?key="
                    + StaffApi.query(key.getText().toString()),
                true,
                result -> {
                  JSONArray list = WorkspaceFragment.rows(result);
                  for (int i = 0; i < list.length(); i++) {
                    JSONObject drug = list.getJSONObject(i);
                    JSONObject info = drug.optJSONObject("drugInfo");
                    ui.button(
                        (info == null ? "دارو" : info.optString("name"))
                            + " • موجودی: "
                            + drug.optInt("reminder"),
                        () -> {
                          if (advice == null) prescribe(patient, module, drug);
                          else
                            try {
                              new PatientWorkflow(ui)
                                  .editor(
                                      "تحویل جایگزین • "
                                          + (info == null ? "دارو" : info.optString("name")),
                                      "PUT",
                                      "/api/jahadgar/drug/giveDrugToPatient/"
                                          + area()
                                          + "/"
                                          + advice.optString("id"),
                                      StaffApi.obj(
                                          "amount",
                                          advice.optInt("suggestCount"),
                                          "description",
                                          "",
                                          "drugId",
                                          catalogId(drug)),
                                      StaffApi.obj(
                                          "amount",
                                          NativeEditor.field("تعداد تحویل", "number", true),
                                          "description",
                                          NativeEditor.field("توضیح جایگزینی", "text", false)),
                                      () -> patient(patient, module));
                            } catch (Exception e) {
                              new PatientWorkflow(ui).error(e);
                            }
                        });
                  }
                }));
  }

  static JSONObject options(String label, JSONArray values) throws Exception {
    JSONArray converted = new JSONArray();
    for (int i = 0; i < values.length(); i++) {
      JSONObject v = values.getJSONObject(i);
      converted.put(StaffApi.obj("value", v.get("key"), "label", v.get("value")));
    }
    return StaffApi.obj("label", label, "options", converted);
  }

  static String catalogId(JSONObject drug) {
    JSONObject info = drug.optJSONObject("drugInfo");
    return info == null ? drug.optString("drugId") : info.optString("id");
  }

  void prescribe(JSONObject patient, String module, JSONObject drug) {
    prescription(patient, module, drug, StaffApi.obj("amount", 1, "description", ""), false);
  }

  void prescription(
      JSONObject patient, String module, JSONObject drug, JSONObject initial, boolean bookmark) {
    ui.layout("دستور مصرف", () -> search(patient, module), null);
    ui.task(
        () ->
            StaffApi.obj(
                "access",
                ui.model
                    .repository
                    .get("/api/region/user/staticAccesses/" + area(), true)
                    .get("value"),
                "amount",
                ui.model
                    .repository
                    .get("/api/public/getDrugAmountOfUseOptions", false)
                    .get("value"),
                "how",
                ui.model.repository.get("/api/public/getDrugHowToUseOptions", false).get("value"),
                "time",
                ui.model.repository.get("/api/public/getDrugUseTimeOptions", false).get("value")),
        result -> {
          JSONObject all = (JSONObject) result;
          boolean pharmacy = all.getJSONObject("access").optBoolean("pharmacy");
          String path =
              bookmark
                  ? "/api/jahadgar/drug/bookmark/" + catalogId(drug)
                  : "/api/jahadgar/drug/advice/"
                      + patient.optString("id")
                      + "/"
                      + (pharmacy ? "" : module + "/")
                      + drug.optString("id");
          JSONObject body = new JSONObject(initial.toString());
          JSONObject schema =
              StaffApi.obj(
                  "amount",
                  NativeEditor.field("تعداد", "number", true),
                  bookmark ? "amountOfUses" : "amountOfUse",
                  options("مقدار مصرف", all.getJSONArray("amount")),
                  bookmark ? "howToUses" : "howToUse",
                  options("روش مصرف", all.getJSONArray("how")),
                  bookmark ? "useTimes" : "useTime",
                  options("زمان مصرف", all.getJSONArray("time")),
                  "description",
                  NativeEditor.field("دستور پزشک", "text", false));
          if (bookmark) schema.remove("description");
          new PatientWorkflow(ui)
              .editor(
                  bookmark ? "ذخیره دارو در منتخب‌ها" : pharmacy ? "ثبت و تحویل دارو" : "ثبت نسخه",
                  bookmark ? "PUT" : "POST",
                  path,
                  body,
                  schema,
                  () -> patient(patient, module));
          if (!bookmark)
            ui.button(
                "ذخیره دستور مصرف در منتخب‌ها",
                () -> {
                  try {
                    JSONObject draft = ui.model.repository.drafts().optJSONObject("POST:" + path);
                    JSONObject current = draft == null ? body : draft.getJSONObject("body");
                    prescription(
                        patient,
                        module,
                        drug,
                        StaffApi.obj(
                            "amount",
                            current.opt("amount"),
                            "amountOfUses",
                            current.opt("amountOfUse"),
                            "howToUses",
                            current.opt("howToUse"),
                            "useTimes",
                            current.opt("useTime")),
                        true);
                  } catch (Exception e) {
                    new PatientWorkflow(ui).error(e);
                  }
                });
        });
  }

  static JSONObject bookmarkAdvice(JSONObject bookmark) {
    return StaffApi.obj(
        "amount",
        bookmark.opt("amount"),
        "amountOfUse",
        bookmark.opt("amountOfUse"),
        "howToUse",
        bookmark.opt("howToUse"),
        "useTime",
        bookmark.opt("useTime"),
        "description",
        "");
  }

  void bookmarks(JSONObject patient, String module) {
    ui.layout("داروهای منتخب", () -> patient(patient, module), () -> bookmarks(patient, module));
    ui.load(
        "/api/jahadgar/drug/bookmarks/" + area(),
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          if (list.length() == 0) ui.text("دارویی ذخیره نشده است");
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            ui.text(
                row.optString("drugName")
                    + "\n"
                    + row.optString("amountOfUseFa")
                    + " • "
                    + row.optString("howToUseFa")
                    + " • "
                    + row.optString("useTimeFa"));
            if (row.isNull("areaDrugId") || row.optString("areaDrugId").isEmpty())
              ui.text("این دارو در موجودی این اردو نیست؛ امکان تجویز ندارد");
            else
              ui.button(
                  "بررسی دستور مصرف برای بیمار",
                  () ->
                      prescription(
                          patient,
                          module,
                          StaffApi.obj(
                              "id", row.optString("areaDrugId"), "drugId", row.optString("drugId")),
                          bookmarkAdvice(row),
                          false));
            ui.button(
                "حذف از منتخب‌ها",
                () ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                            ui.requireContext())
                        .setMessage("این دارو از منتخب‌های شما حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton(
                            "حذف",
                            (d, w) ->
                                ui.mutate(
                                    "DELETE",
                                    "/api/jahadgar/drug/bookmark/" + row.optString("id"),
                                    null,
                                    () -> bookmarks(patient, module)))
                        .show());
          }
        });
  }
}
