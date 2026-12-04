package app.asar.staff;

import org.json.*;

final class ReportsWorkflow {
  private final WorkspaceFragment ui;

  ReportsWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void staff() {
    ui.layout("کارنامه من", ui::accountTools, this::staff);
    ui.load(
        "/api/jahadgar/dashboard",
        false,
        value -> {
          JSONObject all = (JSONObject) value, active = all.optJSONObject("activeCartable");
          if (active != null)
            ui.text("مراجعات پذیرش‌شده توسط من: " + active.optInt("totalReceptedByMe"));
          JSONArray trips = all.optJSONArray("trips");
          if (trips == null || trips.length() == 0) ui.text("سابقه اردویی وجود ندارد");
          if (trips != null)
            for (int i = 0; i < trips.length(); i++) {
              JSONObject area = trips.getJSONObject(i);
              ui.text(
                  area.optString("name")
                      + " • "
                      + area.optString("tripName")
                      + "\n"
                      + area.optString("city")
                      + "\n"
                      + area.optString("role")
                      + " • "
                      + area.optString("status")
                      + "\n"
                      + area.optString("start")
                      + " تا "
                      + area.optString("end"));
              ui.button(
                  "ورود به منطقه • " + area.optString("name"),
                  () -> {
                    ui.model.area = area.optString("id");
                    ui.model.areaName = area.optString("name");
                    ui.model.owner = area.optBoolean("isOwner");
                    ui.model.repository.areaNames.put(ui.model.area, ui.model.areaName);
                    ui.openArea();
                  });
            }
        });
  }

  void dental(JSONObject module) {
    ui.layout("رصد دندانپزشکی", () -> ui.queue(module, false), () -> dental(module));
    ui.load(
        "/api/region/dental/" + ui.model.area + "/" + module.optString("moduleId") + "/dashboard",
        false,
        value -> {
          JSONObject data = (JSONObject) value;
          ui.text(
              "کل مراجعات: "
                  + data.optLong("total")
                  + "\nپذیرش‌شده: "
                  + data.optLong("received")
                  + "\nدر انتظار: "
                  + data.optLong("waiting"));
          JSONObject treatments = data.optJSONObject("patientsByAction");
          for (String type :
              new String[] {
                "RESTORATION",
                "SURGERY",
                "ROOT_CANAL",
                "SCALING",
                "FLUORIDE",
                "SSC",
                "PULPOTOMY",
                "SEALANT"
              })
            ui.text(
                ToothChart.label(type)
                    + " • "
                    + (treatments == null ? 0 : treatments.optLong(type))
                    + " نفر");
          JSONObject clinicians = data.optJSONObject("clinicians");
          if (clinicians != null)
            for (java.util.Iterator<String> it = clinicians.keys(); it.hasNext(); ) {
              JSONObject doctor = clinicians.getJSONObject(it.next());
              StringBuilder text =
                  new StringBuilder(doctor.optString("name"))
                      .append("\nمراجعان: ")
                      .append(doctor.optLong("patientCount"))
                      .append(" نفر");
              JSONObject counts = doctor.optJSONObject("patientsByAction");
              if (counts != null)
                for (java.util.Iterator<String> keys = counts.keys(); keys.hasNext(); ) {
                  String type = keys.next();
                  text.append("\n")
                      .append(ToothChart.label(type))
                      .append(": ")
                      .append(counts.optLong(type))
                      .append(" نفر");
                }
              ui.text(text.toString());
            }
        });
  }

