package app.asar.staff;

import android.net.Uri;
import android.widget.ImageView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import java.io.*;
import java.util.UUID;
import org.json.*;

/** Media stays in app-private storage; no file is uploaded without an explicit confirmation. */
final class StaffFiles {
  final WorkspaceFragment ui;
  final ActivityResultLauncher<String[]> picker;
  final ActivityResultLauncher<Uri> camera;
  final ActivityResultLauncher<String> pdf;
  JSONObject capture;
  File cameraFile;
  byte[] export;
  String exportAccount = "";

  StaffFiles(WorkspaceFragment ui) {
    this.ui = ui;
    picker =
        ui.registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
              if (uri != null) stage(uri, false);
            });
    camera =
        ui.registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            ok -> {
              if (cameraFile == null) restorePending();
              if (ok && cameraFile != null) stage(Uri.fromFile(cameraFile), true);
              else cleanCamera();
            });
    pdf =
        ui.registerForActivityResult(
            new ActivityResultContracts.CreateDocument("*/*"),
            uri -> {
              byte[] bytes = export;
              export = null;
              if (uri == null || bytes == null || !exportAccount.equals(ui.model.account)) return;
              ui.task(
                  () -> {
                    try (var out = ui.requireContext().getContentResolver().openOutputStream(uri)) {
                      if (out == null) throw new IOException("ذخیره فایل ناموفق بود");
                      out.write(bytes);
                    }
                    return true;
                  },
                  v -> ui.text("فایل ذخیره شد"));
            });
  }

  void image(String path) {
    ui.task(
        () -> ui.model.repository.blob(path, false),
        value -> {
          byte[] bytes = (byte[]) value;
          ImageView image = new ImageView(ui.requireContext());
          android.graphics.BitmapFactory.Options options =
              new android.graphics.BitmapFactory.Options();
          options.inJustDecodeBounds = true;
          android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / 1500);
          options.inJustDecodeBounds = false;
          var bitmap =
              android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          if (bitmap == null) throw new IOException("تصویر قابل نمایش نیست");
          image.setImageBitmap(bitmap);
          image.setAdjustViewBounds(true);
          new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
              .setView(image)
              .setPositiveButton("بستن", null)
              .show();
        });
  }

  void document(String url) {
    ui.task(
        () -> ui.model.repository.document(url),
        value -> {
          byte[] bytes = (byte[]) value;
          if (bytes.length >= 4
              && bytes[0] == '%'
              && bytes[1] == 'P'
              && bytes[2] == 'D'
              && bytes[3] == 'F') {
            export = bytes;
            exportAccount = ui.model.account;
            pdf.launch("asar-attachment.pdf");
          } else {
            ImageView image = new ImageView(ui.requireContext());
            android.graphics.BitmapFactory.Options options =
                new android.graphics.BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            options.inSampleSize =
                Math.max(1, Math.max(options.outWidth, options.outHeight) / 1500);
            options.inJustDecodeBounds = false;
            var bitmap =
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            if (bitmap == null) throw new IOException("پیوست قابل نمایش نیست");
            image.setImageBitmap(bitmap);
            image.setAdjustViewBounds(true);
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
                .setView(image)
                .setPositiveButton("بستن", null)
                .show();
          }
        });
  }

  void exportPdf(String path) {
    ui.task(
        () -> ui.model.repository.blob(path, false),
        value -> {
          export = (byte[]) value;
          exportAccount = ui.model.account;
          pdf.launch("asar-report.pdf");
        });
  }

  void exportExcel(String path) {
    ui.task(
        () -> ui.model.repository.blob(path, false),
        value -> {
          export = (byte[]) value;
          exportAccount = ui.model.account;
          pdf.launch("asar-report.xlsx");
        });
  }

  void pick(
      String root,
      JSONObject record,
      int tooth,
      JSONObject patient,
      String module,
      boolean takePhoto) {
    capture =
        StaffApi.obj(
            "account",
            ui.model.account,
            "area",
            ui.model.area,
            "path",
            root,
            "version",
            record.optLong("version"),
            "tooth",
            tooth,
            "patient",
            patient,
            "module",
            module);
    try {
      ui.model.repository.attachment(
          "pending-media", capture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
      return;
    }
    if (!takePhoto) {
      picker.launch(new String[] {"image/jpeg", "image/png"});
      return;
    }
    try {
      File directory = new File(ui.requireContext().getCacheDir(), "camera");
      if (!directory.isDirectory() && !directory.mkdirs())
        throw new IOException("ساخت فایل تصویر ناموفق بود");
      cameraFile = File.createTempFile("capture-", ".jpg", directory);
      capture.put("cameraPath", cameraFile.getAbsolutePath());
      ui.model.repository.attachment(
          "pending-media", capture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      camera.launch(
          FileProvider.getUriForFile(
              ui.requireContext(), BuildConfig.APPLICATION_ID + ".files", cameraFile));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
      cleanCamera();
    }
  }

  void pickClinical(String key, String slot) {
    capture =
        StaffApi.obj(
            "account",
            ui.model.account,
            "area",
            ui.model.area,
            "clinical",
            true,
            "draftKey",
            key,
            "slot",
            slot);
    try {
      ui.model.repository.attachment(
          "pending-media", capture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      picker.launch(new String[] {"application/pdf", "image/jpeg", "image/png"});
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void pickProfile() {
    capture =
        StaffApi.obj("account", ui.model.account, "area", ui.model.area, "profilePhoto", true);
    try {
      ui.model.repository.attachment(
          "pending-media", capture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      picker.launch(new String[] {"image/jpeg", "image/png"});
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void pickImport(String path, String method, String title, String area) {
    capture =
        StaffApi.obj(
            "account",
            ui.model.account,
            "area",
            area,
            "global",
            true,
            "importFile",
            true,
            "path",
            path,
            "method",
            method,
            "title",
            title);
    try {
      ui.model.repository.attachment(
          "pending-media", capture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
      picker.launch(
          new String[] {"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"});
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void stage(Uri uri, boolean fromCamera) {
    if (capture == null) restorePending();
    JSONObject context = capture;
    if (context == null
        || !context.optString("account").equals(ui.model.account)
        || ui.model.account.isEmpty()) {
      cleanCamera();
      return;
    }
    ui.task(
        () -> {
          byte[] bytes;
          try (var in = ui.requireContext().getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("تصویر قابل خواندن نیست");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1; ) {
              if (out.size() + n > 10 * 1024 * 1024)
                throw new IOException("تصویر باید کمتر از ۱۰ مگابایت باشد");
              out.write(buffer, 0, n);
            }
            bytes = out.toByteArray();
          } finally {
            if (fromCamera) cleanCamera();
          }
          String id = UUID.randomUUID().toString();
          JSONObject draft = new JSONObject(context.toString());
          if (context.optBoolean("importFile")) {
            if (bytes.length > 5 * 1024 * 1024)
              throw new IOException("فایل اکسل باید حداکثر ۵ مگابایت باشد");
            if (bytes.length < 4 || bytes[0] != 'P' || bytes[1] != 'K')
              throw new IOException("فایل XLSX معتبر انتخاب کنید");
            draft.put("attachment", id);
            ui.model.repository.attachment(id, bytes);
            ui.model.repository.draft("import:" + id, draft);
            ui.model.repository.removeAttachment("pending-media");
            return draft;
          }
          if (context.optBoolean("profilePhoto")) {
            if (bytes.length > 5 * 1024 * 1024)
              throw new IOException("تصویر حساب باید حداکثر ۵ مگابایت باشد");
            String mime = ui.requireContext().getContentResolver().getType(uri);
            if (!"image/jpeg".equals(mime) && !"image/png".equals(mime))
              throw new IOException("تصویر باید JPEG یا PNG باشد");
            draft
                .put("photo", true)
                .put("global", true)
                .put("title", "تصویر حساب من")
                .put("mime", mime)
                .put("attachment", id);
            ui.model.repository.attachment(id, bytes);
            ui.model.repository.draft("photo:" + id, draft);
            ui.model.repository.removeAttachment("pending-media");
            return draft;
          }
          if (context.optBoolean("clinical")) {
            JSONObject parent =
                ui.model.repository.drafts().optJSONObject(context.getString("draftKey"));
            if (parent == null) throw new IOException("پیش‌نویس فرم یافت نشد");
            if (bytes.length > 5 * 1024 * 1024)
              throw new IOException("پیوست فرم باید حداکثر ۵ مگابایت باشد");
            JSONArray attachments = parent.optJSONArray("attachments");
            if (attachments == null) attachments = new JSONArray();
            JSONArray updated = new JSONArray();
            for (int n = 0; n < attachments.length(); n++) {
              JSONObject item = attachments.getJSONObject(n);
              if (item.optString("slot").equals(context.optString("slot")))
                ui.model.repository.removeAttachment(item.optString("attachment"));
              else updated.put(item);
            }
            String mime = ui.requireContext().getContentResolver().getType(uri);
            if (mime == null) mime = "application/pdf";
            String name =
                mime.equals("application/pdf")
                    ? "attachment.pdf"
                    : mime.equals("image/png") ? "attachment.png" : "attachment.jpg";
            ui.model.repository.attachment(id, bytes);
            updated.put(
                StaffApi.obj(
                    "slot",
                    context.getString("slot"),
                    "attachment",
                    id,
                    "name",
                    name,
                    "mime",
                    mime));
            parent.put("attachments", updated);
            ui.model.repository.draft(context.getString("draftKey"), parent);
            ui.model.repository.removeAttachment("pending-media");
            return parent;
          }
          draft.put("photo", true);
          draft.put("title", "تصویر دندان " + context.optInt("tooth"));
          draft.put(
              "mime",
              fromCamera ? "image/jpeg" : ui.requireContext().getContentResolver().getType(uri));
          draft.put("attachment", id);
          ui.model.repository.attachment(id, bytes);
          ui.model.repository.draft("photo:" + id, draft);
          ui.model.repository.removeAttachment("pending-media");
          return draft;
        },
        value -> {
          if (((JSONObject) value).optBoolean("importFile")) reviewImport((JSONObject) value);
          else if (((JSONObject) value).optBoolean("clinical")) {
            JSONObject draft = (JSONObject) value;
            if (ui.model.area.equals(draft.optString("area")))
              ui.clinicalForm(
                  draft.getJSONObject("patient"),
                  draft.getString("module"),
                  draft.getJSONObject("section"));
            else ui.text("پیوست در پیش‌نویس‌های اردوی مربوط ذخیره شد");
          } else if (ui.model.area.equals(((JSONObject) value).optString("area")))
            review((JSONObject) value);
          else ui.text("تصویر در پیش‌نویس‌های اردوی مربوط ذخیره شد");
        });
  }

  void reviewImport(JSONObject draft) {
    ui.layout(draft.optString("title"), ui::drafts, null);
    ui.text(
        "فایل اکسل در این دستگاه نگهداری می‌شود و هنوز ارسال نشده است. هنگام ارسال، ردیف‌های معتبر"
            + " در سرور ثبت می‌شوند؛ خطاهای هر ردیف پس از پاسخ نمایش داده می‌شوند.");
    if (draft.optBoolean("uncertain"))
      ui.text(
          "نتیجه ارسال قبلی نامشخص است. ابتدا موجودی سرور را بررسی کنید؛ ارسال دوباره این فایل"
              + " متوقف است.");
    ui.button(
        "ارسال آنلاین فایل اکسل",
        () ->
            ui.task(
                () -> {
                  ui.model.repository.get("/api/user/my-accesses", true);
                  byte[] bytes = ui.model.repository.attachment(draft.getString("attachment"));
                  if (bytes == null) throw new IOException("فایل محلی یافت نشد");
                  return DraftSubmission.run(
                      ui.model.repository,
                      "import:" + draft.getString("attachment"),
                      () -> {
                        byte[] response =
                            ui.model.api.upload(
                                draft.getString("method"),
                                draft.getString("path"),
                                "file",
                                "import.xlsx",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                bytes);
                        return new JSONArray(
                            new String(response, java.nio.charset.StandardCharsets.UTF_8));
                      });
                },
                result -> {
                  JSONArray errors = (JSONArray) result;
                  ui.layout("نتیجه واردسازی اکسل", ui::more, null);
                  ui.text(
                      errors.length() == 0
                          ? "فایل پردازش شد و خطایی گزارش نشد."
                          : "ردیف‌های معتبر پردازش شدند. برای ادامه فقط ردیف‌های خطا را اصلاح و در"
                                + " یک فایل جدید ارسال کنید؛ کل فایل قبلی را دوباره ارسال نکنید.");
                  StringBuilder report = new StringBuilder();
                  for (int i = 0; i < errors.length(); i++) {
                    JSONObject row = errors.getJSONObject(i);
                    String text =
                        "ردیف " + row.optString("rowIndex") + ": " + row.optString("errorMsg");
                    ui.text(text);
                    report.append(text).append('\n');
                  }
                  if (errors.length() > 0)
                    ui.button(
                        "ذخیره گزارش خطاها",
                        () -> {
                          export =
                              report.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                          exportAccount = ui.model.account;
                          pdf.launch("asar-import-errors.txt");
                        });
                }));
  }

  void review(JSONObject draft) {
    if (draft.optBoolean("profilePhoto")) {
      new ProfileWorkflow(ui).reviewPhoto(draft);
      return;
    }
    ui.layout(draft.optString("title"), ui::drafts, null);
    ui.text(
        draft.optJSONObject("patient") == null
            ? ""
            : draft.optJSONObject("patient").optString("name"));
    ui.text("تصویر در این دستگاه ذخیره شده است و هنوز بارگذاری نشده است.");
    ui.button(
        "مشاهده تصویر پیش‌نویس",
        () -> {
          byte[] bytes = ui.model.repository.attachment(draft.optString("attachment"));
          if (bytes == null) return;
          ImageView image = new ImageView(ui.requireContext());
          android.graphics.BitmapFactory.Options options =
              new android.graphics.BitmapFactory.Options();
          options.inJustDecodeBounds = true;
          android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / 1500);
          options.inJustDecodeBounds = false;
          image.setImageBitmap(
              android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options));
          image.setAdjustViewBounds(true);
          new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
              .setView(image)
              .setPositiveButton("بستن", null)
              .show();
        });
    ui.button(
        "بررسی پرونده به‌روز",
        () ->
            ui.task(
                () -> ui.model.repository.get(draft.getString("path"), true).get("value"),
                value -> {
                  JSONObject latest = (JSONObject) value;
                  ui.layout("بررسی پرونده به‌روز", () -> review(draft), null);
                  ui.text(
                      "دندان "
                          + draft.optInt("tooth")
                          + " • "
                          + (draft.optJSONObject("patient") == null
                              ? ""
                              : draft.optJSONObject("patient").optString("name")));
                  JSONArray actions = latest.optJSONArray("actions");
                  if (actions != null)
                    for (int n = 0; n < actions.length(); n++) {
                      JSONObject action = actions.getJSONObject(n);
                      ui.text(
                          ToothChart.label(action.optString("type"))
                              + " • "
                              + (action.optBoolean("done") ? "انجام شده" : "انجام نشده"));
                    }
                  ui.button(
                      "تغییرات را بررسی کردم؛ ادامه با پرونده به‌روز",
                      () -> {
                        try {
                          draft.put("version", latest.optLong("version"));
                          ui.model.repository.draft(
                              "photo:" + draft.getString("attachment"), draft);
                          review(draft);
                        } catch (Exception e) {
                          new PatientWorkflow(ui).error(e);
                        }
                      });
                }));
    ui.button(
        "بارگذاری آنلاین",
        () ->
            ui.task(
                () -> {
                  JSONObject latest =
                      (JSONObject)
                          ui.model.repository.get(draft.getString("path"), true).get("value");
                  if (latest.optLong("version") != draft.optLong("version"))
                    throw new Exception("پرونده تغییر کرده است؛ ابتدا داده‌های جدید را بررسی کنید");
                  byte[] bytes = ui.model.repository.attachment(draft.optString("attachment"));
                  if (bytes == null) throw new IOException("تصویر محلی یافت نشد");
                  String mime = draft.optString("mime", "image/jpeg");
                  return DraftSubmission.run(
                      ui.model.repository,
                      "photo:" + draft.getString("attachment"),
                      () ->
                          ui.model.api.upload(
                              draft.getString("path")
                                  + "/images?tooth="
                                  + draft.optInt("tooth")
                                  + "&version="
                                  + draft.optLong("version"),
                              "file",
                              mime.equals("image/png") ? "tooth.png" : "tooth.jpg",
                              mime,
                              bytes));
                },
                v -> ui.dental(draft.optJSONObject("patient"), draft.optString("module"))));
  }

  void restorePending() {
    try {
      if (ui.model.account.isEmpty()) return;
      byte[] bytes = ui.model.repository.attachment("pending-media");
      if (bytes == null) return;
      capture = new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
      String path = capture.optString("cameraPath");
      if (!path.isEmpty()) {
        File candidate = new File(path);
        File directory = new File(ui.requireContext().getCacheDir(), "camera");
        if (candidate.getCanonicalPath().startsWith(directory.getCanonicalPath() + File.separator))
          cameraFile = candidate;
      }
    } catch (Exception e) {
      capture = null;
      cameraFile = null;
    }
  }

  void cleanCamera() {
    if (cameraFile != null) {
      cameraFile.delete();
      cameraFile = null;
    }
  }
}
