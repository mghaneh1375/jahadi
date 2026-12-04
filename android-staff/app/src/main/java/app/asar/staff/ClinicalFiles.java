package app.asar.staff;

import java.util.*;
import org.json.*;

/** Keeps local file identities out of the server DTO and assigns contiguous multipart indices. */
final class ClinicalFiles {
  static final String[] FIELDS = {
    "questionId",
    "answer",
    "desc",
    "report",
    "reason",
    "time",
    "sampleInfoDesc",
    "fileIndex",
    "retainExistingFile",
    "existingFileToken"
  };

  static final class Part {
    final String name, mime;
    final byte[] bytes;

    Part(String name, String mime, byte[] bytes) {
      this.name = name;
      this.mime = mime;
      this.bytes = bytes;
    }
  }

  static final class Prepared {
    final JSONArray answers;
    final List<Part> files;

    Prepared(JSONArray answers, List<Part> files) {
      this.answers = answers;
      this.files = files;
    }
  }

  static JSONObject attachment(JSONObject draft, String slot) throws JSONException {
    if (draft == null || draft.optJSONArray("attachments") == null) return null;
    JSONArray files = draft.getJSONArray("attachments");
    for (int i = 0; i < files.length(); i++)
      if (slot.equals(files.getJSONObject(i).optString("slot"))) return files.getJSONObject(i);
    return null;
  }

  static Prepared prepare(JSONArray source, JSONObject draft, StaffRepository repository)
      throws Exception {
    JSONArray answers = new JSONArray();
    List<Part> files = new ArrayList<>();
    int total = 0;
    for (int i = 0; i < source.length(); i++) {
      JSONObject raw = source.getJSONObject(i), clean = new JSONObject();
      for (String key : FIELDS) if (raw.has(key)) clean.put(key, raw.get(key));
      JSONObject selected = attachment(draft, raw.optString("_attachmentSlot"));
      if (selected != null) {
        if (!raw.optBoolean("_uploadQuestion")
            && (raw.isNull("answer") || String.valueOf(raw.opt("answer")).isEmpty()))
          throw new Exception("ابتدا پاسخ مربوط به پیوست را تکمیل کنید");
        byte[] bytes = repository.attachment(selected.getString("attachment"));
        if (bytes == null) throw new Exception("پیوست محلی یافت نشد؛ پیش‌نویس حفظ شد");
        if (bytes.length > 5 * 1024 * 1024)
          throw new Exception("هر پیوست باید حداکثر ۵ مگابایت باشد");
        total += bytes.length;
        if (total > 9 * 1024 * 1024)
          throw new Exception("مجموع پیوست‌های یک ثبت باید کمتر از ۹ مگابایت باشد");
        clean.put("fileIndex", files.size());
        clean.put("retainExistingFile", false);
        files.add(new Part(selected.getString("name"), selected.getString("mime"), bytes));
      }
      answers.put(clean);
    }
    return new Prepared(answers, files);
  }
}
