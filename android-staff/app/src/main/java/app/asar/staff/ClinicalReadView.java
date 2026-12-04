package app.asar.staff;

import java.util.*;
import org.json.*;

/** Read-only linked results never participate in a form submission. */
final class ClinicalReadView {
  private final WorkspaceFragment ui;
  private final Map<String, JSONObject> definitions = new LinkedHashMap<>();

  ClinicalReadView(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void collect(JSONArray questions) throws Exception {
    if (questions == null) return;
    for (int i = 0; i < questions.length(); i++) {
      JSONObject question = questions.getJSONObject(i);
      definitions.put(question.optString("id"), question);
      collect(question.optJSONArray("questions"));
    }
  }

  void render(JSONArray questions, JSONArray answers) throws Exception {
    collect(questions);
    if (answers.length() == 0) ui.text("پاسخی ثبت نشده است");
    rows(answers);
  }

  void rows(JSONArray answers) throws Exception {
    for (int i = 0; i < answers.length(); i++) {
      Object value = answers.get(i);
      if (value instanceof JSONArray) {
        rows((JSONArray) value);
        continue;
      }
      if (!(value instanceof JSONObject)) continue;
      JSONObject answer = (JSONObject) value;
      Object stored = answer.opt("answer");
      if (stored instanceof JSONArray
          && ((JSONArray) stored).length() > 0
          && (((JSONArray) stored).opt(0) instanceof JSONArray
              || ((JSONArray) stored).opt(0) instanceof JSONObject)) {
        rows((JSONArray) stored);
        continue;
      }
      JSONObject definition =
          definitions.getOrDefault(answer.optString("questionId"), new JSONObject());
      String shown =
          stored == null || stored == JSONObject.NULL ? "ثبت نشده" : String.valueOf(stored);
      JSONArray options = definition.optJSONArray("options");
      if (options != null)
        for (int j = 0; j < options.length(); j++) {
          JSONObject option = options.getJSONObject(j);
          if (String.valueOf(option.opt("key")).equals(shown)) shown = option.optString("value");
        }
      StringBuilder text =
          new StringBuilder(
                  definition.optString("question", definition.optString("title", "نتیجه ثبت‌شده")))
              .append("\n")
              .append(shown);
      for (String field : new String[] {"desc", "report", "reason", "time", "sampleInfoDesc"})
        if (!answer.isNull(field) && !answer.optString(field).isEmpty())
          text.append("\n").append(answer.optString(field));
      ui.text(text.toString());
      for (String field : new String[] {"uploadedFile", "additionalUploadedFile"}) {
        String file = answer.optString(field);
        if (!file.isEmpty() && !file.equals("null"))
          ui.button("مشاهده پیوست", () -> ui.files.document(file));
      }
    }
  }
}
