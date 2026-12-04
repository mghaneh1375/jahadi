package app.asar.staff;

import android.widget.*;
import java.util.*;
import org.json.*;

/** Typed native editors: enum wire values never have to be entered by the user. */
final class NativeEditor {
  final WorkspaceFragment ui;
  final JSONObject body;
  final JSONObject schema;
  final Map<String, EditText> text = new LinkedHashMap<>();
  final Map<String, Spinner> choices = new LinkedHashMap<>();
  final Map<String, CheckBox> checks = new LinkedHashMap<>();
  final Map<String, List<CheckBox>> multiple = new LinkedHashMap<>();
  Runnable changed = () -> {};

  NativeEditor(WorkspaceFragment ui, JSONObject body, JSONObject schema) {
    this.ui = ui;
    this.body = body;
    this.schema = schema;
  }

  void render() throws Exception {
    for (Iterator<String> it = schema.keys(); it.hasNext(); ) {
      String key = it.next();
      JSONObject spec = schema.getJSONObject(key);
      String title = spec.getString("label"), kind = spec.optString("kind");
      if (kind.equals("multiselect")) {
        ui.text(title);
        JSONArray options = spec.getJSONArray("options");
        JSONArray selected = body.optJSONArray(key);
        Set<String> selectedValues = new LinkedHashSet<>();
        if (selected != null)
          for (int i = 0; i < selected.length(); i++) selectedValues.add(selected.getString(i));
        List<CheckBox> boxes = new ArrayList<>();
        for (int i = 0; i < options.length(); i++) {
          JSONObject option = options.getJSONObject(i);
          CheckBox box =
              new com.google.android.material.checkbox.MaterialCheckBox(ui.requireContext());
          box.setText(option.getString("label"));
          box.setChecked(selectedValues.contains(option.getString("value")));
          ui.add(box);
          boxes.add(box);
        }
        multiple.put(key, boxes);
      } else if (spec.optJSONArray("options") != null) {
        JSONArray options = spec.getJSONArray("options");
        List<String> labels = new ArrayList<>();
        int selected = 0;
        if (options.length() == 0 || options.getJSONObject(0).opt("value") != JSONObject.NULL) {
          JSONArray withPrompt =
              new JSONArray().put(StaffApi.obj("value", JSONObject.NULL, "label", "انتخاب کنید"));
          for (int i = 0; i < options.length(); i++) withPrompt.put(options.get(i));
          options = withPrompt;
          spec.put("options", options);
        }
        for (int i = 0; i < options.length(); i++) {
          JSONObject option = options.getJSONObject(i);
          labels.add(option.getString("label"));
          if (option.optString("value").equals(body.optString(key))) selected = i;
        }
        ui.text(title);
        Spinner spinner = new Spinner(ui.requireContext());
        spinner.setAdapter(
            new ArrayAdapter<>(
                ui.requireContext(), android.R.layout.simple_spinner_dropdown_item, labels));
        spinner.setSelection(selected);
        ui.add(spinner);
        choices.put(key, spinner);
      } else if (kind.equals("boolean")) {
        CheckBox check =
            new com.google.android.material.checkbox.MaterialCheckBox(ui.requireContext());
        check.setText(title);
        check.setChecked(body.optBoolean(key));
        ui.add(check);
        checks.put(key, check);
      } else if (kind.equals("date") || kind.equals("datetime")) {
        final com.google.android.material.button.MaterialButton[] dateButton =
            new com.google.android.material.button.MaterialButton[1];
        dateButton[0] =
            ui.button(
                title
                    + " • "
                    + (body.optLong(key) > 0
                        ? StaffDates.date(
                            java.time.Instant.ofEpochMilli(body.optLong(key)).toString())
                        : "انتخاب تاریخ"),
                () -> {
                  StaffDatePicker.show(
                      ui.requireContext(),
                      title,
                      body.optLong(key),
                      millis -> {
                        if (kind.equals("datetime") && millis > 0) {
                          var zone = java.time.ZoneId.of("Asia/Tehran");
                          var old =
                              java.time.Instant.ofEpochMilli(
                                      body.optLong(key, System.currentTimeMillis()))
                                  .atZone(zone);
                          new android.app.TimePickerDialog(
                                  ui.requireContext(),
                                  (clock, hour, minute) ->
                                      setDate(
                                          key,
                                          title,
                                          java.time.Instant.ofEpochMilli(millis)
                                              .atZone(zone)
                                              .toLocalDate()
                                              .atTime(hour, minute)
                                              .atZone(zone)
                                              .toInstant()
                                              .toEpochMilli(),
                                          dateButton[0]),
                                  old.getHour(),
                                  old.getMinute(),
                                  true)
                              .show();
                        } else setDate(key, title, millis, dateButton[0]);
                      });
                });
      } else {
        EditText input = ui.input(title, body.isNull(key) ? "" : body.optString(key), false);
        if (kind.equals("number")) input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        if (kind.equals("decimal"))
          input.setInputType(
              android.text.InputType.TYPE_CLASS_NUMBER
                  | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                  | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        text.put(key, input);
      }
    }
  }

  void setDate(
      String key,
      String title,
      long millis,
      com.google.android.material.button.MaterialButton button) {
    try {
      body.put(key, millis > 0 ? millis : JSONObject.NULL);
      button.setText(
          String.format(
              java.util.Locale.ROOT,
              "%s • %s",
              title,
              millis > 0
                  ? StaffDates.date(java.time.Instant.ofEpochMilli(millis).toString())
                  : "انتخاب تاریخ"));
      changed.run();
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  JSONObject read(boolean validate) throws Exception {
    JSONObject result = new JSONObject(body.toString());
    for (var entry : text.entrySet()) {
      JSONObject spec = schema.getJSONObject(entry.getKey());
      String value = entry.getValue().getText().toString().trim();
      if (validate && spec.optBoolean("required") && value.isEmpty())
        throw new Exception("لطفاً " + spec.getString("label") + " را تکمیل کنید");
      Object parsed = value;
      if (validate
          && value.isEmpty()
          && !spec.optBoolean("required")
          && (spec.optString("kind").equals("number")
              || spec.optString("kind").equals("decimal")
              || spec.optBoolean("emptyAsNull"))) parsed = JSONObject.NULL;
      try {
        if (!value.isEmpty() && spec.optString("kind").equals("decimal"))
          parsed = Double.parseDouble(value);
        else if (!value.isEmpty() && spec.optString("kind").equals("number"))
          parsed = Long.parseLong(value);
      } catch (NumberFormatException e) {
        if (validate) throw new Exception("مقدار " + spec.getString("label") + " معتبر نیست");
      }
      result.put(entry.getKey(), parsed);
      if (validate
          && spec.optString("kind").equals("time")
          && !value.isEmpty()
          && !value.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]"))
        throw new Exception("ساعت را به صورت HH:mm وارد کنید");
    }
    for (var entry : checks.entrySet()) result.put(entry.getKey(), entry.getValue().isChecked());
    for (var entry : multiple.entrySet()) {
      JSONArray selected = new JSONArray();
      JSONArray options = schema.getJSONObject(entry.getKey()).getJSONArray("options");
      for (int i = 0; i < entry.getValue().size(); i++)
        if (entry.getValue().get(i).isChecked())
          selected.put(options.getJSONObject(i).get("value"));
      if (validate
          && selected.length() == 0
          && schema.getJSONObject(entry.getKey()).optBoolean("required"))
        throw new Exception(
            "حداقل یک " + schema.getJSONObject(entry.getKey()).getString("label") + " انتخاب کنید");
      result.put(entry.getKey(), selected);
    }
    for (var entry : choices.entrySet()) {
      int selected = entry.getValue().getSelectedItemPosition();
      Object value =
          selected < 0
              ? JSONObject.NULL
              : schema
                  .getJSONObject(entry.getKey())
                  .getJSONArray("options")
                  .getJSONObject(selected)
                  .get("value");
      if (validate
          && value == JSONObject.NULL
          && schema.getJSONObject(entry.getKey()).optBoolean("required", true))
        throw new Exception(
            "لطفاً " + schema.getJSONObject(entry.getKey()).getString("label") + " را انتخاب کنید");
      result.put(entry.getKey(), value);
    }
    for (Iterator<String> it = schema.keys(); it.hasNext(); ) {
      String key = it.next();
      if (validate
          && (schema.getJSONObject(key).optString("kind").equals("date")
              || schema.getJSONObject(key).optString("kind").equals("datetime"))
          && !schema.getJSONObject(key).optBoolean("required")
          && result.optLong(key) <= 0) result.put(key, JSONObject.NULL);
      if (validate
          && (schema.getJSONObject(key).optString("kind").equals("date")
              || schema.getJSONObject(key).optString("kind").equals("datetime"))
          && schema.getJSONObject(key).optBoolean("required")
          && result.optLong(key) <= 0) throw new Exception("تاریخ را انتخاب کنید");
    }
    return result;
  }

  static JSONObject field(String title, String kind, boolean required) {
    return StaffApi.obj("label", title, "kind", kind, "required", required);
  }

  static JSONObject nullableText(String title) {
    return StaffApi.obj("label", title, "kind", "text", "required", false, "emptyAsNull", true);
  }

  static JSONObject options(String title, String... pairs) {
    JSONArray options = new JSONArray();
    for (int i = 0; i < pairs.length; i += 2)
      options.put(StaffApi.obj("value", pairs[i], "label", pairs[i + 1]));
    return StaffApi.obj("label", title, "options", options);
  }
}
