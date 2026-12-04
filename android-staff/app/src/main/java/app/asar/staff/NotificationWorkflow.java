package app.asar.staff;

import org.json.*;

final class NotificationWorkflow {
  private final WorkspaceFragment ui;

  NotificationWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void list(int page, boolean manage) {
    String path =
        manage ? "/api/notification/list/" + ui.model.area : "/api/notification/user-notifications";
    ui.layout(manage ? "اعلان‌های منطقه" : "اعلان‌های من", ui::more, () -> list(page, manage));
    if (manage && ui.model.owner) ui.button("اعلان جدید", () -> edit(new JSONObject()));
    ui.load(
        path + "?page=" + page + "&size=20",
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            ui.text(item.optString("title") + "\n" + item.optString("description"));
            if (!manage)
              ui.button(
                  "خوانده شد",
                  () ->
                      ui.mutate(
                          "POST",
                          "/api/notification/" + item.optString("id") + "/seen",
                          null,
                          () -> list(page, false)));
            else {
              ui.button("ویرایش اعلان", () -> edit(item));
              ui.button(
                  "حذف اعلان",
                  () ->
                      new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                              ui.requireContext())
                          .setMessage("این اعلان حذف شود؟")
                          .setNegativeButton("انصراف", null)
                          .setPositiveButton(
                              "حذف",
                              (d, w) ->
                                  ui.mutate(
                                      "DELETE",
                                      "/api/notification/" + item.optString("id"),
                                      null,
                                      () -> list(page, true)))
                          .show());
            }
          }
          if (list.length() == 20) ui.button("صفحه بعد", () -> list(page + 1, manage));
          if (page > 0) ui.button("صفحه قبل", () -> list(page - 1, manage));
        });
  }

  void edit(JSONObject item) {
    try {
      JSONObject body =
          StaffApi.obj(
              "title",
              item.optString("title"),
              "description",
              item.optString("description"),
              "type",
              item.optString("type"));
      JSONObject schema =
          StaffApi.obj(
              "title",
              NativeEditor.field("عنوان", "text", true),
              "description",
              NativeEditor.field("متن اعلان", "text", true),
              "type",
              NativeEditor.options(
                  "روش ارسال", "SITE", "اعلان در برنامه و سایت", "SMS", "پیامک به اعضا"));
      new PatientWorkflow(ui)
          .editor(
              "اعلان منطقه",
              item.optString("id").isEmpty() ? "POST" : "PUT",
              "/api/notification/"
                  + (item.optString("id").isEmpty() ? ui.model.area : item.optString("id")),
              body,
              schema,
              () -> list(0, true));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }
}
