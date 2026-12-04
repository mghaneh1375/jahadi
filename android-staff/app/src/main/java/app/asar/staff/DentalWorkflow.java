package app.asar.staff;

import org.json.*;

final class DentalWorkflow {
  private final WorkspaceFragment ui;

  DentalWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void choose(String path, JSONObject record, Integer tooth, Runnable back) {
    ui.layout(tooth == null ? "اقدام برای همه دندان‌ها" : "اقدام برای دندان " + tooth, back, null);
    if (record.isNull("consentAt")) {
      ui.text("ابتدا رضایت بیمار باید ثبت شود");
      return;
    }
    String[] types =
        tooth == null
            ? new String[] {"SCALING", "FLUORIDE"}
            : "CHILD".equals(record.optString("dentition"))
                ? new String[] {"RESTORATION", "SURGERY", "SSC", "PULPOTOMY", "SEALANT"}
                : new String[] {"RESTORATION", "SURGERY", "ROOT_CANAL"};
    for (String type : types)
      ui.button(
          ToothChart.label(type),
          () ->
              action(
                  path,
                  record,
                  StaffApi.obj(
                      "type",
                      type,
                      "tooth",
                      tooth == null ? JSONObject.NULL : tooth,
                      "done",
                      false),
                  back));
  }

  void action(String path, JSONObject record, JSONObject input, Runnable back) {
    try {
      JSONObject body = new JSONObject(input.toString());
      JSONObject schema =
          StaffApi.obj(
              "done",
              NativeEditor.field("اقدام انجام شده است", "boolean", false),
              "notes",
              NativeEditor.field("توضیحات", "text", false));
      String type = body.optString("type");
      if (type.equals("RESTORATION")) {
        schema.put(
            "material",
            NativeEditor.options("ماده ترمیم", "COMPOSITE", "کامپوزیت", "AMALGAM", "آمالگام"));
        schema.put("surfaces", NativeEditor.field("تعداد سطح (۱ تا ۵)", "number", true));
      }
      if (type.equals("ROOT_CANAL"))
        schema.put("canals", NativeEditor.field("تعداد کانال (۱ تا ۳)", "number", true));
      if (type.equals("SURGERY"))
        schema.put(
            "surgeryType",
            NativeEditor.options(
                "نوع جراحی",
                "SOFT_IMPACTED",
                "نهفته بافت نرم",
                "HARD_IMPACTED",
                "نهفته بافت سخت",
                "ERUPTED",
                "رویش‌یافته"));
      String endpoint =
          path
              + "/actions"
              + (body.optString("id").isEmpty() ? "" : "/" + body.optString("id"))
              + "?version="
              + record.optLong("version");
      new PatientWorkflow(ui)
          .editor(
              ToothChart.label(type),
              body.optString("id").isEmpty() ? "POST" : "PUT",
              endpoint,
              body,
              schema,
              back);
      if (!body.optString("id").isEmpty())
        ui.button(
            "حذف اقدام",
            () ->
                new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                        ui.requireContext())
                    .setMessage("این اقدام حذف شود؟")
                    .setNegativeButton("انصراف", null)
                    .setPositiveButton("حذف", (d, w) -> ui.mutate("DELETE", endpoint, null, back))
                    .show());
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }
}
