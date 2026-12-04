package app.asar.staff;

import org.json.*;

final class InventoryWorkflow {
  private final WorkspaceFragment ui;

  InventoryWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void drugs(int page) {
    ui.layout("موجودی دارو", ui::more, () -> drugs(page));
    if (ui.model.owner || ui.model.permissions.optBoolean("pharmacy"))
      ui.button(
          "عودت تمام موجودی باقی‌مانده",
          () ->
              new OwnerWorkflow(ui)
                  .confirm(
                      "عودت همه داروها",
                      "/api/region/drug/returnAllDrugs/" + ui.model.area,
                      () -> drugs(0)));
    ui.load(
        "/api/region/drug/list/"
            + ui.model.area
            + "?pageIndex="
            + page
            + "&pageSize=20&needTotalSize=true",
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i), info = row.optJSONObject("drugInfo");
            ui.text(
                (info == null ? "دارو" : info.optString("name"))
                    + "\nکل: "
                    + row.optInt("totalCount")
                    + " • باقی‌مانده: "
                    + row.optInt("reminder"));
          }
          if (list.length() == 20) ui.button("صفحه بعد", () -> drugs(page + 1));
          if (page > 0) ui.button("صفحه قبل", () -> drugs(page - 1));
        });
  }

  void equipment() {
    ui.layout("تجهیزات منطقه", ui::more, this::equipment);
    if (ui.model.owner || ui.model.permissions.optBoolean("equipment"))
      ui.button(
          "عودت همه تجهیزات باقی‌مانده",
          () ->
              new OwnerWorkflow(ui)
                  .confirm(
                      "عودت همه تجهیزات",
                      "/api/region/equipment/returnAllEquipments/" + ui.model.area,
                      this::equipment));
    ui.load(
        "/api/region/equipment/list/" + ui.model.area,
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i), info = row.optJSONObject("equipmentInfo");
            ui.text(
                (info == null ? "تجهیزات" : info.optString("name"))
                    + "\nکل: "
                    + row.optInt("totalCount")
                    + " • باقی‌مانده: "
                    + row.optInt("reminder"));
            if (ui.model.owner || ui.model.permissions.optBoolean("equipment"))
              ui.button("ثبت مصرف", () -> consume(row));
          }
        });
  }

  void consume(JSONObject row) {
    try {
      JSONObject item = row.getJSONObject("equipmentInfo");
      new PatientWorkflow(ui)
          .editor(
              "ثبت مصرف • " + item.optString("name"),
              "POST",
              "/api/region/equipment/countDownEquipment/"
                  + ui.model.area
                  + "/"
                  + item.getString("id"),
              new JSONObject(),
              StaffApi.obj("count", NativeEditor.field("تعداد مصرف", "number", true)),
              this::equipment);
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }
}
