package app.asar.staff;

import org.json.*;

final class LaboratoryWorkflow {
  static final String ROOT = "/api/region/experiment/";
  static final String BOOKMARKS = "/api/jahadgar/experiment/bookmarks";
  private final WorkspaceFragment ui;

  LaboratoryWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void patient(JSONObject patient, String module) {
    String area = ui.model.area;
    String root = ROOT;
    ui.layout("درخواست‌های آزمایش", () -> ui.patient(patient), () -> patient(patient, module));
    ui.button(
        "درخواست یک یا چند آزمایش",
        () ->
            ui.load(
                root + "list",
                false,
                value -> {
                  try {
                    batch(
                        patient,
                        module,
                        StaffApi.obj("experiments", new JSONArray(), "description", ""),
                        (JSONArray) value,
                        false);
                  } catch (Exception e) {
                    new PatientWorkflow(ui).error(e);
                  }
                }));
    ui.button("آزمایش‌های منتخب من", () -> bookmarks(patient, module));
    ui.button("آزمایش‌های همه بخش‌های این بیمار", () -> all(patient, module));
    ui.load(
        root + "getExperiments/" + area + "/" + module + "/" + patient.optString("id"),
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            ui.text(
                row.optString("experimentFa", row.optString("experiment"))
                    + "\n"
                    + row.optString("description"));
            ui.button(
                "ذخیره در منتخب‌ها",
                () ->
                    ui.load(
                        ROOT + "list",
                        false,
                        catalog ->
                            batch(
                                patient,
                                module,
                                StaffApi.obj(
                                    "experiments",
                                    new JSONArray().put(row.getString("experiment")),
                                    "description",
                                    row.optString("description")),
                                (JSONArray) catalog,
                                true)));
            ui.button(
                "حذف درخواست",
                () ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                            ui.requireContext())
                        .setMessage("این درخواست حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton(
                            "حذف",
                            (d, w) ->
                                ui.mutate(
                                    "DELETE",
                                    root
                                        + "removeExperiment/"
                                        + area
                                        + "/"
                                        + module
                                        + "/"
                                        + patient.optString("id")
                                        + "/"
                                        + row.optString("id"),
                                    null,
                                    () -> patient(patient, module)))
                        .show());
          }
        });
  }

  void all(JSONObject patient, String module) {
    ui.layout("آزمایش‌های تمام بخش‌ها", () -> patient(patient, module), () -> all(patient, module));
    ui.task(
        () ->
            StaffApi.obj(
                "catalog",
                ui.model.repository.get(ROOT + "list", false).get("value"),
                "rows",
                ui.model
                    .repository
                    .get(
                        ROOT
                            + "getAllExperimentsOfPatient/"
                            + ui.model.area
                            + "/"
                            + patient.optString("id"),
                        false)
                    .get("value")),
        value -> {
          JSONObject all = (JSONObject) value;
          JSONArray rows = all.getJSONArray("rows"), catalog = all.getJSONArray("catalog");
          if (rows.length() == 0) ui.text("آزمایشی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String label = row.optString("experiment");
            for (int j = 0; j < catalog.length(); j++)
              if (catalog.getJSONObject(j).optString("key").equals(label)) {
                label = catalog.getJSONObject(j).optString("value");
                break;
              }
            ui.text(
                label
                    + "\n"
                    + row.optString("description")
                    + "\nبخش: "
                    + row.optString("moduleName")
                    + " • پزشک: "
                    + row.optString("doctor"));
          }
        });
  }

  static JSONObject schema(JSONArray catalog) throws Exception {
    JSONObject choices = PharmacyWorkflow.options("خدمات آزمایشگاه", catalog);
    choices.put("kind", "multiselect").put("required", true);
    return StaffApi.obj(
        "experiments",
        choices,
        "description",
        NativeEditor.field("علت درخواست (حداکثر ۵۰۰ حرف)", "text", false));
  }

  void batch(
      JSONObject patient, String module, JSONObject initial, JSONArray catalog, boolean bookmark) {
    try {
      String path =
          bookmark
              ? BOOKMARKS
              : ROOT
                  + "suggestExperiments/"
                  + ui.model.area
                  + "/"
                  + module
                  + "/"
                  + patient.optString("id");
      new PatientWorkflow(ui)
          .editor(
              bookmark ? "ذخیره مجموعه آزمایش در منتخب‌ها" : "درخواست مجموعه آزمایش",
              "POST",
              path,
              initial,
              schema(catalog),
              () -> patient(patient, module));
      if (!bookmark)
        ui.button(
            "ذخیره این مجموعه در منتخب‌ها",
            () -> {
              JSONObject draft = ui.model.repository.drafts().optJSONObject("POST:" + path);
              batch(
                  patient,
                  module,
                  draft == null ? initial : draft.optJSONObject("body"),
                  catalog,
                  true);
            });
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void bookmarks(JSONObject patient, String module) {
    ui.layout("آزمایش‌های منتخب", () -> patient(patient, module), () -> bookmarks(patient, module));
    ui.load(
        BOOKMARKS,
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          if (list.length() == 0) ui.text("مجموعه‌ای ذخیره نشده است");
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            JSONArray labels = row.optJSONArray("experimentLabels");
            ui.text(
                (labels == null ? "مجموعه آزمایش" : labels.join(" • ").replace("\"", ""))
                    + "\n"
                    + row.optString("description"));
            ui.button(
                "انتخاب و بررسی برای این بیمار",
                () ->
                    ui.load(
                        ROOT + "list",
                        false,
                        catalog ->
                            batch(
                                patient,
                                module,
                                StaffApi.obj(
                                    "experiments",
                                    row.getJSONArray("experiments"),
                                    "description",
                                    row.optString("description")),
                                (JSONArray) catalog,
                                false)));
            ui.button(
                "حذف مجموعه منتخب",
                () ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                            ui.requireContext())
                        .setMessage("این مجموعه از منتخب‌های شما حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton(
                            "حذف",
                            (d, w) ->
                                ui.mutate(
                                    "DELETE",
                                    BOOKMARKS + "/" + row.optString("id"),
                                    null,
                                    () -> bookmarks(patient, module)))
                        .show());
          }
        });
  }
}
