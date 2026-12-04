package app.asar.staff;

import java.util.Iterator;
import org.json.*;

final class DownloadWorkflow {
  private final WorkspaceFragment ui;

  DownloadWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void open() {
    ui.layout("دریافت‌ها و فضای ذخیره‌سازی", ui::more, this::open);
    ui.task(
        () ->
            StaffApi.obj(
                "summary",
                ui.model.repository.cacheSummary(),
                "patients",
                ui.model.repository.downloads()),
        value -> {
          JSONObject all = (JSONObject) value;
          render(all.getJSONObject("summary"), all.getJSONObject("patients"));
        });
  }

  void render(JSONObject size, JSONObject patients) {
    ui.text(
        "صفحات و فایل‌های ذخیره‌شده: "
            + size.optInt("entries")
            + "\nحجم داده‌ها: "
            + String.format(java.util.Locale.US, "%.1f", size.optLong("bytes") / 1048576d)
            + " مگابایت\nپرونده‌های دریافت‌شده: "
            + size.optInt("patients"));
    ui.text(
        "پیش‌نویس‌ها جداگانه نگهداری می‌شوند. حذف دریافت‌ها، پیش‌نویس‌ها و پیوست‌های ارسال‌نشده را"
            + " حذف نمی‌کند.");
    for (Iterator<String> it = patients.keys(); it.hasNext(); ) {
      String id = it.next();
      JSONObject patient = patients.optJSONObject(id);
      ui.text(
          patient.optString("name")
              + " • "
              + patient.optString("areaName")
              + "\nآخرین دریافت: "
              + StaffDates.date(
                  java.time.Instant.ofEpochMilli(patient.optLong("fetchedAt")).toString()));
      ui.button(
          "تازه‌سازی این پرونده",
          () -> {
            if (!patient.optString("area").equals(ui.model.area)) {
              new PatientWorkflow(ui).error(new Exception("ابتدا اردوی مربوط را انتخاب کنید"));
              return;
            }
            ui.downloadPatient(patient.optString("patient"), patient.optString("name"));
          });
      confirm(
          "حذف دریافت • " + patient.optString("name"),
          () -> {
            ui.model.repository.removeDownload(id);
            return true;
          });
    }
    confirm(
        "حذف تصاویر و گزارش‌های دریافت‌شده",
        () -> {
          ui.model.repository.clearDocuments();
          return true;
        });
    confirm(
        "پاک کردن همه داده‌های دریافتی",
        () -> {
          ui.model.repository.clearReads();
          return true;
        });
  }

  void confirm(String title, WorkspaceFragment.Work work) {
    ui.button(
        title,
        () ->
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
                .setMessage(title + " انجام شود؟")
                .setNegativeButton("انصراف", null)
                .setPositiveButton("حذف", (d, w) -> ui.task(work, value -> open()))
                .show());
  }
}
