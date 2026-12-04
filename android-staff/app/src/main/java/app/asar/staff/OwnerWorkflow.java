package app.asar.staff;

import android.widget.CheckBox;
import java.util.*;
import org.json.*;

final class OwnerWorkflow {
  private final WorkspaceFragment ui;

  OwnerWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  String area() {
    return ui.model.area;
  }

  void menu() {
    if (!ui.model.owner) return;
    ui.layout("مدیریت منطقه", ui::more, null);
    ui.navigation("تنظیمات محل و زمان اردو", () -> new AreaSetup(ui).open());
    ui.navigation(
        "اعضای اردو", () -> members("اعضای اردو", "members", "addMembers", "removeMember"));
    ui.navigation(
        "مسئولان پذیرش",
        () -> members("مسئولان پذیرش", "getDispatchers", "addDispatcher", "removeDispatcher"));
    ui.navigation(
        "مسئولان آموزش",
        () -> members("مسئولان آموزش", "getTrainers", "addTrainer", "removeTrainer"));
    ui.navigation(
        "مسئولان بیمه",
        () -> members("مسئولان بیمه", "getInsurancers", "addInsurancer", "removeInsurancer"));
    ui.navigation(
        "مسئولان داروخانه",
        () ->
            members(
                "مسئولان داروخانه",
                "getPharmacyManagers",
                "addPharmacyManager",
                "removePharmacyManager"));
    ui.navigation(
        "مسئولان تجهیزات",
        () ->
            members(
                "مسئولان تجهیزات",
                "getEquipmentManagers",
                "addEquipmentManager",
                "removeEquipmentManager"));
    ui.navigation(
        "مسئولان آزمایشگاه",
        () ->
            members(
                "مسئولان آزمایشگاه",
                "getLaboratoryManager",
                "addLaboratoryManager",
                "removeLaboratoryManager"));
    ui.navigation("تخصیص کاربران به ماژول‌ها", this::modules);
    ui.navigation(
        "شروع فعالیت منطقه",
        () ->
            confirm(
                "شروع فعالیت منطقه",
                "/api/region/manage/setStartRegionTime/" + area(),
                this::menu));
    ui.navigation(
        "پایان فعالیت منطقه",
        () ->
            confirm(
                "پایان فعالیت منطقه", "/api/region/manage/setEndRegionTime/" + area(), this::menu));
    ui.navigation(
        "نهایی‌سازی تنظیمات منطقه",
        () ->
            confirm(
                "نهایی‌سازی تنظیمات منطقه", "/api/region/manage/finalize/" + area(), this::menu));
    ui.navigation("وضعیت پذیرش", this::reception);
  }

  void confirm(String title, String path, Runnable after) {
    new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
        .setMessage(title + " انجام شود؟")
        .setNegativeButton("انصراف", null)
        .setPositiveButton("تأیید", (d, w) -> ui.mutate("PUT", path, null, after))
        .show();
  }

  void reception() {
    ui.layout("وضعیت پذیرش", this::menu, this::reception);
    ui.load(
        "/api/region/manage/get-reception-status/" + area(),
        true,
        value -> {
          JSONObject status = (JSONObject) value;
          ui.text(status.optBoolean("receptionStatus") ? "پذیرش متوقف است" : "پذیرش فعال است");
          ui.button(
              "تغییر وضعیت پذیرش",
              () ->
                  confirm(
                      "تغییر وضعیت پذیرش",
                      "/api/region/manage/toggle-reception-status/" + area(),
                      this::reception));
        });
  }