  void area() {
    ui.layout("گزارش منطقه", ui::more, this::area);
    ui.button(
        "اکسل کامل خدمات منطقه",
        () -> ui.files.exportExcel("/api/region/module/getAreaReport/" + ui.model.area));
    ui.button(
        "اکسل نسخه‌ها و تحویل دارو",
        () -> ui.files.exportExcel("/api/region/module/getAreaPatientDrugReport/" + ui.model.area));
    ui.button(
        "اکسل موجودی داروی منطقه",
        () -> ui.files.exportExcel("/api/region/module/getAreaDrugReport/" + ui.model.area));
    ui.button("گزارش هر ماژول", this::modules);
    ui.button(
        "دریافت اکسل بیماران",
        () ->
            ui.files.exportExcel("/api/region/patient/get-patients-excel-report/" + ui.model.area));
    ui.load(
        "/api/region/manage/dashboard/" + ui.model.area,
        false,
        value -> {
          JSONObject data = (JSONObject) value;
          ui.text(
              "تعداد بیماران: "
                  + data.optLong("patients")
                  + "\nهمکاران آقا: "
                  + data.optLong("maleMembers")
                  + "\nهمکاران خانم: "
                  + data.optLong("femaleMembers")
                  + "\n"
                  + (data.optBoolean("finalized") ? "تنظیمات نهایی شده" : "تنظیمات نهایی نشده"));
        });
  }

  void modules() {
    ui.layout("گزارش ماژول‌ها", this::area, null);
    ui.load(
        "/api/region/module/getModulesInArea/" + ui.model.area,
        false,
        value -> {
          JSONArray modules = WorkspaceFragment.rows(value);
          for (int i = 0; i < modules.length(); i++) {
            JSONObject module = modules.getJSONObject(i);
            ui.button(
                "اکسل • " + module.optString("moduleName"),
                () ->
                    ui.files.exportExcel(
                        "/api/region/module/getAreaModuleReport/"
                            + ui.model.area
                            + "/"
                            + module.optString("moduleId")));
          }
        });
  }

  void attendance() {
    ui.layout("حضور و غیاب", ui::more, this::attendance);
    ui.load(
        "/api/region/manage/getPresenceList/" + ui.model.area,
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i), user = row.optJSONObject("user");
            if (user == null) continue;
            ui.text(user.optString("name"));
            ui.button(
                "ثبت ورود",
                () ->
                    ui.mutate(
                        "PUT",
                        "/api/region/manage/submitEntrance/"
                            + user.optString("id")
                            + "/"
                            + ui.model.area,
                        null,
                        this::attendance));
            JSONArray dates = row.optJSONArray("dates");
            if (dates != null)
              for (int j = 0; j < dates.length(); j++) {
                JSONObject date = dates.getJSONObject(j);
                ui.text(
                    "ورود: " + date.optString("entrance") + "\nخروج: " + date.optString("exit"));
                ui.button("اصلاح زمان ورود و خروج", () -> correction(user, date));
                if (date.isNull("exit"))
                  ui.button(
                      "ثبت خروج",
                      () ->
                          ui.mutate(
                              "PUT",
                              "/api/region/manage/updatePresenceList/"
                                  + user.optString("id")
                                  + "/"
                                  + ui.model.area
                                  + "?presenceListId="
                                  + date.optString("id"),
                              StaffApi.obj("justSetExit", true),
                              this::attendance));
              }
          }
        });
  }

  void correction(JSONObject user, JSONObject date) {
    try {
      new PatientWorkflow(ui)
          .editor(
              "اصلاح حضور • " + user.optString("name"),
              "PUT",
              "/api/region/manage/updatePresenceList/"
                  + user.optString("id")
                  + "/"
                  + ui.model.area
                  + "?presenceListId="
                  + date.optString("id"),
              StaffApi.obj(
                  "entrance",
                  StaffDates.millis(date.optString("entrance")),
                  "exit",
                  date.isNull("exit") ? JSONObject.NULL : StaffDates.millis(date.optString("exit")),
                  "justSetExit",
                  false),
              StaffApi.obj(
                  "entrance",
                  NativeEditor.field("زمان ورود", "datetime", true),
                  "exit",
                  NativeEditor.field("زمان خروج", "datetime", false)),
              this::attendance);
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }
}
