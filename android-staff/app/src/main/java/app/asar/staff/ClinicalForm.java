package app.asar.staff;

import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.*;
import org.json.*;

/** Native definition-driven inputs; unsupported definitions cannot submit partial answers. */
final class ClinicalForm {
  interface Read {
    Object value() throws Exception;
  }

  private final WorkspaceFragment ui;
  private final String draftKey;
  private final Set<String> uploads = new HashSet<>();
  private final Map<String, Read> readers = new LinkedHashMap<>(), repeated = new LinkedHashMap<>();
  private final Map<String, JSONObject> original = new LinkedHashMap<>();
  private final Map<String, Map<String, EditText>> extra = new LinkedHashMap<>();
  private final Set<String> required = new HashSet<>(), repeatedChildren = new HashSet<>();
  private final List<Read> validators = new ArrayList<>();
  private JSONArray originalAnswers = new JSONArray();
  boolean supported = true;
  Runnable changed = () -> {};

  ClinicalForm(WorkspaceFragment ui) {
    this(ui, "");
  }

  ClinicalForm(WorkspaceFragment ui, String draftKey) {
    this.ui = ui;
    this.draftKey = draftKey;
  }

  void render(JSONArray definitions, JSONArray existing) throws Exception {
    originalAnswers = existing;
    if (definitions == null) return;
    for (int i = 0; i < definitions.length(); i++) {
      JSONObject q = definitions.getJSONObject(i);
      String type = q.optString("questionType"), id = q.optString("id");
      if (type.equals("GROUP") || type.equals("LIST")) {
        ui.text(q.optString("sectionTitle"));
        render(q.optJSONArray("questions"), existing);
        continue;
      }
      if (type.equals("CHECK_LIST") && q.optJSONArray("questions") != null) {
        ui.text(q.optString("sectionTitle"));
        JSONArray children = new JSONArray();
        for (int j = 0; j < q.getJSONArray("questions").length(); j++) {
          JSONObject child =
              new JSONObject(q.getJSONArray("questions").getJSONObject(j).toString());
          if (child.optJSONArray("options") == null && q.optJSONArray("options") != null)
            child.put("options", q.getJSONArray("options"));
          for (String flag :
              new String[] {
                "canWriteDesc",
                "canWriteTime",
                "canWriteReport",
                "canWriteReason",
                "canWriteSampleInfoDesc",
                "canUploadFile"
              }) if (q.optBoolean(flag)) child.put(flag, true);
          children.put(child);
        }
        render(children, existing);
        continue;
      }
      if (type.equals("MULTI_ANSWER")) {
        renderRepeated(q, existing);
        continue;
      }
      if (!type.equals("SIMPLE") && !type.equals("TABLE")) {
        ui.text(
            q.optString("sectionTitle", q.optString("title"))
                + " • نوع این بخش هنوز پشتیبانی نشده است؛ ارسال فرم غیرفعال است");
        supported = false;
        continue;
      }
      JSONObject saved = null;
      for (int j = 0; j < existing.length(); j++)
        if (id.equals(existing.getJSONObject(j).optString("questionId"))
            && !String.valueOf(existing.getJSONObject(j).opt("answer")).startsWith("__mark__"))
          saved = existing.getJSONObject(j);
      if (saved != null) original.put(id, saved);
      if (q.optBoolean("canUploadFile") || q.optString("answerType").equals("UPLOAD")) {
        JSONObject source =
            saved == null ? StaffApi.obj("questionId", id) : new JSONObject(saved.toString());
        if (!source.has("_attachmentSlot"))
          source.put("_attachmentSlot", java.util.UUID.randomUUID().toString());
        if (!source.isNull("uploadedFile") || !source.isNull("additionalUploadedFile"))
          source.put("retainExistingFile", true);
        original.put(id, source);
        attachment(q, id, source);
      }
      Object answer = saved == null ? "" : saved.opt("answer");
      if (q.optBoolean("required")) required.add(id);
      if (type.equals("TABLE")) {
        table(q, answer);
        continue;
      }
      String label = q.optString("question") + (q.optBoolean("required") ? " *" : ""),
          kind = q.optString("answerType");
      metadata(q, saved, id);
      if (kind.equals("UPLOAD")) {
        uploads.add(id);
        readers.put(id, () -> "");
        continue;
      }
      JSONArray options = q.optJSONArray("options");
      if (kind.equals("DATE")) {
        final String[] selected = {
          answer == null || answer == JSONObject.NULL ? "" : String.valueOf(answer)
        };
        final com.google.android.material.button.MaterialButton[] dateButton =
            new com.google.android.material.button.MaterialButton[1];
        dateButton[0] =
            ui.button(
                label + " • " + selected[0],
                () -> {
                  StaffDatePicker.show(
                      ui.requireContext(),
                      label,
                      StaffDates.millis(selected[0]),
                      millis -> {
                        selected[0] = millis > 0 ? StaffDates.jalaliDay(millis) : "";
                        dateButton[0].setText(label + " • " + selected[0]);
                        changed.run();
                      });
                });
        readers.put(id, () -> selected[0]);
        continue;
      }
      if (kind.equals("MULTI_SELECT")) {
        if (options == null) {
          supported = false;
          ui.text(label + " • گزینه‌های سوال در دسترس نیست");
          continue;
        }
        ui.text(label);
        List<CheckBox> boxes = new ArrayList<>();
        List<Object> values = new ArrayList<>();
        for (int j = 0; j < options.length(); j++) {
          JSONObject option = options.getJSONObject(j);
          Object value = option.get("key");
          CheckBox box =
              new com.google.android.material.checkbox.MaterialCheckBox(ui.requireContext());
          box.setText(option.optString("value"));
          boolean selected = false;
          if (answer instanceof JSONArray) {
            JSONArray previous = (JSONArray) answer;
            for (int k = 0; k < previous.length(); k++)
              selected |= String.valueOf(previous.get(k)).equals(String.valueOf(value));
          } else selected = String.valueOf(answer).equals(String.valueOf(value));
          box.setChecked(selected);
          boxes.add(box);
          values.add(value);
          ui.add(box);
        }
        readers.put(
            id,
            () -> {
              JSONArray selected = new JSONArray();
              for (int j = 0; j < boxes.size(); j++)
                if (boxes.get(j).isChecked()) selected.put(values.get(j));
              return selected;
            });
        continue;
      }
      if (options != null && options.length() > 0) {
        List<String> labels = new ArrayList<>();
        List<Object> keys = new ArrayList<>();
        labels.add("انتخاب کنید");
        keys.add("");
        int selection = 0;
        for (int j = 0; j < options.length(); j++) {
          JSONObject option = options.getJSONObject(j);
          labels.add(option.optString("value"));
          keys.add(option.opt("key"));
          if (String.valueOf(answer).equals(String.valueOf(option.opt("key")))) selection = j + 1;
        }
        ui.text(label);
        Spinner spinner = new Spinner(ui.requireContext());
        spinner.setAdapter(
            new ArrayAdapter<>(
                ui.requireContext(), android.R.layout.simple_spinner_dropdown_item, labels));
        spinner.setSelection(selection);
        ui.add(spinner);
        readers.put(id, () -> keys.get(spinner.getSelectedItemPosition()));
      } else if (kind.equals("TICK") || kind.equals("CHECKBOX")) {
        CheckBox check =
            new com.google.android.material.checkbox.MaterialCheckBox(ui.requireContext());
        check.setText(label);
        check.setChecked(Boolean.TRUE.equals(answer) || "true".equals(String.valueOf(answer)));
        ui.add(check);
        readers.put(id, check::isChecked);
      } else {
        EditText input =
            ui.input(
                label,
                answer == null || answer == JSONObject.NULL ? "" : String.valueOf(answer),
                false);
        if (kind.equals("NUMBER") || kind.equals("DOUBLE"))
          input.setInputType(
              android.text.InputType.TYPE_CLASS_NUMBER
                  | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                  | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        readers.put(id, () -> input.getText().toString());
      }
    }
  }

  private void table(JSONObject q, Object answer) throws Exception {
    ui.text(q.optString("title"));
    JSONArray headers = q.optJSONArray("headers"), first = q.optJSONArray("firstColumn");
    int offset = first != null && first.length() > 0 ? 1 : 0,
        columns = headers == null ? 0 : Math.max(0, headers.length() - offset),
        rows = q.optInt("rowsCount", first == null ? 0 : first.length());
    String[] parts = String.valueOf(answer).split("__", -1);
    List<EditText> cells = new ArrayList<>();
    for (int row = 0; row < rows; row++)
      for (int col = 0; col < columns; col++)
        cells.add(
            ui.input(
                (first == null ? String.valueOf(row + 1) : first.optString(row))
                    + " • "
                    + headers.optString(col + offset),
                row * columns + col < parts.length ? parts[row * columns + col] : "",
                false));
    readers.put(
        q.getString("id"),
        () -> {
          List<String> values = new ArrayList<>();
          for (EditText cell : cells) values.add(cell.getText().toString());
          return String.join("__", values);
        });
  }

  private void metadata(JSONObject q, JSONObject saved, String id) {
    String[]
        flags =
            {
              "canWriteDesc",
              "canWriteTime",
              "canWriteReport",
              "canWriteReason",
              "canWriteSampleInfoDesc"
            },
        keys = {"desc", "time", "report", "reason", "sampleInfoDesc"},
        labels = {"شرح", "زمان", "گزارش", "علت", "شرح نمونه"};
    Map<String, EditText> fields = new LinkedHashMap<>();
    for (int i = 0; i < flags.length; i++)
      if (q.optBoolean(flags[i]))
        fields.put(
            keys[i],
            ui.input(
                q.optString("question") + " • " + labels[i],
                saved == null ? "" : saved.optString(keys[i]),
                false));
    if (!fields.isEmpty()) extra.put(id, fields);
  }

  private void attachment(JSONObject question, String id, JSONObject source) throws Exception {
    if (draftKey.isEmpty()) {
      supported = false;
      ui.text("پیوست این فرم در دسترس نیست");
      return;
    }
    String slot = source.getString("_attachmentSlot");
    JSONObject chosen =
        ClinicalFiles.attachment(ui.model.repository.drafts().optJSONObject(draftKey), slot);
    ui.text(
        question.optString("question")
            + " • "
            + (chosen == null
                ? (source.optBoolean("retainExistingFile")
                    ? "پیوست ذخیره‌شده حفظ می‌شود"
                    : "پیوستی انتخاب نشده است")
                : "پیوست محلی آماده ارسال است"));
    String stored = source.optString("uploadedFile", source.optString("additionalUploadedFile"));
    if (!stored.isEmpty() && !stored.equals("null"))
      ui.button("مشاهده / دریافت پیوست ذخیره‌شده", () -> ui.files.document(stored));
    ui.button(
        "انتخاب پیوست",
        () -> {
          changed.run();
          ui.files.pickClinical(draftKey, slot);
        });
    if (source.optBoolean("retainExistingFile"))
      ui.button(
          "حذف پیوست ذخیره‌شده در ثبت بعدی",
          () -> {
            source.remove("uploadedFile");
            source.remove("additionalUploadedFile");
            source.remove("existingFileToken");
            try {
              source.put("retainExistingFile", false);
            } catch (JSONException e) {
              throw new IllegalStateException(e);
            }
            original.put(id, source);
            changed.run();
          });
    if (chosen != null)
      ui.button(
          "حذف پیوست انتخاب‌شده",
          () -> {
            try {
              JSONObject draft = ui.model.repository.drafts().getJSONObject(draftKey);
              JSONArray files = draft.getJSONArray("attachments"), kept = new JSONArray();
              for (int n = 0; n < files.length(); n++) {
                JSONObject item = files.getJSONObject(n);
                if (slot.equals(item.optString("slot")))
                  ui.model.repository.removeAttachment(item.getString("attachment"));
                else kept.put(item);
              }
              draft.put("attachments", kept);
              ui.model.repository.draft(draftKey, draft);
              ui.clinicalForm(
                  draft.getJSONObject("patient"),
                  draft.getString("module"),
                  draft.getJSONObject("section"));
            } catch (Exception e) {
              new PatientWorkflow(ui).error(e);
            }
          });
  }

  private void renderRepeated(JSONObject definition, JSONArray saved) throws Exception {
    String id = definition.getString("id");
    JSONArray questions = definition.optJSONArray("questions");
    if (questions == null) {
      supported = false;
      return;
    }
    Set<String> ids = new LinkedHashSet<>();
    boolean needsRow = false;
    for (int i = 0; i < questions.length(); i++) {
      ids.add(questions.getJSONObject(i).getString("id"));
      needsRow |= questions.getJSONObject(i).optBoolean("required");
    }
    repeatedChildren.addAll(ids);
    List<JSONArray> initial = new ArrayList<>();
    Map<String, Integer> counters = new HashMap<>();
    for (int i = 0; i < saved.length(); i++) {
      JSONObject entry = saved.getJSONObject(i);
      if (id.equals(entry.optString("questionId")) && entry.optJSONArray("answer") != null) {
        JSONArray values = entry.getJSONArray("answer");
        for (int j = 0; j < values.length(); j++)
          if (values.optJSONArray(j) != null) initial.add(values.getJSONArray(j));
      } else if (ids.contains(entry.optString("questionId"))) {
        int row = counters.getOrDefault(entry.getString("questionId"), 0);
        counters.put(entry.getString("questionId"), row + 1);
        while (initial.size() <= row) initial.add(new JSONArray());
        initial.get(row).put(entry);
      }
    }
    ui.text(definition.optString("sectionTitle"));
    LinearLayout container = new LinearLayout(ui.requireContext());
    container.setOrientation(LinearLayout.VERTICAL);
    ui.add(container);
    List<ClinicalForm> rows = new ArrayList<>();
    class AddRow {
      void add(JSONArray existing) throws Exception {
        LinearLayout box = new LinearLayout(ui.requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        container.addView(box);
        ClinicalForm child = new ClinicalForm(ui, draftKey);
        child.changed = () -> changed.run();
        rows.add(child);
        ui.inContainer(
            box,
            () -> {
              child.render(questions, existing);
              ui.button(
                  "حذف این ردیف",
                  () -> {
                    rows.remove(child);
                    container.removeView(box);
                    changed.run();
                  });
              return null;
            });
        if (!child.supported) supported = false;
        watch(box, () -> changed.run());
      }
    }
    AddRow add = new AddRow();
    for (JSONArray entry : initial) add.add(entry);
    ui.button(
        "افزودن ردیف",
        () -> {
          try {
            add.add(new JSONArray());
            changed.run();
          } catch (Exception e) {
            new PatientWorkflow(ui).error(e);
          }
        });
    repeated.put(
        id,
        () -> {
          JSONArray flattened = new JSONArray();
          for (ClinicalForm child : rows) {
            JSONArray values = child.draftAnswers();
            for (int i = 0; i < values.length(); i++) flattened.put(values.get(i));
          }
          return flattened;
        });
    final boolean mandatory = needsRow;
    validators.add(
        () -> {
          if (mandatory && rows.isEmpty()) throw new Exception("حداقل یک ردیف لازم است");
          for (ClinicalForm child : rows) child.answers();
          return true;
        });
  }

  JSONArray draftAnswers() throws Exception {
    JSONArray out = new JSONArray();
    for (int i = 0; i < originalAnswers.length(); i++) {
      JSONObject item = originalAnswers.getJSONObject(i);
      String id = item.optString("questionId");
      if (!readers.containsKey(id) && !repeated.containsKey(id) && !repeatedChildren.contains(id))
        out.put(new JSONObject(item.toString()));
    }
    for (var entry : readers.entrySet()) {
      JSONObject value =
          original.containsKey(entry.getKey())
              ? new JSONObject(original.get(entry.getKey()).toString())
              : StaffApi.obj("questionId", entry.getKey());
      value.put("answer", entry.getValue().value());
      if (uploads.contains(entry.getKey())) value.put("_uploadQuestion", true);
      if (extra.containsKey(entry.getKey()))
        for (var field : extra.get(entry.getKey()).entrySet())
          value.put(field.getKey(), field.getValue().getText().toString());
      out.put(value);
    }
    for (Read read : repeated.values()) {
      JSONArray rows = (JSONArray) read.value();
      for (int i = 0; i < rows.length(); i++) out.put(rows.get(i));
    }
    return out;
  }

  JSONArray answers() throws Exception {
    if (!supported)
      throw new IllegalStateException(
          "این فرم شامل ورودی‌های پشتیبانی‌نشده است؛ از سایت استفاده کنید");
    for (Read validator : validators) validator.value();
    JSONArray draft = draftAnswers(), out = new JSONArray();
    for (int i = 0; i < draft.length(); i++) {
      JSONObject value = draft.getJSONObject(i);
      if (String.valueOf(value.opt("answer")).startsWith("__mark__")) continue;
      if (uploads.contains(value.getString("questionId"))) {
        if (required.contains(value.getString("questionId"))
            && !value.optBoolean("retainExistingFile")
            && ClinicalFiles.attachment(
                    ui.model.repository.drafts().optJSONObject(draftKey),
                    value.optString("_attachmentSlot"))
                == null) throw new Exception("پیوست الزامی را انتخاب کنید");
        out.put(value);
        continue;
      }
      if (required.contains(value.getString("questionId"))
          && (value.opt("answer") instanceof JSONArray
              ? ((JSONArray) value.opt("answer")).length() == 0
              : String.valueOf(value.opt("answer")).replace("__", "").trim().isEmpty()))
        throw new IllegalStateException("فیلدهای الزامی را تکمیل کنید");
      out.put(value);
    }
    return out;
  }

  static void watch(View view, Runnable save) {
    if (view instanceof EditText)
      ((EditText) view)
          .addTextChangedListener(
              new android.text.TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int c, int f) {}

                public void onTextChanged(CharSequence s, int a, int b, int c) {
                  save.run();
                }

                public void afterTextChanged(android.text.Editable e) {}
              });
    if (view instanceof CheckBox)
      ((CheckBox) view).setOnCheckedChangeListener((b, v) -> save.run());
    if (view instanceof Spinner)
      ((Spinner) view)
          .setOnItemSelectedListener(
              new AdapterView.OnItemSelectedListener() {
                public void onItemSelected(AdapterView<?> a, View v, int p, long id) {
                  save.run();
                }

                public void onNothingSelected(AdapterView<?> a) {}
              });
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        watch(((ViewGroup) view).getChildAt(i), save);
  }
}
