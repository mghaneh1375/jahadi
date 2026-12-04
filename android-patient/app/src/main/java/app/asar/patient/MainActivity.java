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
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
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
  private LinearProgressIndicator progress;
  private Runnable backAction, refreshAction;
  private JSONObject currentDental;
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
                if (backAction != null) backAction.run();
                else finish();
              }
            });
    getWindow()
        .setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
    store = new SecureStore(this);
    try {
      font = androidx.core.content.res.ResourcesCompat.getFont(this, R.font.shabnam);
    } catch (Exception ignored) {
    }
    byte[] session = store.get("session");
    if (session != null) {
      api.token = new String(session, StandardCharsets.UTF_8);
      areas();
    } else login();
  }

  private int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  private LinearLayout.LayoutParams spaced(int height) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, height);
    params.bottomMargin = dp(12);
    return params;
  }

  private void layout(String title) {
    busy = false;
    revision++;
    backAction =
        screen == 1
            ? (api.token.isEmpty() ? this::login : this::settings)
            : screen == 3 || screen == 6 || screen == 7
                ? this::areas
                : screen == 4 || screen == 5
                    ? this::visits
                    : screen == 8
                        ? this::settings
                        : screen == 9 || screen == 10 ? this::dentalOverview : null;
    refreshAction =
        screen == 2
            ? this::areas
            : screen == 3
                ? this::visits
                : screen == 4
                    ? this::drugs
                    : screen == 5
                        ? this::dental
                        : screen == 7 ? this::receipts : screen == 8 ? this::keys : null;
    LinearLayout outer = new LinearLayout(this);
    outer.setOrientation(LinearLayout.VERTICAL);
    outer.setBackgroundColor(Color.rgb(243, 247, 247));
    outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    ViewCompat.setOnApplyWindowInsetsListener(
        outer,
        (v, insets) -> {
          androidx.core.graphics.Insets bars =
              insets.getInsets(
                  WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
          v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
          return insets;
        });
    MaterialToolbar toolbar = new MaterialToolbar(this);
    toolbar.setTitle(title);
    toolbar.setTitleTextColor(Color.rgb(19, 78, 74));
    toolbar.setTitleCentered(true);
    if (backAction != null) {
      toolbar.setNavigationIcon(R.drawable.ic_back);
      toolbar.setNavigationContentDescription("بازگشت");
      toolbar.setNavigationOnClickListener(
          v -> {
            if (!busy) backAction.run();
          });
    }
    if (refreshAction != null) {
      toolbar
          .getMenu()
          .add("تازه‌سازی")
          .setIcon(R.drawable.ic_refresh)
          .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
      toolbar.setOnMenuItemClickListener(
          item -> {
            if (!busy) refreshAction.run();
            return true;
          });
    }
    outer.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(64)));
    progress = new LinearProgressIndicator(this);
    progress.setIndeterminate(true);
    progress.setVisibility(View.INVISIBLE);
    outer.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
    status = new TextView(this);
    status.setTextSize(12);
    status.setTextColor(Color.rgb(100, 116, 139));
    status.setPadding(dp(20), dp(4), dp(20), dp(4));
    if (font != null) status.setTypeface(font);
    outer.addView(status);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setClipToPadding(false);
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(dp(20), dp(12), dp(20), dp(24));
    scroll.addView(page, new ScrollView.LayoutParams(-1, -2));
    outer.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    if (!api.token.isEmpty()) {
      BottomNavigationView nav = new BottomNavigationView(this);
      nav.setBackgroundColor(Color.WHITE);
      nav.getMenu().add(0, 100, 0, "اردوهای من").setIcon(R.drawable.ic_areas);
      nav.getMenu().add(0, 101, 1, "رضایت‌ها").setIcon(R.drawable.ic_receipt);
      nav.getMenu().add(0, 102, 2, "تنظیمات").setIcon(R.drawable.ic_settings);
      nav.setSelectedItemId(
          screen == 7 ? 101 : screen == 6 || screen == 8 || screen == 1 ? 102 : 100);
      nav.setOnItemSelectedListener(
          item -> {
            if (busy) return false;
            if (item.getItemId() == 101) receipts();
            else if (item.getItemId() == 102) settings();
            else areas();
            return true;
          });
      outer.addView(nav);
    }
    setContentView(outer);
    ViewCompat.requestApplyInsets(outer);
  }

  private void heading(String title, String subtitle) {
    TextView h = new TextView(this);
    h.setText(title);
    h.setTextSize(23);
    h.setTextColor(Color.rgb(19, 78, 74));
    if (font != null) h.setTypeface(font, Typeface.BOLD);
    page.addView(h, spaced(-2));
    if (!subtitle.isEmpty()) {
      TextView sub = new TextView(this);
      sub.setText(subtitle);
      sub.setTextSize(14);
      sub.setTextColor(Color.rgb(100, 116, 139));
      sub.setLineSpacing(dp(4), 1);
      if (font != null) sub.setTypeface(font);
      page.addView(sub, spaced(-2));
    }
  }

  private MaterialCardView card(View content) {
    MaterialCardView card = new MaterialCardView(this);
    card.setRadius(dp(20));
    card.setCardElevation(0);
    card.setStrokeWidth(dp(1));
    card.setStrokeColor(Color.rgb(224, 235, 233));
    card.setCardBackgroundColor(Color.WHITE);
    card.addView(content);
    page.addView(card, spaced(-2));
    return card;
  }

  private TextView text(String value) {
    TextView t = new TextView(this);
    t.setText(value);
    t.setTextSize(15);
    t.setTextColor(Color.rgb(55, 65, 81));
    t.setLineSpacing(dp(5), 1);
    t.setPadding(dp(18), dp(16), dp(18), dp(16));
    t.setTextIsSelectable(true);
    if (font != null) t.setTypeface(font);
    card(t);
    return t;
  }

  private void button(String label, Runnable action) {
    MaterialButton b = new MaterialButton(this);
    b.setText(label);
    b.setTextSize(15);
    b.setAllCaps(false);
    b.setCornerRadius(dp(16));
    b.setMinHeight(dp(54));
    b.setPadding(dp(16), dp(10), dp(16), dp(10));
    b.setInsetTop(0);
    b.setInsetBottom(0);
    if (font != null) b.setTypeface(font);
    b.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    page.addView(b, spaced(-2));
  }

  private void row(String title, String details, Runnable action) {
    LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(dp(18), dp(16), dp(18), dp(16));
    TextView name = new TextView(this);
    name.setText(title);
    name.setTextSize(18);
    name.setTextColor(Color.rgb(19, 78, 74));
    if (font != null) name.setTypeface(font, Typeface.BOLD);
    content.addView(name);
    TextView body = new TextView(this);
    body.setText(details + (action == null ? "" : "\nمشاهده جزئیات  ‹"));
    body.setTextSize(14);
    body.setTextColor(Color.rgb(100, 116, 139));
    body.setPadding(0, dp(8), 0, 0);
    body.setLineSpacing(dp(4), 1);
    if (font != null) body.setTypeface(font);
    content.addView(body);
    MaterialCardView card = card(content);
    if (action != null) {
      card.setClickable(true);
      card.setFocusable(true);
      card.setOnClickListener(
          v -> {
            if (!busy) action.run();
          });
    }
  }

  private EditText input(String hint, boolean password) {
    TextInputLayout field =
        new TextInputLayout(this, null, com.google.android.material.R.attr.textInputOutlinedStyle);
    field.setHint(hint);
    field.setBoxCornerRadii(dp(14), dp(14), dp(14), dp(14));
    TextInputEditText e = new TextInputEditText(field.getContext());
    e.setSingleLine(true);
    e.setTextSize(16);
    e.setInputType(password ? 129 : android.text.InputType.TYPE_CLASS_TEXT);
    if (font != null) e.setTypeface(font);
    field.addView(e, new LinearLayout.LayoutParams(-1, -2));
    if (password) field.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
    page.addView(field, spaced(-2));
    return e;
  }

  private void run(Task task) {
    if (busy) return;
    busy = true;
    progress.setVisibility(View.VISIBLE);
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
            runOnUiThread(
                () -> {
                  busy = false;
                  progress.setVisibility(View.INVISIBLE);
                });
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
                  + (time == null ? "—" : date(new String(time, StandardCharsets.UTF_8)));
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
    currentDental = null;
    store.clear();
  }

  private String onboardingIdentifier = "";

  private void login() {
    screen = 0;
    layout("اثر • همراه بیمار");
    heading("ورود بیمار", "سلامت شما، همیشه همراه شما");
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
    heading("مراقبت‌های من", "برای مشاهده خدمات و داروها، یک اردو را انتخاب کنید.");
    load(
        "/areas",
        data -> {
          JSONArray a = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (a.length() == 0) text("هنوز اردویی ثبت نشده است");
          for (int i = 0; i < a.length(); i++) {
            JSONObject row = a.getJSONObject(i);
            row(
                row.optString("name"),
                "زمان ثبت‌نام: " + date(row.optString("registeredAt")),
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
    heading("خدمات و مراجعات", "وضعیت پذیرش و زمان مراجعه به پزشک");
    button("داروهای تجویزشده", this::drugs);
    load(
        "/areas/" + registration + "/visits",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("خدمتی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            StringBuilder details =
                new StringBuilder(r.optBoolean("recepted") ? "پذیرش شده" : "در انتظار پذیرش");
            details.append("\nزمان پذیرش: ").append(date(r.optString("receptionAt")));
            JSONArray seen = r.optJSONArray("visits");
            if (seen != null)
              for (int j = 0; j < seen.length(); j++) {
                JSONObject visit = seen.optJSONObject(j);
                if (visit == null) continue;
                details
                    .append("\nپزشک: ")
                    .append(available(visit.optString("doctorName")))
                    .append("\nزمان مراجعه: ")
                    .append(date(visit.optString("formEnteredAt")));
              }
            boolean dental = r.optBoolean("dental");
            if (dental) details.append("\nنمودار دندان‌ها، اقدامات و تصاویر");
            row(
                r.optString("moduleName"),
                details.toString(),
                dental
                    ? () -> {
                      module = r.optString("moduleId");
                      dental();
                    }
                    : null);
          }
        });
  }

  private void drugs() {
    screen = 4;
    layout("داروهای من");
    heading("داروهای تجویزشده", "دستور مصرف و وضعیت تحویل داروها");
    load(
        "/areas/" + registration + "/prescriptions",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("دارویی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject d = rows.getJSONObject(i);
            row(
                d.optString("name"),
                "تعداد: "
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
                    + (d.optBoolean("dispensed") ? "تحویل شده" : "تحویل نشده"),
                null);
          }
        });
  }

  private void dental() {
    screen = 5;
    layout("دندانپزشکی");
    load(
        "/areas/" + registration + "/dental/" + module,
        data -> renderDental(new JSONObject(new String(data, StandardCharsets.UTF_8))));
  }

  private void dentalOverview() {
    if (currentDental == null) {
      dental();
      return;
    }
    screen = 5;
    layout("دندانپزشکی");
    renderDental(currentDental);
  }

  // Separate loading from rendering so tests exercise the complete screen with synthetic records.
  void renderDental(JSONObject d) {
    currentDental = d;
    heading(
        "نمودار دندان‌ها",
        "برای دیدن همه دندان‌ها، نمودار را به چپ و راست بکشید. برای جزئیات، دندان را لمس کنید.");
    ToothChart chart = new ToothChart(this, d, number -> tooth(d, number));
    HorizontalScrollView scroll = new HorizontalScrollView(this);
    scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
    scroll.setHorizontalScrollBarEnabled(true);
    scroll.setScrollbarFadingEnabled(false);
    scroll.addView(
        chart,
        new FrameLayout.LayoutParams(
            dp("CHILD".equals(d.optString("dentition")) ? 520 : 820), dp(300)));
    MaterialCardView chartCard = card(scroll);
    // Give the chart a viewport independent of the vertical page's remaining height.
    chartCard.setLayoutParams(spaced(dp(316)));
    scroll.setLayoutParams(new FrameLayout.LayoutParams(-1, dp(316)));
    text("رنگ یکدست: انجام شده  •  راه‌راه: انجام نشده\nنقطه سبز: تصویر پیوست دارد");
    JSONArray actions = d.optJSONArray("actions");
    JSONArray images = d.optJSONArray("images");
    int total = actions == null ? 0 : actions.length(), completed = 0;
    if (actions != null)
      for (int i = 0; i < actions.length(); i++) {
        JSONObject action = actions.optJSONObject(i);
        if (action != null && action.optBoolean("done")) completed++;
      }
    heading(
        "اقدامات دندانپزشکی",
        total
            + " اقدام  •  "
            + completed
            + " انجام شده  •  "
            + (total - completed)
            + " انجام نشده");
    if (total == 0) text("هنوز اقدامی برای دندان‌ها ثبت نشده است.");
    if (actions != null)
      for (int i = 0; i < actions.length(); i++) {
        JSONObject a = actions.optJSONObject(i);
        if (a == null) continue;
        String target = a.isNull("tooth") ? "همه دندان‌ها" : "دندان " + a.optInt("tooth");
        row(
            ToothChart.label(a.optString("type")) + " • " + target,
            actionDetails(a),
            a.isNull("tooth") ? null : () -> tooth(d, a.optInt("tooth")));
      }
    if (images != null && images.length() > 0) {
      heading("تصاویر دندان‌ها", "تصویر را برای دریافت و مشاهده انتخاب کنید.");
      for (int i = 0; i < images.length(); i++) {
        JSONObject img = images.optJSONObject(i);
        if (img == null) continue;
        row(
            "تصویر دندان " + img.optInt("tooth"),
            date(img.optString("createdAt")),
            () -> image(img.optString("id")));
      }
    }
    heading("رضایت درمان", "متن رضایت را پیش از تأیید مطالعه کنید.");
    if (!d.isNull("consentAt") && !d.optString("consentAt").isEmpty())
      text("رضایت ثبت شده است\nزمان ثبت: " + date(d.optString("consentAt")));
    else if (d.optBoolean("selfConsentEligible")) button("مطالعه و تأیید رضایت", () -> consent(d));
    else text("ثبت رضایت این بیمار از طریق کادر درمان انجام می‌شود.");
  }

  private String actionDetails(JSONObject a) {
    return (a.optBoolean("done") ? "انجام شده" : "انجام نشده")
        + "\nپزشک: "
        + available(a.optString("clinicianName"))
        + "\nزمان ثبت: "
        + date(a.optString("createdAt"));
  }

  private void tooth(JSONObject d, int number) {
    screen = 10;
    layout("دندان " + number);
    heading("دندان " + number, "اقدامات ثبت‌شده و تصاویر پیوست");
    JSONArray actions = d.optJSONArray("actions");
    int count = 0;
    if (actions != null)
      for (int i = 0; i < actions.length(); i++) {
        JSONObject a = actions.optJSONObject(i);
        if (a == null || (!a.isNull("tooth") && a.optInt("tooth") != number)) continue;
        count++;
        row(
            ToothChart.label(a.optString("type")) + (a.isNull("tooth") ? " • همه دندان‌ها" : ""),
            actionDetails(a),
            null);
      }
    if (count == 0) text("اقدامی برای این دندان ثبت نشده است.");
    JSONArray images = d.optJSONArray("images");
    if (images != null)
      for (int i = 0; i < images.length(); i++) {
        JSONObject img = images.optJSONObject(i);
        if (img != null && img.optInt("tooth") == number)
          row(
              "مشاهده تصویر دندان",
              date(img.optString("createdAt")),
              () -> image(img.optString("id")));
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
          new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
              .setView(view)
              .setPositiveButton("بستن", null)
              .show();
        });
  }

  private String alias() {
    return "asar-sign-" + identity;
  }

  private void consent(JSONObject dental) {
    currentDental = dental;
    screen = 9;
    layout("رضایت دندانپزشکی");
    text(dental.optString("consentText"));
    CheckBox agree = new MaterialCheckBox(this);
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
                prepareSigningKey(() -> signConsent(dental));
              });
        });
  }

  private PublicKey generateSigningKey() throws Exception {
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
    return g.generateKeyPair().getPublic();
  }

  private void prepareSigningKey(Runnable after) throws Exception {
    JSONArray registered =
        new JSONArray(new String(api.call("GET", "/keys", null), StandardCharsets.UTF_8));
    DeviceSigningKey.Choice choice =
        DeviceSigningKey.resolve(
            new DeviceSigningKey.Keys() {
              @Override
              public PublicKey current() throws Exception {
                KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
                keys.load(null);
                if (!keys.containsAlias(alias()) || keys.getCertificate(alias()) == null)
                  return null;
                try {
                  PrivateKey key = (PrivateKey) keys.getKey(alias(), null);
                  if (key == null) return null;
                  Signature.getInstance("SHA256withECDSA").initSign(key);
                  return keys.getCertificate(alias()).getPublicKey();
                } catch (KeyPermanentlyInvalidatedException e) {
                  return null;
                }
              }

              @Override
              public PublicKey generate() throws Exception {
                return generateSigningKey();
              }
            },
            registered);
    if (!choice.registeredId.isEmpty()) {
      keyId = choice.registeredId;
      after.run();
      return;
    }
    JSONObject c =
        api.json(
            "POST",
            "/challenges",
            Api.obj(
                "kind",
                "key",
                "publicKey",
                Base64.getEncoder().encodeToString(choice.publicKey.getEncoded()),
                "name",
                Build.MANUFACTURER + " " + Build.MODEL));
    biometric(
        c,
        () -> {
          keyId = c.optString("id");
          try {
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
    heading("حساب من", "امنیت حساب و حافظه دستگاه");
    row("کلیدهای دستگاه‌ها", "مشاهده و لغو کلیدهای امضای فعال", this::keys);
    row("تغییر رمز", "به‌روزرسانی رمز ورود به حساب", () -> password(false));
    row(
        "پاک کردن حافظه محلی",
        "حذف اطلاعات دریافت‌شده از این دستگاه",
        () -> {
          String t = api.token;
          store.clear();
          try {
            store.put("session", t.getBytes(StandardCharsets.UTF_8));
          } catch (Exception ignored) {
          }
          status.setText("حافظه محلی پاک شد");
        });
    row(
        "خروج از حساب",
        "پایان دسترسی و حذف حافظه محلی",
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
    screen = 8;
    layout("کلیدهای امضا");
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
                            if (keyId.equals(k.optString("id"))) keyId = "";
                            runOnUiThread(this::keys);
                          }));
          }
        });
  }

  private void receipts() {
    screen = 7;
    layout("رسیدهای رضایت");
    load(
        "/receipts",
        data -> {
          JSONArray rows = new JSONArray(new String(data, StandardCharsets.UTF_8));
          if (rows.length() == 0) text("رسیدی ثبت نشده است");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.getJSONObject(i);
            row(
                "رسید رضایت",
                "تأیید در: " + date(r.optString("approvedAt")) + "\nدریافت فایل PDF",
                () -> export(r.optString("id")));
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
