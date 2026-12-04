package app.asar.staff;

import org.json.*;

final class NotesWorkflow {
  private static final String ROOT = "/api/public/note/";
  private final WorkspaceFragment ui;

  NotesWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void list(int page) {
    ui.layout("یادداشت‌های من", ui::more, () -> list(page));
    ui.button("یادداشت جدید", () -> edit(new JSONObject()));
    ui.load(
        ROOT + "list?pageIndex=" + page + "&pageSize=20",
        false,
        value -> {
          JSONArray notes = WorkspaceFragment.rows(value);
          if (notes.length() == 0) ui.text("یادداشتی ثبت نشده است");
          for (int i = 0; i < notes.length(); i++) {
            JSONObject note = notes.getJSONObject(i);
            ui.text(note.optString("title") + "\n" + note.optString("description"));
            ui.button("ویرایش • " + note.optString("title"), () -> edit(note));
            ui.button(
                "حذف یادداشت",
                () ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                            ui.requireContext())
                        .setMessage("این یادداشت حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton(
                            "حذف",
                            (d, w) ->
                                ui.mutate(
                                    "DELETE",
                                    ROOT + "remove/" + note.optString("id"),
                                    null,
                                    () -> list(page)))
                        .show());
          }
          if (page > 0) ui.button("صفحه قبل", () -> list(page - 1));
          if (notes.length() == 20) ui.button("صفحه بعد", () -> list(page + 1));
        });
  }

  void edit(JSONObject note) {
    try {
      boolean create = note.optString("id").isEmpty();
      String path = ROOT + (create ? "store" : "update/" + note.getString("id"));
      String key = (create ? "POST:" : "PUT:") + path;
      JSONObject body =
          StaffApi.obj(
              "title", note.optString("title"), "description", note.optString("description"));
      if (!create && !ui.model.repository.drafts().has(key))
        ui.model.repository.draft(
            key,
            StaffApi.obj(
                "body", body, "checkPath", ROOT + "get/" + note.getString("id"), "baseline", note));
      new PatientWorkflow(ui)
          .editor(
              create ? "یادداشت جدید" : "ویرایش یادداشت",
              create ? "POST" : "PUT",
              path,
              body,
              StaffApi.obj(
                  "title",
                  NativeEditor.field("عنوان", "text", true),
                  "description",
                  NativeEditor.field("متن یادداشت", "text", true)),
              () -> list(0));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }
}
