package app.asar.staff;

import android.widget.EditText;
import org.json.*;

final class ProfileWorkflow {
  private final WorkspaceFragment ui;

  ProfileWorkflow(WorkspaceFragment ui) {
    this.ui = ui;
  }

  void menu() {
    ui.layout("حساب من", ui::more, this::menu);
    ui.button("اطلاعات شخصی", this::personal);
    ui.button("مهارت‌ها، سلامت و تماس اضطراری", this::general);
    ui.button("تغییر تصویر حساب", () -> ui.files.pickProfile());
    ui.button("تغییر کد گروه", this::group);
    ui.button("تغییر رمز عبور", this::password);
    ui.button("تغییر شماره همراه", this::phone);
    ui.button("حذف حساب", this::removeAccount);
    ui.load(
        "/api/user/myInfo",
        false,
        value -> {
          JSONObject user = (JSONObject) value;
          ui.text(user.optString("name") + "\n" + user.optString("phone"));
        });
  }

  void removeAccount() {
    ui.layout("حذف حساب", this::menu, null);
    ui.text("حذف حساب دسترسی ورود شما را از بین می‌برد. برای تأیید عبارت «حذف حساب» را وارد کنید.");
    EditText confirmation = ui.input("تأیید حذف حساب", "", false);
    ui.button(
        "حذف حساب من",
        () -> {
          if (!confirmation.getText().toString().trim().equals("حذف حساب")) {
            new PatientWorkflow(ui).error(new Exception("عبارت تأیید را وارد کنید"));
            return;
          }
          new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
              .setMessage("حساب شما حذف شود؟")
              .setNegativeButton("انصراف", null)
              .setPositiveButton(
                  "حذف حساب", (d, w) -> ui.mutate("DELETE", "/api/user/remove", null, ui::logout))
              .show();
        });
  }

  void general() {
    ui.layout("اطلاعات تکمیلی", this::menu, null);
    ui.load(
        "/api/user/myInfo",
        false,
        value -> {
          JSONObject user = (JSONObject) value;
          JSONObject schema =
              StaffApi.obj(
                  "abilities",
                  NativeEditor.field("مهارت‌ها", "text", false),
                  "diseases",
                  NativeEditor.field("بیماری‌ها", "text", false),
                  "allergies",
                  NativeEditor.field("حساسیت‌ها", "text", false),
                  "bloodType",
                  NativeEditor.options(
                      "گروه خونی",
                      "A_PLUS",
                      "A+",
                      "A_MINUS",
                      "A-",
                      "B_PLUS",
                      "B+",
                      "B_MINUS",
                      "B-",
                      "AB_PLUS",
                      "AB+",
                      "AB_MINUS",
                      "AB-",
                      "O_PLUS",
                      "O+",
                      "O_MINUS",
                      "O-"),
                  "nearbyName",
                  NativeEditor.nullableText("نام تماس اضطراری"),
                  "nearbyRel",
                  NativeEditor.nullableText("نسبت"),
                  "nearbyPhone",
                  NativeEditor.nullableText("شماره تماس اضطراری"));
          schema.getJSONObject("bloodType").put("required", false);
          JSONObject body = new JSONObject();
          for (java.util.Iterator<String> it = schema.keys(); it.hasNext(); ) {
            String key = it.next();
            body.put(key, user.opt(key));
          }
          new PatientWorkflow(ui)
              .editor(
                  "مهارت‌ها، سلامت و تماس اضطراری",
                  "POST",
                  "/api/user/update",
                  body,
                  schema,
                  this::menu);
        });
  }

  void group() {
    ui.layout("تغییر گروه", this::menu, null);
    EditText code = ui.input("کد گروه جدید", "", false);
    ui.button(
        "ثبت گروه و ورود مجدد",
        () -> {
          String value = code.getText().toString().trim();
          if (!value.matches("[0-9]{4,6}")) {
            new PatientWorkflow(ui).error(new Exception("کد گروه معتبر وارد کنید"));
            return;
          }
          new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
              .setMessage("گروه حساب تغییر کند؟ برای دریافت دسترسی‌های جدید دوباره وارد می‌شوید.")
              .setNegativeButton("انصراف", null)
              .setPositiveButton(
                  "ثبت",
                  (d, w) -> ui.mutate("PUT", "/api/user/setGroup/" + value, null, ui::logout))
              .show();
        });
  }