  void members(String title, String read, String add, String remove) {
    String root = "/api/region/manage_user/";
    ui.layout(title, this::menu, () -> members(title, read, add, remove));
    ui.button(
        "افزودن همکار",
        () ->
            ui.load(
                root + (add.equals("addMembers") ? "digestList" : "members/" + area()),
                false,
                value ->
                    selection(
                        title,
                        "PUT",
                        root + add + "/" + area(),
                        WorkspaceFragment.rows(value),
                        new JSONArray(),
                        "",
                        null,
                        () -> members(title, read, add, remove))));
    ui.load(
        root + read + "/" + area(),
        false,
        value -> {
          JSONArray users = WorkspaceFragment.rows(value);
          if (users.length() == 0) ui.text("همکاری ثبت نشده است");
          for (int i = 0; i < users.length(); i++) {
            JSONObject user = users.getJSONObject(i);
            ui.text(user.optString("name"));
            ui.button(
                "حذف • " + user.optString("name"),
                () ->
                    new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                            ui.requireContext())
                        .setMessage("این همکار از این دسترسی حذف شود؟")
                        .setNegativeButton("انصراف", null)
                        .setPositiveButton(
                            "حذف",
                            (d, w) ->
                                ui.mutate(
                                    "DELETE",
                                    root + remove + "/" + area() + "/" + user.optString("id"),
                                    null,
                                    () -> members(title, read, add, remove)))
                        .show());
          }
        });
  }

  void modules() {
    ui.layout("کاربران ماژول‌ها", this::menu, this::modules);
    ui.button("انتخاب ماژول‌های منطقه", this::configureModules);
    ui.load(
        "/api/region/module/getModulesInArea/" + area(),
        false,
        value -> {
          JSONArray modules = WorkspaceFragment.rows(value);
          for (int i = 0; i < modules.length(); i++) {
            JSONObject module = modules.getJSONObject(i);
            ui.button(module.optString("moduleName") + " • پزشکان", () -> assign(module, false));
            ui.button(module.optString("moduleName") + " • منشی‌ها", () -> assign(module, true));
            JSONArray secretaries = module.optJSONArray("secretaryUsers");
            if (secretaries != null)
              for (int j = 0; j < secretaries.length(); j++) {
                JSONObject secretary = secretaries.getJSONObject(j);
                ui.button(
                    "حذف منشی • "
                        + secretary.optString("name")
                        + " • "
                        + module.optString("moduleName"),
                    () ->
                        new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                                ui.requireContext())
                            .setMessage("این منشی از ماژول حذف شود؟")
                            .setNegativeButton("انصراف", null)
                            .setPositiveButton(
                                "حذف",
                                (d, w) ->
                                    ui.mutate(
                                        "DELETE",
                                        "/api/region/module/removeMemberFromSecretaries/"
                                            + area()
                                            + "/"
                                            + module.optString("id")
                                            + "/"
                                            + secretary.optString("id"),
                                        null,
                                        this::modules))
                            .show());
              }
          }
        });
  }

  void configureModules() {
    ui.layout("ماژول‌های منطقه", this::modules, null);
    ui.task(
        () ->
            StaffApi.obj(
                "catalog",
                ui.model.repository.get("/api/region/module/getAllModules", false).get("value"),
                "current",
                ui.model
                    .repository
                    .get("/api/region/module/getModulesInArea/" + area(), false)
                    .get("value")),
        value -> {
          JSONObject all = (JSONObject) value;
          JSONArray current = all.getJSONArray("current"), selected = new JSONArray();
          for (int i = 0; i < current.length(); i++)
            selected.put(current.getJSONObject(i).getString("moduleId"));
          selection(
              "انتخاب ماژول‌های منطقه",
              "PUT",
              "/api/region/module/setModules/" + area(),
              all.getJSONArray("catalog"),
              selected,
              "/api/region/module/getModulesInArea/" + area(),
              StaffApi.obj("modulesSnapshot", current),
              this::modules);
          ui.text(
              "ماژول‌های بدون علامت از تنظیمات منطقه حذف می‌شوند. تغییرات پس از بررسی ثبت آنلاین"
                  + " اعمال می‌شوند.");
        });
  }

  void assign(JSONObject module, boolean secretary) {
    ui.layout("انتخاب همکاران", this::modules, null);
    ui.load(
        "/api/region/manage_user/members/" + area(),
        false,
        value -> {
          JSONArray selected = new JSONArray();
          JSONArray current = module.optJSONArray(secretary ? "secretaryUsers" : "users");
          if (!secretary && current != null)
            for (int i = 0; i < current.length(); i++)
              selected.put(current.getJSONObject(i).getString("id"));
          String path =
              "/api/region/module/"
                  + (secretary ? "addSecretariesToModule/" : "setMembersToModule/")
                  + area()
                  + "/"
                  + module.optString("id");
          selection(
              module.optString("moduleName"),
              "PUT",
              path,
              WorkspaceFragment.rows(value),
              selected,
              secretary ? "" : "/api/region/module/getModulesInArea/" + area(),
              module,
              this::modules);
        });
  }

  void selection(
      String title,
      String method,
      String path,
      JSONArray candidates,
      JSONArray initial,
      String checkPath,
      JSONObject baseline,
      Runnable after)
      throws Exception {
    String key = method + ":" + path;
    JSONObject saved = ui.model.repository.drafts().optJSONObject(key);
    JSONArray selected = saved == null ? initial : saved.getJSONArray("selected");
    Set<String> ids = new LinkedHashSet<>();
    for (int i = 0; i < selected.length(); i++) ids.add(selected.getString(i));
    ui.layout(title, after, null);
    ui.text("موارد موردنظر را انتخاب کنید");
    List<CheckBox> boxes = new ArrayList<>();
    List<String> values = new ArrayList<>();
    for (int i = 0; i < candidates.length(); i++) {
      JSONObject user = candidates.getJSONObject(i);
      String id = user.getString("id");
      CheckBox box = new com.google.android.material.checkbox.MaterialCheckBox(ui.requireContext());
      box.setText(user.optString("name"));
      box.setChecked(ids.contains(id));
      boxes.add(box);
      values.add(id);
      ui.add(box);
    }
    Runnable save =
        () -> {
          try {
            JSONArray selection = new JSONArray();
            for (int i = 0; i < boxes.size(); i++)
              if (boxes.get(i).isChecked()) selection.put(values.get(i));
            ui.model.repository.draft(
                key,
                StaffApi.obj(
                    "title",
                    title,
                    "area",
                    area(),
                    "selection",
                    true,
                    "method",
                    method,
                    "path",
                    path,
                    "selected",
                    selection,
                    "candidates",
                    candidates,
                    "checkPath",
                    checkPath,
                    "baseline",
                    baseline));
          } catch (Exception e) {
            new PatientWorkflow(ui).error(e);
          }
        };
    for (CheckBox box : boxes) box.setOnCheckedChangeListener((b, v) -> save.run());
    ui.button("ذخیره پیش‌نویس", save);
    ui.button(
        "ثبت آنلاین",
        () -> {
          save.run();
          ui.task(
              () -> {
                ui.model.repository.get("/api/region/user/staticAccesses/" + area(), true);
                JSONObject draft = ui.model.repository.drafts().getJSONObject(key);
                if (!checkPath.isEmpty()) {
                  JSONArray latest =
                      (JSONArray) ui.model.repository.get(checkPath, true).get("value");
                  JSONObject expected = saved == null ? baseline : saved.getJSONObject("baseline");
                  if (expected.has("modulesSnapshot")) {
                    if (!latest
                        .toString()
                        .equals(expected.getJSONArray("modulesSnapshot").toString()))
                      throw new Exception("تنظیمات ماژول‌ها تغییر کرده‌اند؛ پیش‌نویس حفظ شد");
                  } else {
                    JSONObject found = null;
                    for (int i = 0; i < latest.length(); i++)
                      if (latest.getJSONObject(i).optString("id").equals(expected.optString("id")))
                        found = latest.getJSONObject(i);
                    if (found == null
                        || !String.valueOf(found.opt("users"))
                            .equals(String.valueOf(expected.opt("users"))))
                      throw new Exception(
                          "کاربران ماژول تغییر کرده‌اند؛ ابتدا داده‌های جدید را بررسی کنید");
                  }
                }
                return DraftSubmission.run(
                    ui.model.repository,
                    key,
                    () -> ui.model.api.json(method, path, draft.getJSONArray("selected")));
              },
              v -> {
                ui.model.repository.discard(key);
                after.run();
              });
        });
  }

  void resume(JSONObject d) throws Exception {
    selection(
        d.getString("title"),
        d.getString("method"),
        d.getString("path"),
        d.getJSONArray("candidates"),
        d.getJSONArray("selected"),
        d.optString("checkPath"),
        d.optJSONObject("baseline"),
        ui::drafts);
  }
}
