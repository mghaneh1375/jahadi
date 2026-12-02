package app.asar.patient;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.*;
import android.security.keystore.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.*;
import androidx.core.content.ContextCompat;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Base64;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends AppCompatActivity {
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Api api = new Api();
  private SecureStore store;
  private LinearLayout page;
  private TextView status;
  private String identity = "", registration = "", module = "", keyId = "";
  private int screen = 0;
  private int revision = 0;
  private boolean busy = false;
  private Typeface font;

  interface Task {
    void run() throws Exception;
  }

  interface Loaded {
    void show(byte[] bytes) throws Exception;
  }

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getOnBackPressedDispatcher()
        .addCallback(
            this,
            new androidx.activity.OnBackPressedCallback(true) {
              public void handleOnBackPressed() {
                if (screen >= 3) areas();
                else finish();
              }
            });
    getWindow()
        .setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
    store = new SecureStore(this);
    try {
      font = Typeface.createFromAsset(getAssets(), "Shabnam-FD.ttf");
    } catch (Exception ignored) {
    }
    byte[] session = store.get("session");
    if (session != null) {
      api.token = new String(session, StandardCharsets.UTF_8);
      areas();
    } else login();
  }

  private void layout(String title) {
    busy = false;
    revision++;
    LinearLayout outer = new LinearLayout(this);
    outer.setOrientation(LinearLayout.VERTICAL);
    outer.setPadding(24, 48, 24, 24);
    outer.setBackgroundColor(Color.rgb(228, 230, 234));
    outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    TextView heading = new TextView(this);
    heading.setText(title);
    heading.setTextSize(24);
    heading.setTextColor(Color.rgb(15, 118, 110));
    if (font != null) heading.setTypeface(font);
    outer.addView(heading);
    status = new TextView(this);
    outer.addView(status);
    ScrollView scroll = new ScrollView(this);
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    scroll.addView(page);
    outer.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    setContentView(outer);
  }

  private TextView text(String value) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(16);
    t.setTextColor(Color.rgb(55, 65, 81));
    t.setPadding(16, 16, 16, 16);
    t.setTextIsSelectable(true);
    t.setBackgroundColor(Color.WHITE);
    if (font != null) t.setTypeface(font);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = 12;
    page.addView(t, p);
    return t;
  }

  private void button(String label, Runnable action) {
    Button b = new Button(this);
    b.setText(label);
    if (font != null) b.setTypeface(font);
    b.setTextColor(Color.WHITE);
    b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(20, 184, 166)));
    b.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    page.addView(b, new LinearLayout.LayoutParams(-1, -2));
  }

  private EditText input(String hint, boolean password) {
    EditText e = new EditText(this);
    e.setHint(hint);
    e.setSingleLine(true);
    e.setTextSize(16);
    if (password) e.setInputType(129);
    page.addView(e, new LinearLayout.LayoutParams(-1, -2));
    return e;
  }

  private void run(Task task) {
    if (busy) return;
    busy = true;
    status.setText("در حال دریافت…");
    worker.execute(
        () -> {
          try {
            task.run();
          } catch (Exception e) {
            runOnUiThread(
                () -> {
                  if (e instanceof Api.Failure && ((Api.Failure) e).status == 401) {
                    clearSession();
                    login();
                  } else
                    status.setText(
                        e.getMessage() == null
                            ? "عملیات ناموفق؛ دوباره تلاش کنید"
                            : e.getMessage());
                });
          } finally {
            runOnUiThread(() -> busy = false);
          }
        });
  }

  private void load(String path, Loaded result) {
    int requestRevision = revision;
    String requestToken = api.token;
    run(
        () -> {
          byte[] bytes;
          String stamp = "";
          try {
            bytes = api.call("GET", path, null);
            if (!requestToken.equals(api.token)) return;
            store.put(path, bytes);
            store.put(
                path + "time", java.time.Instant.now().toString().getBytes(StandardCharsets.UTF_8));
          } catch (java.io.IOException e) {
            if (e instanceof Api.Failure) throw e;
            bytes = store.get(path);
            if (bytes == null) throw e;
            stamp = "آفلاین • ";
          }
          byte[] time = store.get(path + "time");
          String label =
              stamp
                  + "آخرین دریافت: "
                  + (time == null ? "—" : new String(time, StandardCharsets.UTF_8));
          byte[] data = bytes;
          runOnUiThread(
              () -> {
                try {
                  if (requestRevision != revision || !requestToken.equals(api.token)) return;
                  result.show(data);
                  status.setText(label);
                } catch (Exception e) {
                  status.setText("اطلاعات قابل نمایش نیست");
                }
              });
        });
  }

  private void saveSession(JSONObject response) throws Exception {
    api.token = response.getString("token");
    store.clear();
    store.put("session", api.token.getBytes(StandardCharsets.UTF_8));
  }

  private void clearSession() {
    api.token = "";
    identity = "";
    keyId = "";
    registration = "";
    module = "";
    store.clear();
  }

  private String onboardingIdentifier = "";

  private void login() {
    screen = 0;
    layout("ورود بیمار • اثر");
    text(
        "اطلاعات بیمار باید توسط پذیرش ثبت شده باشد. در نخستین ورود، پس از بررسی امکان ورود، رمز"
            + " جدید تعیین کنید.");
    EditText id = input("شناسه", false), pass = input("رمز عبور", true);
    button(
        "ورود",
        () ->
            run(
                () -> {
                  String identifier = id.getText().toString();
                  if (store.get("onboarded:" + identifier) == null) {
                    JSONObject availability =
                        api.json("POST", "/auth/availability", Api.obj("identifier", identifier));
                    if (!availability.optBoolean("loginAvailable"))
                      throw new Exception("اطلاعات بیمار در پذیرش یافت نشد");
                    if (availability.optBoolean("passwordSetupRequired")) {
                      onboardingIdentifier = identifier;
                      runOnUiThread(() -> password(true));
                      return;
                    }
                  }
                  performLogin(identifier, pass.getText().toString());
                }));
    text("برای ثبت اطلاعات بیمار یا بازیابی رمز، به پذیرش مراجعه کنید.");
  }

  private void performLogin(String identifier, String password) throws Exception {
    JSONObject response =
        api.json("POST", "/auth/login", Api.obj("identifier", identifier, "password", password));
    saveSession(response);
    store.put("onboarded:" + identifier, new byte[] {1});
    runOnUiThread(this::areas);
  }

  private void password(boolean first) {
    screen = 1;
    layout(first ? "تنظیم رمز جدید" : "تغییر رمز");
    text("حداقل ۸ نویسه، یک عدد، یک حرف بزرگ و یک حرف کوچک انگلیسی");
    EditText old = first ? null : input("رمز فعلی", true),
        next = input("رمز جدید", true),
        repeat = input("تکرار رمز", true);
    button(
        "ثبت رمز",
        () -> {
          String replacement = next.getText().toString();
          if (!replacement.equals(repeat.getText().toString())
              || !replacement.matches("(?s)(?=.*[0-9])(?=.*[A-Z])(?=.*[a-z]).{8,}")) {
            status.setText("رمز جدید و تکرار آن را بررسی کنید");
            return;
          }
          run(
              () -> {
                if (first) {
                  api.json(
                      "POST",
                      "/auth/set-password",
                      Api.obj("identifier", onboardingIdentifier, "password", replacement));
                  performLogin(onboardingIdentifier, replacement);
                } else {
                  saveSession(
                      api.json(
                          "POST",
                          "/auth/password",
                          Api.obj(
                              "oldPassword", old.getText().toString(), "password", replacement)));
                  runOnUiThread(this::areas);
                }
              });
        });
  }

  private void areas() {
    screen = 2;
    layout("اردوهای من");
    button("تازه‌سازی ↻", this::areas);
    button("تنظیمات", this::settings);
    load(
        "/areas",
        data -> {
          JSONArray a = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (a.length() == 0) text("هنوز اردویی ثبت نشده است");
          for (int i = 0; i < a.length(); i++) {
            JSONObject row = a.getJSONObject(i);
            button(
                row.optString("name") + " • " + date(row.optString("registeredAt")),
                () -> {
                  registration = row.optString("id");
                  visits();
                });
          }
        });
  }

  private void visits() {
    screen = 3;
    layout("خدمات و مراجعات");
    button("اردوها", this::areas);
    button("تازه‌سازی ↻", this::visits);
    button("داروهای تجویزشده", this::drugs);
    load(
        "/areas/" + registration + "/visits",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("خدمتی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            text(
                r.optString("moduleName")
                    + "\n"
                    + (r.optBoolean("recepted") ? "پذیرش شده" : "در انتظار پذیرش")
                    + "\nزمان پذیرش: "
                    + date(r.optString("receptionAt")));
            JSONArray seen = r.optJSONArray("visits");
            if (seen != null)
              for (int j = 0; j < seen.length(); j++) {
                JSONObject v = seen.getJSONObject(j);
                text(
                    "پزشک: "
                        + available(v.optString("doctorName"))
                        + "\nزمان ثبت فرم: "
                        + date(v.optString("formEnteredAt")));
              }
            if (r.optBoolean("dental"))
              button(
                  "پرونده دندانپزشکی",
                  () -> {
                    module = r.optString("moduleId");
                    dental();
                  });
          }
        });
  }

  private void drugs() {
    screen = 4;
    layout("داروهای من");
    button("بازگشت", this::visits);
    button("تازه‌سازی ↻", this::drugs);
    load(
        "/areas/" + registration + "/prescriptions",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("دارویی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject d = rows.getJSONObject(i);
            text(
                d.optString("name")
                    + "\nتعداد: "
                    + d.optString("amount")
                    + "\n"
                    + d.optString("howToUse")
                    + " • "
                    + d.optString("amountOfUse")
                    + " • "
                    + d.optString("useTime")
                    + "\n"
                    + d.optString("instructions")
                    + "\nپزشک: "
                    + available(d.optString("doctorName"))
                    + "\n"
                    + (d.optBoolean("dispensed") ? "تحویل شده" : "تحویل نشده"));
          }
        });
  }

  private void dental() {
    screen = 5;
    layout("دندانپزشکی");
    button("بازگشت", this::visits);
    button("تازه‌سازی ↻", this::dental);
    load(
        "/areas/" + registration + "/dental/" + module,
        data -> {
          JSONObject d = new JSONObject(new String(data, StandardCharsets.UTF_8));
          ToothChart chart = new ToothChart(this, d, tooth -> tooth(d, tooth));
          HorizontalScrollView scroll = new HorizontalScrollView(this);
          scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
          scroll.addView(
              chart,
              new android.widget.FrameLayout.LayoutParams(
                  (int)
                      (("CHILD".equals(d.optString("dentition")) ? 520 : 820)
                          * getResources().getDisplayMetrics().density),
                  (int) (300 * getResources().getDisplayMetrics().density)));
          page.addView(scroll);
          text("برای مشاهده اقدامات و تصاویر، دندان را لمس کنید. رنگ راه‌راه: اقدام انجام‌نشده");
          if (d.optBoolean("selfConsentEligible")) button("مطالعه و تأیید رضایت", () -> consent(d));
          else text("ثبت رضایت این بیمار از طریق کادر درمان انجام می‌شود.");
        });
  }

  private void tooth(JSONObject d, int tooth) {
    layout("دندان " + tooth);
    button("نمودار", this::dental);
    JSONArray actions = d.optJSONArray("actions");
    if (actions != null)
      for (int i = 0; i < actions.length(); i++) {
        JSONObject a = actions.optJSONObject(i);
        if (a.isNull("tooth") || a.optInt("tooth") == tooth)
          text(
              ToothChart.label(a.optString("type"))
                  + (a.isNull("tooth") ? " • همه دندان‌ها" : "")
                  + "\n"
                  + (a.optBoolean("done") ? "انجام شده" : "انجام نشده")
                  + "\n"
                  + available(a.optString("clinicianName"))
                  + " • "
                  + date(a.optString("createdAt")));
      }
    JSONArray imgs = d.optJSONArray("images");
    if (imgs != null)
      for (int i = 0; i < imgs.length(); i++) {
        JSONObject image = imgs.optJSONObject(i);
        if (image.optInt("tooth") == tooth)
          button(
              "دریافت / مشاهده تصویر • " + date(image.optString("createdAt")),
              () -> image(image.optString("id")));
      }
  }

  private void image(String id) {
    String path = "/areas/" + registration + "/dental/" + module + "/images/" + id;
    load(
        path,
        bytes -> {
          android.graphics.BitmapFactory.Options options =
              new android.graphics.BitmapFactory.Options();
          options.inJustDecodeBounds = true;
          android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          options.inSampleSize = Math.max(1, Math.max(options.outWidth, options.outHeight) / 1600);
          options.inJustDecodeBounds = false;
          android.graphics.Bitmap bitmap =
              android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
          if (bitmap == null) throw new Exception("تصویر نامعتبر");
          ImageView view = new ImageView(this);
          view.setImageBitmap(bitmap);
          view.setAdjustViewBounds(true);
          new AlertDialog.Builder(this).setView(view).setPositiveButton("بستن", null).show();
        });
  }

  private String alias() {
    return "asar-sign-" + identity;
  }

  private void consent(JSONObject dental) {
    layout("رضایت دندانپزشکی");
    text(dental.optString("consentText"));
    CheckBox agree = new CheckBox(this);
    agree.setText("متن را خواندم و رضایت دارم");
    page.addView(agree);
    button(
        "تأیید با احراز هویت دستگاه",
        () -> {
          if (!agree.isChecked()) {
            status.setText("ابتدا متن رضایت را مطالعه و تأیید کنید");
            return;
          }
          if (BiometricManager.from(this)
                  .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
              != BiometricManager.BIOMETRIC_SUCCESS) {
            status.setText("زیست‌سنجی قوی در دسترس نیست؛ به کادر درمان مراجعه کنید");
            return;
          }
          run(
              () -> {
                JSONObject me = api.json("GET", "/me", null);
                identity = me.getString("patientId");
                byte[] saved = store.get("keyId");
                keyId = saved == null ? "" : new String(saved, StandardCharsets.UTF_8);
                if (keyId.isEmpty()) registerKey(() -> signConsent(dental));
                else signConsent(dental);
              });
        });
    button("بازگشت", this::dental);
  }

  private void registerKey(Runnable after) throws Exception {
    KeyPairGenerator g = KeyPairGenerator.getInstance("EC", "AndroidKeyStore");
    KeyGenParameterSpec.Builder b =
        new KeyGenParameterSpec.Builder(alias(), KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(new java.security.spec.ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true);
    if (Build.VERSION.SDK_INT >= 30)
      b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
    else b.setUserAuthenticationValidityDurationSeconds(-1);
    g.initialize(b.build());
    KeyPair pair = g.generateKeyPair();
    JSONObject c =
        api.json(
            "POST",
            "/challenges",
            Api.obj(
                "kind",
                "key",
                "publicKey",
                Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()),
                "name",
                Build.MANUFACTURER + " " + Build.MODEL));
    biometric(
        c,
        () -> {
          keyId = c.optString("id");
          try {
            store.put("keyId", keyId.getBytes(StandardCharsets.UTF_8));
            after.run();
          } catch (Exception e) {
            runOnUiThread(() -> status.setText("ثبت کلید کامل نشد؛ دوباره تلاش کنید"));
          }
        });
  }

  private void signConsent(JSONObject dental) {
    try {
      JSONObject c =
          api.json(
              "POST",
              "/challenges",
              Api.obj(
                  "kind",
                  "consent",
                  "registrationId",
                  registration,
                  "moduleId",
                  module,
                  "keyId",
                  keyId));
      if (!c.optString("consentText").equals(dental.optString("consentText")))
        throw new Exception("متن رضایت تغییر کرده است؛ دوباره مطالعه کنید");
      biometric(
          c,
          () ->
              runOnUiThread(
                  () -> {
                    status.setText("رضایت با موفقیت ثبت شد");
                    receipts();
                  }));
    } catch (Exception e) {
      runOnUiThread(() -> status.setText("تأیید انجام نشد؛ اتصال و کلید دستگاه را بررسی کنید"));
    }
  }

  private void biometric(JSONObject challenge, Runnable after) throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    Signature signature = Signature.getInstance("SHA256withECDSA");
    signature.initSign((PrivateKey) ks.getKey(alias(), null));
    runOnUiThread(
        () -> {
          BiometricPrompt prompt =
              new BiometricPrompt(
                  this,
                  ContextCompat.getMainExecutor(this),
                  new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(
                        BiometricPrompt.AuthenticationResult result) {
                      run(
                          () -> {
                            Signature s = result.getCryptoObject().getSignature();
                            s.update(Base64.getDecoder().decode(challenge.getString("payload")));
                            api.json(
                                "POST",
                                "/challenges/" + challenge.getString("id") + "/complete",
                                Api.obj("signature", Base64.getEncoder().encodeToString(s.sign())));
                            after.run();
                          });
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence message) {
                      status.setText(message);
                    }
                  });
          prompt.authenticate(
              new BiometricPrompt.PromptInfo.Builder()
                  .setTitle("تأیید رضایت / ثبت کلید")
                  .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                  .setNegativeButtonText("انصراف")
                  .build(),
              new BiometricPrompt.CryptoObject(signature));
        });
  }

  private void settings() {
    screen = 6;
    layout("تنظیمات");
    button("اردوهای من", this::areas);
    button("رسیدهای رضایت", this::receipts);
    button("کلیدهای دستگاه‌ها", this::keys);
    button("تغییر رمز", () -> password(false));
    button(
        "پاک کردن حافظه محلی",
        () -> {
          String t = api.token;
          store.clear();
          try {
            store.put("session", t.getBytes(StandardCharsets.UTF_8));
          } catch (Exception ignored) {
          }
          status.setText("حافظه محلی پاک شد");
        });
    button(
        "خروج",
        () -> {
          String t = api.token;
          worker.execute(
              () -> {
                try {
                  Api logoutApi = new Api();
                  logoutApi.token = t;
                  logoutApi.call("POST", "/auth/logout", Api.obj());
                } catch (Exception ignored) {
                }
              });
          clearSession();
          login();
        });
  }

  private void keys() {
    layout("کلیدهای امضا");
    button("بازگشت", this::settings);
    load(
        "/keys",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          for (int i = 0; i < rows.length(); i++) {
            JSONObject k = rows.getJSONObject(i);
            text(k.optString("name") + " • " + (k.optBoolean("revoked") ? "لغو شده" : "فعال"));
            if (!k.optBoolean("revoked"))
              button(
                  "لغو این کلید",
                  () ->
                      run(
                          () -> {
                            api.call("DELETE", "/keys/" + k.getString("id"), null);
                            store.put("keyId", new byte[0]);
                            runOnUiThread(this::keys);
                          }));
          }
        });
  }

  private void receipts() {
    layout("رسیدهای رضایت");
    button("بازگشت", this::settings);
    load(
        "/receipts",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("رسیدی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            button(
                "دریافت PDF • " + date(r.optString("approvedAt")), () -> export(r.optString("id")));
          }
        });
  }

  private byte[] exportData;

  private void export(String id) {
    load(
        "/receipts/" + id + ".pdf",
        data -> {
          exportData = data;
          Intent intent =
              new Intent(Intent.ACTION_CREATE_DOCUMENT)
                  .setType("application/pdf")
                  .addCategory(Intent.CATEGORY_OPENABLE)
                  .putExtra(Intent.EXTRA_TITLE, "asar-consent.pdf");
          startActivityForResult(intent, 10);
        });
  }

  @Override
  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (request == 10 && result == RESULT_OK && data != null && exportData != null) {
      try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData())) {
        out.write(exportData);
        status.setText("رسید ذخیره شد");
      } catch (Exception e) {
        status.setText("ذخیره نشد");
      }
      exportData = null;
    }
  }

  private static String available(String value) {
    return value == null || value.isEmpty() || value.equals("null") ? "ثبت نشده" : value;
  }

  private static String date(String value) {
    if (value == null || value.isEmpty()) return "ثبت نشده";
    try {
      long millis =
          value.endsWith("Z")
              ? java.time.Instant.parse(value).toEpochMilli()
              : java.time.LocalDateTime.parse(value)
                  .atZone(java.time.ZoneId.of("Asia/Tehran"))
                  .toInstant()
                  .toEpochMilli();
      android.icu.util.Calendar cal =
          android.icu.util.Calendar.getInstance(
              new android.icu.util.ULocale("fa_IR@calendar=persian"));
      cal.setTimeZone(android.icu.util.TimeZone.getTimeZone("Asia/Tehran"));
      cal.setTimeInMillis(millis);
      android.icu.text.SimpleDateFormat f =
          new android.icu.text.SimpleDateFormat(
              "yyyy/MM/dd HH:mm", new android.icu.util.ULocale("fa_IR@calendar=persian"));
      f.setCalendar(cal);
      return f.format(new java.util.Date(millis));
    } catch (Exception e) {
      return value;
    }
  }

  @Override
  protected void onDestroy() {
    worker.shutdown();
    super.onDestroy();
  }
}
