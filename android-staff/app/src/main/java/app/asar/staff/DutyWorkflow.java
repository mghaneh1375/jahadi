package app.asar.staff;

import android.widget.EditText;
import org.json.*;

final class DutyWorkflow {
  private final WorkspaceFragment ui;

  DutyWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void queue(String duty, String search, int page, String filter) {
    boolean training = duty.equals("trainer");
    ui.layout(
        training ? "آموزش بیماران" : "بیمه بیماران",
        ui::home,
        () -> queue(duty, search, page, filter));
    EditText query = ui.input("جستجو (حداقل ۳ حرف)", search, false);
    ui.button(
        "جستجو",
        () -> {
          String value = query.getText().toString().trim();
          if (!value.isEmpty() && value.length() < 3) {
            new PatientWorkflow(ui).error(new Exception("حداقل ۳ حرف وارد کنید"));
            return;
          }
          queue(duty, value, 0, filter);
        });
    ui.button("همه بیماران", () -> queue(duty, search, 0, ""));
    ui.button(
        training ? "آموزش‌ندیده‌ها" : "فاقد بیمه",
        () ->
            queue(
                duty, search, 0, training ? "&justNotTrained=true" : "&justHasNotInsurance=true"));
    ui.button(
        training ? "آموزش‌دیده‌ها" : "دارای بیمه",
        () -> queue(duty, search, 0, training ? "&justTrained=true" : "&justHasInsurance=true"));
    if (training) {
      ui.button("کودکان", () -> queue(duty, search, 0, "&justChildren=true"));
      ui.button("بزرگسالان", () -> queue(duty, search, 0, "&justAdult=true"));
    }
    String source =
        "/api/region/patient/"
            + (training ? "getTrainList/" : "getInsuranceList/")
            + ui.model.area
            + "?pageIndex="
            + page
            + "&pageSize=20&needTotalElements=true"
            + filter
            + (search.isEmpty() ? "" : "&search=" + StaffApi.query(search));
    ui.load(
        source,
        false,
        value -> {
          JSONArray rows = WorkspaceFragment.rows(value);
          if (rows.length() == 0) ui.text("بیماری یافت نشد");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i), patient = row.getJSONObject("patientInfo");
            patient.put("trained", row.optBoolean("trained"));
            ui.text(
                patient.optString("name")
                    + "\n"
                    + (training
                        ? (row.optBoolean("trained") ? "آموزش انجام شده" : "آموزش انجام نشده")
                        : "بیمه: " + patient.optString("insurance")));
            ui.button(
                training ? "وضعیت و فرم آموزش" : "ثبت بیمه",
                () -> {
                  if (training) new PatientWorkflow(ui).education(patient);
                  else new PatientWorkflow(ui).insurance(patient);
                });
            ui.button("مسیر مراجعات", () -> new PatientWorkflow(ui).journey(patient));
          }
          if (page > 0) ui.button("صفحه قبل", () -> queue(duty, search, page - 1, filter));
          if (rows.length() == 20)
            ui.button("صفحه بعد", () -> queue(duty, search, page + 1, filter));
        });
  }

  void pharmacy(int page, String delivery) {
    ui.layout("داروخانه • نسخه‌های بیماران", ui::home, () -> pharmacy(page, delivery));
    ui.button("تحویل‌نشده‌ها", () -> pharmacy(0, "NOT_DELIVERED"));
    ui.button("همه نسخه‌ها", () -> pharmacy(0, ""));
    String source =
        "/api/jahadgar/drug/listOfAdvices/"
            + ui.model.area
            + "?pageIndex="
            + page
            + "&pageSize=20&neededTotalSize=true"
            + (delivery.isEmpty() ? "" : "&deliveryStatus=" + delivery);
    ui.load(
        source,
        false,
        value -> {
          JSONArray groups = WorkspaceFragment.rows(value);
          if (groups.length() == 0) ui.text("نسخه‌ای یافت نشد");
          for (int i = 0; i < groups.length(); i++) {
            JSONObject group = groups.getJSONObject(i), patient = group.getJSONObject("patient");
            ui.button(
                patient.optString("name"), () -> new PharmacyWorkflow(ui).patient(patient, ""));
          }
          if (page > 0) ui.button("صفحه قبل", () -> pharmacy(page - 1, delivery));
          if (groups.length() == 20) ui.button("صفحه بعد", () -> pharmacy(page + 1, delivery));
        });
  }
}