  void reviewPhoto(JSONObject draft) {
    ui.layout("تصویر حساب من", ui::drafts, null);
    ui.text("تصویر به صورت پیش‌نویس در دستگاه ذخیره شده است.");
    byte[] bytes = ui.model.repository.attachment(draft.optString("attachment"));
    if (bytes == null) {
      ui.text("تصویر یافت نشد");
      return;
    }
    android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
    options.inJustDecodeBounds = true;
    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / 1000);
    options.inJustDecodeBounds = false;
    var bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    if (bitmap == null) {
      ui.text("تصویر معتبر نیست");
      return;
    }
    android.widget.ImageView image = new android.widget.ImageView(ui.requireContext());
    image.setImageBitmap(bitmap);
    image.setAdjustViewBounds(true);
    ui.add(image);
    ui.button(
        "ثبت آنلاین تصویر",
        () ->
            ui.task(
                () -> {
                  ui.model.repository.get("/api/user/myInfo", true);
                  return DraftSubmission.run(
                      ui.model.repository,
                      "photo:" + draft.getString("attachment"),
                      () ->
                          ui.model.api.upload(
                              "PUT",
                              "/api/user/setPic",
                              "file",
                              draft.optString("mime").equals("image/png")
                                  ? "profile.png"
                                  : "profile.jpg",
                              draft.optString("mime"),
                              bytes));
                },
                value -> {
                  ui.model.repository.discard("photo:" + draft.getString("attachment"));
                  menu();
                }));
  }

  void personal() {
    ui.layout("اطلاعات شخصی", this::menu, null);
    ui.load(
        "/api/user/myInfo",
        false,
        value -> {
          JSONObject user = (JSONObject) value, body = new JSONObject(), schema = new JSONObject();
          String[] fields = {
            "name",
            "fatherName",
            "birthDay",
            "field",
            "university",
            "universityYear",
            "endManageYear",
            "nid",
            "cid"
          };
          String[] labels = {
            "نام و نام خانوادگی",
            "نام پدر",
            "تاریخ تولد (YYYY/MM/DD میلادی)",
            "رشته تحصیلی",
            "دانشگاه",
            "سال ورود به دانشگاه",
            "سال پایان مدیریت",
            "کد ملی",
            "شماره شناسنامه"
          };
          for (int i = 0; i < fields.length; i++) {
            body.put(fields[i], user.opt(fields[i]));
            schema.put(
                fields[i],
                NativeEditor.field(
                    labels[i],
                    "text",
                    !fields[i].equals("endManageYear") && !fields[i].equals("universityYear")));
          }
          body.put("sex", user.optString("sex"));
          body.put("birthDay", StaffDates.millis(user.optString("birthDay")));
          schema.put("birthDay", NativeEditor.field("تاریخ تولد", "date", true));
          schema.put("sex", NativeEditor.options("جنسیت", "MALE", "آقا", "FEMALE", "خانم"));
          new PatientWorkflow(ui)
              .editor(
                  "ویرایش اطلاعات شخصی", "POST", "/api/user/updateInfo", body, schema, this::menu);
        });
  }

  void password() {
    ui.layout("تغییر رمز عبور", this::menu, null);
    EditText old = ui.input("رمز فعلی", "", true),
        replacement = ui.input("رمز جدید", "", true),
        repeat = ui.input("تکرار رمز جدید", "", true);
    ui.button(
        "ثبت رمز جدید",
        () -> {
          String value = replacement.getText().toString();
          if (value.length() < 8 || !value.equals(repeat.getText().toString())) {
            new PatientWorkflow(ui)
                .error(new Exception("رمز جدید باید حداقل ۸ نویسه باشد و با تکرار آن یکسان باشد"));
            return;
          }
          ui.mutate(
              "POST",
              "/api/user/changePassword",
              StaffApi.obj(
                  "currPassword",
                  old.getText().toString(),
                  "password",
                  value,
                  "repeatPassword",
                  value),
              ui::logout);
        });
  }

  void phone() {
    ui.layout("تغییر شماره همراه", this::menu, null);
    EditText phone = ui.input("شماره همراه جدید", "", false);
    ui.button(
        "ارسال کد تأیید",
        () ->
            ui.task(
                () ->
                    ui.model.api.json(
                        "POST",
                        "/api/user/changePhone",
                        StaffApi.obj("newPhone", phone.getText().toString())),
                value -> {
                  JSONObject result = (JSONObject) value;
                  ui.layout("تأیید شماره همراه", this::phone, null);
                  EditText code = ui.input("کد پیامک", "", false);
                  ui.button(
                      "تأیید",
                      () -> {
                        try {
                          ui.mutate(
                              "POST",
                              "/api/user/doChangePhone",
                              StaffApi.obj(
                                  "token",
                                  result.getString("token"),
                                  "code",
                                  Integer.parseInt(code.getText().toString())),
                              ui::logout);
                        } catch (Exception e) {
                          new PatientWorkflow(ui).error(e);
                        }
                      });
                }));
  }
}
