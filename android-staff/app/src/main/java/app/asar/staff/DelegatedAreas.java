package app.asar.staff;

import java.util.function.Consumer;
import org.json.*;

final class DelegatedAreas {
  static void choose(WorkspaceFragment ui, Runnable back, Consumer<JSONObject> selected) {
    ui.layout("انتخاب منطقه عملیات", back, null);
    ui.load(
        "/api/region/manage/getGroupAreas",
        false,
        value -> {
          JSONArray areas = WorkspaceFragment.rows(value);
          if (areas.length() == 0) ui.text("منطقه‌ای در دسترس نیست");
          for (int i = 0; i < areas.length(); i++) {
            JSONObject area = areas.getJSONObject(i);
            ui.model.repository.areaNames.put(area.optString("id"), area.optString("name"));
            ui.button(area.optString("name"), () -> selected.accept(area));
          }
        });
  }
}
