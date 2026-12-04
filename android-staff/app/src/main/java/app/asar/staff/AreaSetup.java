package app.asar.staff;

import org.json.*;

final class AreaSetup {
  private final WorkspaceFragment ui;

  AreaSetup(WorkspaceFragment ui) {
    this.ui = ui;
  }

  String path() {
    return "/api/region/manage/completeArea/" + ui.model.area;
  }

  String key() {
    return "PUT:" + path();
  }

  void open() {
    ui.layout("تنظیمات منطقه", () -> new OwnerWorkflow(ui).menu(), this::open);
    JSONObject saved = ui.model.repository.drafts().optJSONObject(key());
    if (saved != null) {
      try {
        show(saved);
      } catch (Exception e) {
        new PatientWorkflow(ui).error(e);
      }
      return;
    }
    ui.task(
        () -> {
          JSONObject baseline =
              (JSONObject)
                  ui.model
                      .repository
                      .get("/api/region/manage/getAreaCompleteInfo/" + ui.model.area, false)
                      .get("value");
          JSONArray orgs =
              (JSONArray) ui.model.repository.get("/api/public/getCoOrgs", false).get("value");
          JSONArray cities =
              baseline.isNull("stateId")
                  ? new JSONArray()
                  : (JSONArray)
                      ui.model
                          .repository
                          .get("/api/public/getCities/" + baseline.getString("stateId"), false)
                          .get("value");
          return StaffApi.obj("baseline", baseline, "orgs", orgs, "cities", cities);
        },
        value -> {
          JSONObject data = (JSONObject) value,
              baseline = data.getJSONObject("baseline"),
              body = new JSONObject();
          for (String field :
              new String[] {
                "cityId",
                "dailyStartAt",
                "dailyEndAt",
                "lat",
                "lng",
                "serialPrefix",
                "coOrg",
                "userAccesses"
              }) body.put(field, baseline.opt(field));
          body.put("startAt", StaffDates.patientBirthMillis(baseline.optString("startAt")));
          body.put("endAt", StaffDates.patientBirthMillis(baseline.optString("endAt")));
          JSONObject schema =
              StaffApi.obj(
                  "cityId",
                  cityOptions(data.getJSONArray("cities")),
                  "startAt",
                  NativeEditor.field("روز شروع", "date", true),
                  "endAt",
                  NativeEditor.field("روز پایان", "date", true),
                  "dailyStartAt",
                  NativeEditor.field("شروع روزانه (HH:mm)", "time", true),
                  "dailyEndAt",
                  NativeEditor.field("پایان روزانه (HH:mm)", "time", true),
                  "lat",
                  NativeEditor.field("عرض جغرافیایی", "decimal", true),
                  "lng",
                  NativeEditor.field("طول جغرافیایی", "decimal", true),
                  "serialPrefix",
                  NativeEditor.field("پیشوند شماره پرونده", "text", true),
                  "coOrg",
                  PharmacyWorkflow.options("سازمان همکار", data.getJSONArray("orgs")));
          JSONObject draft =
              StaffApi.obj(
                  "title",
                  "تنظیمات منطقه",
                  "area",
                  ui.model.area,
                  "native",
                  true,
                  "method",
                  "PUT",
                  "path",
                  path(),
                  "body",
                  body,
                  "schema",
                  schema,
                  "checkPath",
                  "/api/region/manage/getAreaCompleteInfo/" + ui.model.area,
                  "baseline",
                  baseline);
          ui.model.repository.draft(key(), draft);
          show(draft);
        });
  }

  static JSONObject cityOptions(JSONArray cities) throws Exception {
    JSONArray options = new JSONArray();
    for (int i = 0; i < cities.length(); i++) {
      JSONObject city = cities.getJSONObject(i);
      options.put(StaffApi.obj("value", city.getString("id"), "label", city.optString("name")));
    }
    return StaffApi.obj("label", "شهر", "options", options);
  }

  void show(JSONObject draft) throws Exception {
    new PatientWorkflow(ui)
        .editor(
            "تنظیمات منطقه",
            "PUT",
            path(),
            draft.getJSONObject("body"),
            draft.getJSONObject("schema"),
            () -> new OwnerWorkflow(ui).menu());
    ui.text(
        "دسترسی‌های موجود حفظ می‌شوند. تخصیص مسئولان و پزشکان را از بخش مدیریت همکاران تغییر"
            + " دهید.");
    ui.button(
        "انتخاب کشور / استان / شهر دیگر", () -> geography("کشور", "/api/public/getCountries", 0));
  }

  void geography(String title, String source, int stage) {
    ui.layout("انتخاب " + title, this::open, null);
    ui.load(
        source,
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.getJSONObject(i);
            ui.button(
                item.optString("name"),
                () -> {
                  if (stage == 0)
                    geography("استان", "/api/public/getStates/" + item.optString("id"), 1);
                  else if (stage == 1)
                    geography("شهر", "/api/public/getCities/" + item.optString("id"), 2);
                  else
                    try {
                      JSONObject draft = ui.model.repository.drafts().getJSONObject(key());
                      draft.getJSONObject("body").put("cityId", item.getString("id"));
                      draft
                          .getJSONObject("schema")
                          .put("cityId", cityOptions(new JSONArray().put(item)));
                      ui.model.repository.draft(key(), draft);
                      show(draft);
                    } catch (Exception e) {
                      new PatientWorkflow(ui).error(e);
                    }
                });
          }
        });
  }

  static void validate(JSONObject body) throws Exception {
    if (body.optLong("endAt") < body.optLong("startAt"))
      throw new Exception("روز پایان نباید قبل از روز شروع باشد");
    double lat = body.getDouble("lat"), lng = body.getDouble("lng");
    if (!Double.isFinite(lat)
        || !Double.isFinite(lng)
        || lat < -90
        || lat > 90
        || lng < -180
        || lng > 180) throw new Exception("مختصات جغرافیایی معتبر نیست");
  }
}
