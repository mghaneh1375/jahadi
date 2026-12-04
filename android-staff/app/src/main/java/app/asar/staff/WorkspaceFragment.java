package app.asar.staff;

import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.core.view.*;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.textfield.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

public final class WorkspaceFragment extends Fragment {
  StaffViewModel model;
  private SecureStore store;
  StaffFiles files;

  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    files = new StaffFiles(this);
  }

  private LinearLayout shell, page;
  private TextView status;
  private boolean busy;
  private int generation;
  private Runnable back, refresh;
  private final Handler main = new Handler(Looper.getMainLooper());

  interface Work {
    Object run() throws Exception;
  }

  interface Show {
    void run(Object value) throws Exception;
  }

  int dp(int value) {
    return Math.round(value * getResources().getDisplayMetrics().density);
  }

  @Override
  public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle state) {
    model = new ViewModelProvider(requireActivity()).get(StaffViewModel.class);
    store = new SecureStore(requireContext());
    if (model.repository == null) model.repository = new StaffRepository(model.api, store);
    shell = new LinearLayout(requireContext());
    shell.setOrientation(LinearLayout.VERTICAL);
    shell.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    shell.setBackgroundColor(Color.rgb(243, 247, 247));
    ViewCompat.setOnApplyWindowInsetsListener(
        shell,
        (view, insets) -> {
          var bars =
              insets.getInsets(
                  WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.ime());
          view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
          return insets;
        });
    if (model.account.isEmpty()) {
      try {
        byte[] bytes = store.get("session:" + BuildConfig.API_BASE_URL);
        if (bytes != null) {
          JSONObject session = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
          String token = session.getString("token");
          JSONObject payload =
              new JSONObject(
                  new String(
                      android.util.Base64.decode(
                          token.split("\\.")[1], android.util.Base64.URL_SAFE),
                      StandardCharsets.UTF_8));
          if (payload.optLong("exp") * 1000 > System.currentTimeMillis()) {
            model.api.token = token;
            model.account = session.getString("account");
            model.repository.account = model.account;
          }
        }
      } catch (Exception ignored) {
      }
    }
    return shell;
  }

  @Override
  public void onViewCreated(View view, Bundle state) {
    super.onViewCreated(view, state);
    main.post(this::showInitialScreen);
  }

  private void showInitialScreen() {
    if (shell == null) return;
    if (model.account.isEmpty()) login();
    else areas();
  }

  @Override
  public void onDestroyView() {
    generation++;
    shell = null;
    super.onDestroyView();
  }

  boolean handleBack() {
    if (busy) return true;
    if (back == null) return false;
    back.run();
    return true;
  }

  void layout(String title, Runnable parent, Runnable reload) {
    generation++;
    busy = false;
    back = parent;
    refresh = reload;
    shell.removeAllViews();
    MaterialToolbar toolbar = new MaterialToolbar(requireContext());
    toolbar.setTitle(title);
    toolbar.setTitleCentered(true);
    if (parent != null) {
      toolbar.setNavigationIcon(R.drawable.ic_back);
      toolbar.setNavigationContentDescription("بازگشت");
      toolbar.setNavigationOnClickListener(
          v -> {
            if (!busy) parent.run();
          });
    }
    if (reload != null) {
      toolbar
          .getMenu()
          .add("تازه‌سازی")
          .setIcon(R.drawable.ic_refresh)
          .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
      toolbar.setOnMenuItemClickListener(
          item -> {
            if (!busy) reload.run();
            return true;
          });
    }
    shell.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(64)));
    status = new TextView(requireContext());
    status.setPadding(dp(20), dp(6), dp(20), dp(6));
    shell.addView(status);
    ScrollView scroll = new ScrollView(requireContext());
    page = new LinearLayout(requireContext());
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(dp(20), dp(12), dp(20), dp(24));
    scroll.addView(page);
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    if (!model.account.isEmpty() && !model.area.isEmpty()) {
      BottomNavigationView nav = new BottomNavigationView(requireContext());
      nav.setLabelVisibilityMode(
          com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED);
      nav.getMenu().add(0, 1, 0, "خانه").setIcon(R.drawable.ic_home);
      nav.getMenu().add(0, 2, 1, "بیماران").setIcon(R.drawable.ic_people);
      nav.getMenu().add(0, 3, 2, "ماژول‌ها").setIcon(R.drawable.ic_receipt);
      nav.getMenu().add(0, 4, 3, "بیشتر").setIcon(R.drawable.ic_settings);
      nav.setSelectedItemId(
          title.equals("بیماران")
              ? 2
              : title.equals("ماژول‌ها") ? 3 : title.equals("بیشتر") ? 4 : 1);
      nav.setOnItemSelectedListener(
          item -> {
            if (busy) return false;
            switch (item.getItemId()) {
              case 1:
                home();
                break;
              case 2:
                if (model.owner || model.permissions.optBoolean("dispatcher")) patients("", 0);
                else modules();
                break;
              case 3:
                modules();
                break;
              default:
                more();
            }
            return true;
          });
      shell.addView(nav);
    }
  }

  void inContainer(LinearLayout container, Work render) throws Exception {
    LinearLayout previous = page;
    page = container;
    try {
      render.run();
    } finally {
      page = previous;
    }
  }

  void watchInputs(Runnable changed) {
    ClinicalForm.watch(page, changed);
  }

  void add(View view) {
    page.addView(view);
  }

  void text(String value) {
    TextView t = new TextView(requireContext());
    t.setText(value);
    t.setTextSize(16);
    t.setTextColor(0xff374151);
    t.setPadding(dp(18), dp(16), dp(18), dp(16));
    t.setTextIsSelectable(true);
    MaterialCardView card = new MaterialCardView(requireContext());
    card.setRadius(dp(18));
    card.setCardElevation(0);
    card.setStrokeWidth(dp(1));
    card.setStrokeColor(0xffe0ebe9);
    card.addView(t);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = dp(12);
    page.addView(card, p);
  }

  MaterialButton button(String label, Runnable action) {
    MaterialButton b = new MaterialButton(requireContext());
    b.setText(label);
    b.setCornerRadius(dp(16));
    b.setMinHeight(dp(52));
    b.setOnClickListener(
        v -> {
          if (!busy) action.run();
        });
    page.addView(b, new LinearLayout.LayoutParams(-1, -2));
    return b;
  }

  MaterialButton navigation(String label, Runnable action) {
    MaterialButton button = button(label, action);
    button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffffffff));
    button.setTextColor(0xff0f766e);
    button.setStrokeColor(android.content.res.ColorStateList.valueOf(0xffdce7e5));
    button.setStrokeWidth(dp(1));
    button.setElevation(0);
    return button;
  }

  EditText input(String label, String value, boolean password) {
    TextInputLayout box =
        new TextInputLayout(
            requireContext(), null, com.google.android.material.R.attr.textInputOutlinedStyle);
    box.setHint(label);
    TextInputEditText input = new TextInputEditText(box.getContext());
    input.setText(value);
    input.setInputType(
        password
            ? 129
            : android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
    box.addView(input);
    if (password) box.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = dp(12);
    page.addView(box, p);
    return input;
  }

  void task(Work work, Show show) {
    if (busy) return;
    busy = true;
    int version = generation;
    status.setText("در حال انجام…");
    Map<View, Boolean> controls = new java.util.IdentityHashMap<>();
    freeze(page, controls);
    model.worker.execute(
        () -> {
          try {
            Object value = work.run();
            main.post(
                () -> {
                  if (!isAdded() || shell == null || version != generation) return;
                  busy = false;
                  controls.forEach(View::setEnabled);
                  try {
                    status.setText("");
                    show.run(value);
                  } catch (Exception e) {
                    status.setText("اطلاعات قابل نمایش نیست");
                  }
                });
          } catch (Exception e) {
            main.post(
                () -> {
                  if (!isAdded() || version != generation) return;
                  busy = false;
                  controls.forEach(View::setEnabled);
                  if (e instanceof StaffApi.Failure && ((StaffApi.Failure) e).status == 401) {
                    model.api.token = "";
                    model.account = "";
                    model.repository.account = "";
                    model.area = "";
                    store.remove("session:" + BuildConfig.API_BASE_URL);
                    login();
                  } else
                    status.setText(e.getMessage() == null ? "عملیات ناموفق بود" : e.getMessage());
                });
          }
        });
  }

  static void freeze(View view, Map<View, Boolean> controls) {
    controls.put(view, view.isEnabled());
    view.setEnabled(false);
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        freeze(((ViewGroup) view).getChildAt(i), controls);
  }

  void load(String path, boolean force, Show show) {
    task(
        () -> model.repository.get(path, force),
        result -> {
          JSONObject envelope = (JSONObject) result;
          show.run(envelope.get("value"));
          status.setText(
              (envelope.optBoolean("offline") ? "آفلاین • " : "")
                  + "آخرین دریافت: "
                  + StaffDates.date(
                      java.time.Instant.ofEpochMilli(envelope.getLong("fetchedAt")).toString()));
        });
  }

  void mutate(String method, String path, Object body, Runnable after) {
    task(
        () -> {
          if (model.account.isEmpty() || path.startsWith("/api/user/"))
            return model.api.json(method, path, body);
          String key = "operation:" + method + ":" + path;
          JSONObject pending = model.repository.drafts().optJSONObject(key);
          model.repository.get("/api/user/my-accesses", true);
          if (pending == null)
            model.repository.draft(
                key,
                StaffApi.obj(
                    "operation",
                    true,
                    "title",
                    "بررسی نتیجه عملیات",
                    "area",
                    NativeSubmission.area(
                        path,
                        body instanceof JSONObject ? (JSONObject) body : new JSONObject(),
                        model.area),
                    "global",
                    NativeSubmission.global(path),
                    "method",
                    method,
                    "path",
                    path));
          return DraftSubmission.run(
              model.repository, key, () -> model.api.json(method, path, body));
        },
        v -> {
          status.setText("ثبت شد");
          after.run();
        });
  }

  void login() {
    layout("اثر • همکاران", null, null);
    text("ورود مسئول منطقه و جهادگر");
    EditText nid = input("کد ملی", "", false), password = input("رمز عبور", "", true);
    button(
        "ورود",
        () ->
            task(
                () -> {
                  Object token =
                      model.api.json(
                          "POST",
                          "/api/user/signIn",
                          StaffApi.obj(
                              "nid",
                              nid.getText().toString(),
                              "password",
                              password.getText().toString()));
                  model.api.token = String.valueOf(token);
                  JSONObject me = (JSONObject) model.api.json("GET", "/api/user/myInfo", null);
                  return me;
                },
                value -> {
                  JSONObject me = (JSONObject) value;
                  model.account = me.getString("id");
                  model.repository.account = model.account;
                  store.put(
                      "session:" + BuildConfig.API_BASE_URL,
                      StaffApi.obj("account", model.account, "token", model.api.token)
                          .toString()
                          .getBytes(StandardCharsets.UTF_8));
                  areas();
                }));
    button("بازیابی رمز عبور", this::recovery);
  }

  void recovery() {
    layout("بازیابی رمز", this::login, null);
    EditText nid = input("کد ملی", "", false);
    button(
        "ارسال کد",
        () ->
            task(
                () ->
                    model.api.json(
                        "POST",
                        "/api/user/forgetPassword",
                        StaffApi.obj("nid", nid.getText().toString())),
                value -> {
                  JSONObject response = (JSONObject) value;
                  String token = response.optString("token");
                  layout("تأیید کد", this::recovery, null);
                  EditText code = input("کد پیامک", "", false);
                  button(
                      "بررسی کد",
                      () ->
                          task(
                              () ->
                                  model.api.json(
                                      "POST",
                                      "/api/user/checkForgetPassCode",
                                      StaffApi.obj(
                                          "nid",
                                          nid.getText().toString(),
                                          "token",
                                          token,
                                          "code",
                                          Integer.parseInt(code.getText().toString()))),
                              v -> {
                                layout("رمز جدید", this::recovery, null);
                                EditText pass = input("رمز عبور جدید", "", true),
                                    repeat = input("تکرار رمز", "", true);
                                button(
                                    "ثبت رمز",
                                    () ->
                                        mutate(
                                            "POST",
                                            "/api/user/resetPassword",
                                            StaffApi.obj(
                                                "nid",
                                                nid.getText().toString(),
                                                "token",
                                                token,
                                                "code",
                                                Integer.parseInt(code.getText().toString()),
                                                "password",
                                                pass.getText().toString(),
                                                "repeatPassword",
                                                repeat.getText().toString()),
                                            this::login));
                              }));
                }));
  }

  void areas() {
    model.permissions = new JSONObject();
    model.owner = false;
    model.area = "";
    layout("اردوهای من", null, () -> areas());
    button("ابزارهای حساب و دسترسی‌های واگذارشده", this::accountTools);
    task(
        () -> {
          JSONArray owned = new JSONArray(), assigned = new JSONArray();
          Exception first = null;
          try {
            assigned =
                (JSONArray)
                    model.repository.get("/api/region/user/myCartableAreas", false).get("value");
          } catch (StaffApi.Failure e) {
            if (e.status != 403) throw e;
          } catch (java.io.IOException e) {
            first = e;
          }
          try {
            owned =
                (JSONArray)
                    model.repository.get("/api/region/manage/myCartableAreas", false).get("value");
          } catch (StaffApi.Failure e) {
            if (e.status != 403) throw e;
          } catch (java.io.IOException e) {
            if (first != null) throw e;
          }
          return AreaDiscovery.merge(assigned, owned);
        },
        value -> {
          JSONArray trips = (JSONArray) value;
          for (int i = 0; i < trips.length(); i++) {
            JSONObject trip = trips.getJSONObject(i);
            JSONArray rows = trip.optJSONArray("areas");
            if (rows == null) continue;
            for (int j = 0; j < rows.length(); j++) {
              JSONObject area = rows.getJSONObject(j);
              model.repository.areaNames.put(area.optString("id"), area.optString("name"));
              button(
                  area.optString("name") + " • " + trip.optString("name"),
                  () -> {
                    model.area = area.optString("id");
                    model.areaName = area.optString("name");
                    model.owner = model.account.equals(area.optString("ownerId"));
                    openArea();
                  });
            }
          }
          if (trips.length() == 0) text("اردویی در دسترس نیست");
        });
  }

  void accountTools() {
    layout("ابزارهای حساب", this::areas, null);
    navigation("حساب من و امنیت", () -> new ProfileWorkflow(this).menu());
    navigation("کارنامه و اردوهای قبلی", () -> new ReportsWorkflow(this).staff());
    navigation("یادداشت‌های من", () -> new NotesWorkflow(this).list(0));
    navigation("انبار دارو", () -> new WarehouseWorkflow(this, false).open());
    navigation("انبار تجهیزات", () -> new WarehouseWorkflow(this, true).open());
    navigation("پیگیری ارجاعات خارج اردو", () -> new ExternalReferralWorkflow(this).open());
    navigation("پیش‌نویس‌ها", this::drafts);
    navigation("خروج", this::logout);
  }

  void openArea() {
    openArea(false);
  }

  void openArea(boolean force) {
    layout(model.areaName, this::areas, null);
    load(
        "/api/region/user/staticAccesses/" + model.area,
        force,
        value -> {
          model.permissions = (JSONObject) value;
          home();
        });
  }

  void home() {
    layout(model.areaName, this::areas, () -> openArea(true));
    text(model.owner ? "مسئول منطقه" : "جهادگر • دسترسی بر اساس وظایف این منطقه");
    navigation("انتخاب اردو", this::areas);
    if (model.owner || model.permissions.optBoolean("dispatcher"))
      navigation("بیماران", () -> patients("", 0));
    navigation("ماژول‌ها", this::modules);
    if (model.permissions.optBoolean("trainer"))
      navigation("آموزش بیماران", () -> new DutyWorkflow(this).queue("trainer", "", 0, ""));
    if (model.permissions.optBoolean("insurance"))
      navigation("بیمه بیماران", () -> new DutyWorkflow(this).queue("insurance", "", 0, ""));
    if (model.permissions.optBoolean("pharmacy"))
      navigation("داروخانه و تحویل نسخه", () -> new DutyWorkflow(this).pharmacy(0, ""));
    navigation("پیش‌نویس‌ها", this::drafts);
    navigation("یادداشت‌های من", () -> new NotesWorkflow(this).list(0));
    navigation("پیگیری ارجاعات خارج اردو", () -> new ExternalReferralWorkflow(this).open());
  }

  static JSONArray rows(Object value) throws JSONException {
    if (value instanceof JSONArray) return (JSONArray) value;
    if (value instanceof JSONObject) {
      JSONObject object = (JSONObject) value;
      for (String key : new String[] {"patients", "content", "areas", "data"})
        if (object.optJSONArray(key) != null) return object.getJSONArray(key);
    }
    return new JSONArray();
  }

  void patients(String search, int pageIndex) {
    layout("بیماران", this::home, () -> patients(search, pageIndex));
    EditText key = input("جستجوی بیمار", search, false);
    button("جستجو", () -> patients(key.getText().toString(), 0));
    if (model.owner || model.permissions.optBoolean("dispatcher"))
      button("ثبت بیمار / افزودن به اردو", () -> new PatientWorkflow(this).lookup());
    load(
        "/api/region/patient/getPatients/"
            + model.area
            + "?pageIndex="
            + pageIndex
            + "&pageSize=20&needTotalElements=true&search="
            + StaffApi.query(search),
        false,
        value -> {
          JSONArray patients = rows(value);
          for (int i = 0; i < patients.length(); i++) {
            JSONObject r = patients.getJSONObject(i);
            JSONObject p = r.optJSONObject("patientInfo");
            if (p == null) p = r.optJSONObject("patient");
            if (p == null) p = r;
            JSONObject patient = p;
            button(
                patient.optString("name", "بیمار") + " • " + patient.optString("patientNo"),
                () -> patient(patient));
          }
          if (patients.length() == 0) text("بیماری یافت نشد");
          if (patients.length() == 20) button("صفحه بعد", () -> patients(search, pageIndex + 1));
          if (pageIndex > 0) button("صفحه قبل", () -> patients(search, pageIndex - 1));
        });
  }

  void patient(JSONObject p) {
    layout(p.optString("name"), () -> patients("", 0), () -> patient(p));
    text("شماره پرونده: " + p.optString("patientNo") + "\nشناسه: " + p.optString("identifier"));
    String id = p.optString("id");
    button("مسیر مراجعات", () -> new PatientWorkflow(this).journey(p));
    if (model.owner || model.permissions.optBoolean("dispatcher"))
      button(
          "ویرایش مشخصات",
          () -> {
            try {
              new PatientWorkflow(this).editPatient(p);
            } catch (Exception e) {
              new PatientWorkflow(this).error(e);
            }
          });
    if (model.owner) button("ارجاع به خدمات", () -> new PatientWorkflow(this).refer(p));
    if (model.permissions.optBoolean("trainer"))
      button("وضعیت آموزش", () -> new PatientWorkflow(this).education(p));
    if (model.permissions.optBoolean("insurance"))
      button("ثبت بیمه", () -> new PatientWorkflow(this).insurance(p));
    button("دریافت پرونده برای استفاده آفلاین", () -> downloadPatient(id, p.optString("name")));
    load(
        "/api/region/patient/getPatientReferrals/" + model.area + "/" + id,
        false,
        value -> {
          JSONArray refs = rows(value);
          for (int i = 0; i < refs.length(); i++) {
            JSONObject ref = refs.getJSONObject(i);
            button(
                ref.optString("moduleName", "خدمات")
                    + " • "
                    + (ref.optBoolean("recepted") ? "پذیرش شده" : "در انتظار پذیرش"),
                () -> modulePatient(p, ref));
          }
        });
  }

  void downloadPatient(String id, String name) {
    task(
        () -> {
          model.repository.beginDownload();
          try {
            JSONArray refs =
                (JSONArray)
                    model
                        .repository
                        .get(
                            "/api/region/patient/getPatientReferrals/" + model.area + "/" + id,
                            true)
                        .get("value");
            int count = 0;
            for (int i = 0; i < refs.length(); i++) {
              String module = refs.getJSONObject(i).getString("moduleId");
              try {
                JSONObject def =
                    (JSONObject)
                        model
                            .repository
                            .get(
                                "/api/region/module/getModuleInArea/" + model.area + "/" + module,
                                true)
                            .get("value");
                JSONArray sections = def.optJSONArray("subModules");
                if ("DENTAL".equals(def.optString("kind"))) {
                  model.repository.get(
                      "/api/region/dental/" + model.area + "/" + module + "/" + id, true);
                  count++;
                }
                if (sections != null)
                  for (int j = 0; j < sections.length(); j++) {
                    String section = sections.getJSONObject(j).getString("id");
                    model.repository.get(
                        "/api/region/module/getSubModule/"
                            + model.area
                            + "/"
                            + module
                            + "/"
                            + section
                            + "?patientId="
                            + id,
                        true);
                    try {
                      model.repository.form(
                          "/api/region/patient/getPatientForm/"
                              + model.area
                              + "/"
                              + module
                              + "/"
                              + section
                              + "/"
                              + id,
                          true);
                    } catch (StaffApi.Failure e) {
                      if (e.status != 400 && e.status != 404) throw e;
                    }
                    count++;
                  }
              } catch (StaffApi.Failure e) {
                if (e.status != 403) throw e;
              }
            }
            model.repository.finishDownload(model.area, id, name);
            return count;
          } finally {
            model.repository.cancelDownload();
          }
        },
        v -> status.setText(v + " بخش قابل دسترس دریافت شد؛ تصاویر جداگانه دریافت می‌شوند"));
  }

  void modules() {
    layout("ماژول‌ها", this::home, this::modules);
    load(
        "/api/region/module/getTabsInArea/" + model.area,
        false,
        value -> {
          JSONObject tabs = (JSONObject) value;
          for (Iterator<String> it = tabs.keys(); it.hasNext(); ) {
            String key = it.next();
            String name = key;
            button(name, () -> moduleTab(name));
          }
        });
  }

  void moduleTab(String tab) {
    layout(tab, this::modules, () -> moduleTab(tab));
    load(
        "/api/region/module/getModulesInTab/" + model.area + "?tabName=" + StaffApi.query(tab),
        false,
        value -> {
          JSONArray list = rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject m = list.getJSONObject(i);
            button(m.optString("moduleName"), () -> queue(m, false));
          }
        });
  }

  void queue(JSONObject module, boolean received) {
    queue(module, received, "", 0);
  }

  void queue(JSONObject module, boolean received, String search, int index) {
    layout(
        module.optString("moduleName"),
        this::modules,
        () -> queue(module, received, search, index));
    button(
        received ? "در انتظار پذیرش" : "پذیرش‌شده‌ها", () -> queue(module, !received, search, 0));
    if ("DENTAL".equals(module.optString("kind")))
      button("رصد اردو و عملکرد پزشکان", () -> new ReportsWorkflow(this).dental(module));
    EditText query = input("جستجوی بیمار", search, false);
    button("جستجو", () -> queue(module, received, query.getText().toString(), 0));
    load(
        "/api/region/patient/getModulePatients/"
            + model.area
            + "/"
            + module.optString("moduleId")
            + "?justRecepted="
            + received
            + "&justUnRecepted="
            + !received
            + "&needTotalElements=true&pageIndex="
            + index
            + "&pageSize=20"
            + (search.isEmpty() ? "" : "&search=" + StaffApi.query(search)),
        false,
        value -> {
          JSONArray list = rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i);
            JSONObject p = row.optJSONObject("patientInfo");
            if (p == null) p = row.optJSONObject("patient");
            if (p == null) p = row;
            JSONObject patient = p;
            button(
                patient.optString("name", "بیمار"),
                () ->
                    modulePatient(
                        patient,
                        StaffApi.obj(
                            "moduleId",
                            module.optString("moduleId"),
                            "moduleName",
                            module.optString("moduleName"),
                            "recepted",
                            received,
                            "kind",
                            module.optString("kind"),
                            "hasDoctorAccess",
                            StaffPermissions.doctor(module, model.owner),
                            "hasSecretaryAccess",
                            StaffPermissions.reception(module, model.owner))));
          }
          if (list.length() == 0) text("بیماری یافت نشد");
          long total =
              value instanceof JSONObject ? ((JSONObject) value).optLong("totalElements", -1) : -1;
          if (total > (index + 1) * 20L || (total < 0 && list.length() == 20))
            button("صفحه بعد", () -> queue(module, received, search, index + 1));
          if (index > 0) button("صفحه قبل", () -> queue(module, received, search, index - 1));
        });
  }

  void modulePatient(JSONObject patient, JSONObject referral) {
    String module = referral.optString("moduleId"), id = patient.optString("id");
    layout(
        referral.optString("moduleName"),
        () -> patient(patient),
        () -> modulePatient(patient, referral));
    text(patient.optString("name"));
    button(
        referral.optBoolean("recepted") ? "لغو پذیرش" : "پذیرش بیمار",
        () ->
            mutate(
                "PUT",
                "/api/region/patient/setReceptionStatusOfPatient/"
                    + model.area
                    + "/"
                    + module
                    + "/"
                    + id
                    + "?isRecepted="
                    + !referral.optBoolean("recepted"),
                null,
                () -> {
                  try {
                    referral.put("recepted", !referral.optBoolean("recepted"));
                  } catch (Exception ignored) {
                  }
                  modulePatient(patient, referral);
                }));
    if (!model.owner
        && referral.has("hasDoctorAccess")
        && !referral.optBoolean("hasDoctorAccess")) {
      text(
          "این دسترسی برای پذیرش بیمار است. فرم‌های بالینی فقط برای همکاران درمانی مجاز نمایش داده"
              + " می‌شوند.");
      return;
    }
    load(
        "/api/region/module/getModuleInArea/" + model.area + "/" + module,
        false,
        value -> {
          JSONObject definition = (JSONObject) value;
          if (definition.optBoolean("canSuggestDrug") || model.permissions.optBoolean("pharmacy"))
            button("داروها و نسخه", () -> new PharmacyWorkflow(this).patient(patient, module));
          if (definition.optBoolean("canSuggestExperiment"))
            button(
                "درخواست‌های آزمایش", () -> new LaboratoryWorkflow(this).patient(patient, module));
          if (definition.optBoolean("isReferral"))
            button(
                "ارجاع به خدمات دیگر",
                () -> new PatientWorkflow(this).refer(patient, module, false));
          if ("DENTAL".equals(definition.optString("kind")))
            button("پرونده دندانپزشکی", () -> dental(patient, module));
          JSONArray sub = definition.optJSONArray("subModules");
          if (sub != null)
            for (int i = 0; i < sub.length(); i++) {
              JSONObject section = sub.getJSONObject(i);
              button(section.optString("name"), () -> clinicalForm(patient, module, section));
            }
        });
  }

  void clinicalForm(JSONObject patient, String module, JSONObject section) {
    String path =
        "/api/region/patient/getPatientForm/"
            + model.area
            + "/"
            + module
            + "/"
            + section.optString("id")
            + "/"
            + patient.optString("id");
    String definitionPath =
        "/api/region/module/getSubModule/"
            + model.area
            + "/"
            + module
            + "/"
            + section.optString("id")
            + "?patientId="
            + patient.optString("id");
    layout(
        section.optString("name"),
        () -> patient(patient),
        () -> clinicalForm(patient, module, section));
    task(
        () -> {
          JSONObject definitionEnvelope = model.repository.get(definitionPath, false);
          JSONObject definition = (JSONObject) definitionEnvelope.get("value");
          boolean offline = definitionEnvelope.optBoolean("offline");
          JSONArray answers;
          try {
            JSONObject answersEnvelope = model.repository.form(path, false);
            answers = (JSONArray) answersEnvelope.get("value");
            offline |= answersEnvelope.optBoolean("offline");
          } catch (StaffApi.Failure e) {
            if (e.status != 400 && e.status != 404) throw e;
            answers = new JSONArray();
          }
          return StaffApi.obj("definition", definition, "answers", answers, "offline", offline);
        },
        value -> {
          JSONObject loaded = (JSONObject) value;
          if (loaded.optBoolean("offline"))
            text("نسخه دریافتی آفلاین است؛ تغییرات به صورت پیش‌نویس در دستگاه ذخیره می‌شوند.");
          String key = "clinical:" + path;
          JSONObject saved = model.repository.drafts().optJSONObject(key);
          JSONObject expectedDefinition =
              saved != null && saved.optJSONObject("definition") != null
                  ? saved.getJSONObject("definition")
                  : loaded.getJSONObject("definition");
          if (!loaded.getJSONObject("definition").isNull("readOnlyModuleId")
              && !loaded.getJSONObject("definition").isNull("readOnlySubModuleId")) {
            text("این بخش فقط برای مشاهده اطلاعات ثبت‌شده است.");
            new ClinicalReadView(this)
                .render(
                    loaded.getJSONObject("definition").optJSONArray("questions"),
                    loaded.getJSONArray("answers"));
            return;
          }
          if (saved != null && saved.optBoolean("uncertain"))
            text(
                "نتیجه ارسال قبلی نامشخص است؛ ابتدا پاسخ‌های سرور را بررسی کنید. ارسال دوباره این"
                    + " پیش‌نویس متوقف است.");
          JSONArray existing =
              saved == null ? loaded.getJSONArray("answers") : saved.getJSONArray("answers");
          ClinicalForm form = new ClinicalForm(this, key);
          form.render(expectedDefinition.optJSONArray("questions"), existing);
          form.changed =
              () -> {
                try {
                  model.repository.draft(
                      key,
                      StaffApi.obj(
                          "title",
                          section.optString("name"),
                          "area",
                          model.area,
                          "clinical",
                          true,
                          "patient",
                          patient,
                          "module",
                          module,
                          "section",
                          section,
                          "definition",
                          expectedDefinition,
                          "answers",
                          form.draftAnswers(),
                          "baseline",
                          saved == null
                              ? loaded.getJSONArray("answers")
                              : saved.getJSONArray("baseline")));
                  status.setText("پیش‌نویس ذخیره شد؛ هنوز ارسال نشده است");
                } catch (Exception e) {
                  status.setText("ذخیره پیش‌نویس ناموفق بود");
                }
              };
          ClinicalForm.watch(page, form.changed);
          if (expectedDefinition.optBoolean("isReferral"))
            button(
                "ارجاع طبق نتیجه این فرم",
                () ->
                    mutate(
                        "PUT",
                        "/api/region/patient/addReferralForPatientBySubModule/"
                            + model.area
                            + "/"
                            + module
                            + "/"
                            + section.optString("id")
                            + "/"
                            + patient.optString("id"),
                        null,
                        () -> patient(patient)));
          button(
              "ذخیره پیش‌نویس",
              () -> {
                try {
                  model.repository.draft(
                      key,
                      StaffApi.obj(
                          "title",
                          section.optString("name"),
                          "area",
                          model.area,
                          "clinical",
                          true,
                          "patient",
                          patient,
                          "module",
                          module,
                          "section",
                          section,
                          "definition",
                          expectedDefinition,
                          "answers",
                          form.draftAnswers(),
                          "baseline",
                          saved == null
                              ? loaded.getJSONArray("answers")
                              : saved.getJSONArray("baseline"),
                          "definition",
                          expectedDefinition));
                  status.setText("پیش‌نویس ذخیره شد؛ هنوز ارسال نشده است");
                } catch (Exception e) {
                  status.setText(e.getMessage());
                }
              });
          if (form.supported)
            button(
                "ثبت آنلاین",
                () -> {
                  JSONArray submitted;
                  try {
                    submitted = form.answers();
                    model.repository.draft(
                        key,
                        StaffApi.obj(
                            "title",
                            section.optString("name"),
                            "area",
                            model.area,
                            "clinical",
                            true,
                            "patient",
                            patient,
                            "module",
                            module,
                            "section",
                            section,
                            "definition",
                            expectedDefinition,
                            "answers",
                            submitted,
                            "baseline",
                            saved == null
                                ? loaded.getJSONArray("answers")
                                : saved.getJSONArray("baseline")));
                  } catch (Exception e) {
                    status.setText(e.getMessage());
                    return;
                  }
                  task(
                      () -> {
                        Object fresh = model.repository.get(definitionPath, true).get("value");
                        if (!fresh.toString().equals(expectedDefinition.toString()))
                          throw new Exception(
                              "تعریف فرم تغییر کرده است؛ پیش‌نویس را ذخیره و فرم را تازه‌سازی"
                                  + " کنید");
                        JSONArray latest;
                        try {
                          latest = (JSONArray) model.repository.get(path, true).get("value");
                        } catch (StaffApi.Failure e) {
                          if (e.status != 400 && e.status != 404) throw e;
                          latest = new JSONArray();
                        }
                        Object baseline =
                            saved == null
                                ? loaded.getJSONArray("answers")
                                : saved.getJSONArray("baseline");
                        if (!latest.toString().equals(baseline.toString()))
                          throw new Exception("پاسخ‌های سرور تغییر کرده‌اند؛ پیش‌نویس حفظ شد");
                        String submit =
                            "/api/region/patient/setPatientForm/"
                                + model.area
                                + "/"
                                + module
                                + "/"
                                + section.optString("id")
                                + "/"
                                + patient.optString("id");
                        ClinicalFiles.Prepared prepared =
                            ClinicalFiles.prepare(
                                submitted,
                                model.repository.drafts().getJSONObject(key),
                                model.repository);
                        return DraftSubmission.run(
                            model.repository, key, () -> model.api.clinical(submit, prepared));
                      },
                      v -> {
                        model.repository.discard(key);
                        clinicalForm(patient, module, section);
                      });
                });
        });
  }

  void dental(JSONObject patient, String module) {
    String path = "/api/region/dental/" + model.area + "/" + module + "/" + patient.optString("id");
    layout("دندانپزشکی", () -> patient(patient), () -> dental(patient, module));
    load(
        path,
        false,
        value -> {
          JSONObject d = (JSONObject) value;
          HorizontalScrollView scroll = new HorizontalScrollView(requireContext());
          scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
          ToothChart chart =
              new ToothChart(requireContext(), d, tooth -> tooth(path, d, tooth, patient, module));
          scroll.addView(
              chart,
              new FrameLayout.LayoutParams(
                  dp("CHILD".equals(d.optString("dentition")) ? 520 : 820), dp(300)));
          page.addView(scroll, new LinearLayout.LayoutParams(-1, dp(316)));
          button("گزارش PDF دندانپزشکی", () -> files.exportPdf(path + "/report.pdf"));
          button(
              "ثبت اقدام برای همه دندان‌ها",
              () -> new DentalWorkflow(this).choose(path, d, null, () -> dental(patient, module)));
          text(
              d.isNull("consentAt")
                  ? "رضایت هنوز ثبت نشده است"
                  : "رضایت ثبت شده: " + d.optString("consentAt"));
          button("رضایت بیمار", () -> dentalScreening(path, d, patient, module));
          button("ثبت تعداد تصویربرداری", () -> dentalScreening(path, d, patient, module, true));
          JSONArray actions = d.optJSONArray("actions");
          if (actions != null)
            for (int i = 0; i < actions.length(); i++) {
              JSONObject a = actions.getJSONObject(i);
              button(
                  "ویرایش • " + ToothChart.label(a.optString("type")),
                  () -> new DentalWorkflow(this).action(path, d, a, () -> dental(patient, module)));
              text(
                  ToothChart.label(a.optString("type"))
                      + " • "
                      + (a.isNull("tooth") ? "همه دندان‌ها" : a.optInt("tooth"))
                      + "\n"
                      + (a.optBoolean("done") ? "انجام شده" : "انجام نشده"));
            }
        });
  }

  void tooth(String path, JSONObject d, int tooth, JSONObject patient, String module) {
    layout("دندان " + tooth, () -> dental(patient, module), null);
    button("انتخاب تصویر دندان", () -> files.pick(path, d, tooth, patient, module, false));
    button("عکاسی از دندان", () -> files.pick(path, d, tooth, patient, module, true));
    JSONArray photos = d.optJSONArray("images");
    if (photos != null)
      for (int i = 0; i < photos.length(); i++) {
        JSONObject photo = photos.optJSONObject(i);
        if (photo != null && photo.optInt("tooth") == tooth) {
          button("مشاهده تصویر", () -> files.image(path + "/images/" + photo.optString("id")));
          button(
              "حذف تصویر",
              () ->
                  new com.google.android.material.dialog.MaterialAlertDialogBuilder(
                          requireContext())
                      .setMessage("این تصویر حذف شود؟")
                      .setNegativeButton("انصراف", null)
                      .setPositiveButton(
                          "حذف",
                          (dialog, which) ->
                              mutate(
                                  "DELETE",
                                  path
                                      + "/images/"
                                      + photo.optString("id")
                                      + "?version="
                                      + d.optLong("version"),
                                  null,
                                  () -> dental(patient, module)))
                      .show());
        }
      }
    button(
        "ثبت اقدام برای دندان " + tooth,
        () -> new DentalWorkflow(this).choose(path, d, tooth, () -> dental(patient, module)));
    JSONArray actions = d.optJSONArray("actions");
    if (actions != null)
      for (int i = 0; i < actions.length(); i++) {
        JSONObject a = actions.optJSONObject(i);
        if (a != null && (a.isNull("tooth") || a.optInt("tooth") == tooth))
          text(ToothChart.label(a.optString("type")) + "\n" + a.optString("clinicianName"));
      }
  }

  void dentalScreening(String path, JSONObject d, JSONObject patient, String module) {
    dentalScreening(path, d, patient, module, false);
  }

  void dentalScreening(
      String path, JSONObject d, JSONObject patient, String module, boolean imaging) {
    JSONObject values =
        StaffApi.obj(
            "version",
            d.optLong("version"),
            "dentition",
            d.optString("dentition"),
            "reason",
            d.opt("reason"),
            "medications",
            d.opt("medications"),
            "diseaseDescription",
            d.opt("diseaseDescription"),
            "imagingCount",
            d.optInt("imagingCount"),
            "diseaseHistory",
            d.optBoolean("diseaseHistory"),
            "acceptTerms",
            !d.isNull("consentAt"));
    edit(
        imaging ? "تعداد تصویربرداری" : "رضایت بیمار",
        "PUT",
        path + "/screening",
        path,
        values,
        imaging ? new String[] {"imagingCount"} : new String[] {"acceptTerms"},
        imaging
            ? new String[] {"تعداد تصویربرداری انجام‌شده"}
            : new String[] {"متن رضایت را خواندم و تأیید می‌کنم"},
        d,
        () -> dental(patient, module));
    if (!imaging)
      text(
          d.optString(
              "consentText",
              "با اطلاع کامل از ماهیت، فواید و عوارض احتمالی درمان‌های دندانپزشکی، رضایت خود را"
                  + " برای انجام اقدامات درمانی اعلام می‌دارم."));
  }

  void edit(
      String title,
      String method,
      String path,
      String basePath,
      JSONObject initial,
      String[] fields,
      String[] labels,
      Object baseline,
      Runnable after) {
    layout(title, after, null);
    String draftKey = method + ":" + path + ":" + String.join(",", fields);
    JSONObject saved = model.repository.drafts().optJSONObject(draftKey);
    JSONObject values = saved == null ? initial : saved.optJSONObject("body");
    if (values == null) values = initial;
    JSONObject body = values;
    Map<String, EditText> inputs = new LinkedHashMap<>();
    Map<String, CheckBox> checks = new LinkedHashMap<>();
    for (int i = 0; i < fields.length; i++) {
      String key = fields[i];
      if (body.opt(key) instanceof Boolean) {
        CheckBox check =
            new com.google.android.material.checkbox.MaterialCheckBox(requireContext());
        check.setText(labels[i]);
        check.setChecked(body.optBoolean(key));
        page.addView(check);
        checks.put(key, check);
      } else inputs.put(key, input(labels[i], body.optString(key), false));
    }
    Runnable save =
        () -> {
          try {
            for (var e : inputs.entrySet()) {
              Object old = body.opt(e.getKey());
              String value = e.getValue().getText().toString();
              Object parsed = value;
              if (old instanceof Number || e.getKey().equals("imagingCount")) {
                try {
                  parsed = Long.parseLong(value);
                } catch (NumberFormatException ignored) {
                }
              }
              body.put(e.getKey(), parsed);
            }
            for (var e : checks.entrySet()) body.put(e.getKey(), e.getValue().isChecked());
            JSONObject draft =
                StaffApi.obj(
                    "title",
                    title,
                    "area",
                    model.area,
                    "method",
                    method,
                    "path",
                    path,
                    "basePath",
                    basePath,
                    "baseline",
                    baseline,
                    "body",
                    body,
                    "fields",
                    new JSONArray(Arrays.asList(fields)),
                    "labels",
                    new JSONArray(Arrays.asList(labels)),
                    "updatedAt",
                    System.currentTimeMillis());
            model.repository.draft(draftKey, draft);
            status.setText("پیش‌نویس ذخیره شد؛ هنوز ارسال نشده است");
          } catch (Exception e) {
            status.setText("ذخیره پیش‌نویس ناموفق؛ مقادیر را بررسی کنید");
          }
        };
    for (EditText e : inputs.values())
      e.addTextChangedListener(
          new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int f) {}

            public void onTextChanged(CharSequence s, int a, int b, int c) {
              save.run();
            }

            public void afterTextChanged(android.text.Editable e) {}
          });
    for (CheckBox c : checks.values()) c.setOnCheckedChangeListener((b, v) -> save.run());
    button("ذخیره پیش‌نویس", save);
    button(
        "ثبت آنلاین",
        () -> {
          save.run();
          if (Arrays.asList(fields).contains("imagingCount")) {
            try {
              long count = Long.parseLong(body.optString("imagingCount"));
              if (count < 0 || count > 10000) throw new NumberFormatException();
            } catch (NumberFormatException e) {
              status.setText("تعداد تصویربرداری باید بین ۰ و ۱۰۰۰۰ باشد");
              return;
            }
          }
          task(
              () -> {
                model.repository.get("/api/region/user/staticAccesses/" + model.area, true);
                if (!basePath.isEmpty()) {
                  Object latest = model.repository.get(basePath, true).get("value");
                  Object expected = saved == null ? baseline : saved.opt("baseline");
                  if (!String.valueOf(latest).equals(String.valueOf(expected)))
                    throw new Exception(
                        "اطلاعات سرور تغییر کرده است؛ پیش‌نویس حفظ شد. ابتدا اطلاعات جدید را بررسی"
                            + " کنید.");
                }
                return DraftSubmission.run(
                    model.repository, draftKey, () -> model.api.json(method, path, body));
              },
              v -> {
                model.repository.discard(draftKey);
                after.run();
              });
        });
  }

  void drafts() {
    layout("پیش‌نویس‌ها", this::home, null);
    JSONObject index = model.repository.drafts();
    if (index.length() == 0) text("پیش‌نویسی وجود ندارد");
    for (Iterator<String> it = index.keys(); it.hasNext(); ) {
      String key = it.next();
      JSONObject d = index.optJSONObject(key);
      button(
          d.optString("title")
              + " • "
              + d.optString(
                  "areaName",
                  model.repository.areaNames.getOrDefault(d.optString("area"), "اردوی دیگر")),
          () -> {
            if (!d.optBoolean("global") && !model.area.equals(d.optString("area"))) {
              status.setText("ابتدا اردوی مربوط به پیش‌نویس را انتخاب کنید");
              return;
            }
            try {
              if (d.optBoolean("importFile")) {
                files.reviewImport(d);
                return;
              }
              if (d.optBoolean("photo")) {
                files.review(d);
                return;
              }
              if (d.optBoolean("operation")) {
                layout("بررسی نتیجه عملیات", this::drafts, null);
                text(
                    "نتیجه عملیات قبلی ممکن است در سرور ثبت شده باشد. ابتدا اطلاعات تازه را از بخش"
                        + " مربوط بررسی کنید. این رکورد خودکار یا از این صفحه دوباره ارسال"
                        + " نمی‌شود.");
                button("بازگشت به بخش‌ها", this::home);
                return;
              }
              if (d.optBoolean("selection")) {
                new OwnerWorkflow(this).resume(d);
                return;
              }
              if (d.optBoolean("native")) {
                new PatientWorkflow(this)
                    .editor(
                        d.optString("title"),
                        d.optString("method"),
                        d.optString("path"),
                        d.getJSONObject("body"),
                        d.getJSONObject("schema"),
                        this::drafts);
                return;
              }
              if (d.optBoolean("clinical")) {
                clinicalForm(
                    d.getJSONObject("patient"), d.getString("module"), d.getJSONObject("section"));
                return;
              }
              JSONArray f = d.getJSONArray("fields"), l = d.getJSONArray("labels");
              String[] fields = new String[f.length()], labels = new String[l.length()];
              for (int i = 0; i < f.length(); i++) {
                fields[i] = f.getString(i);
                labels[i] = l.getString(i);
              }
              edit(
                  d.optString("title"),
                  d.optString("method"),
                  d.optString("path"),
                  d.optString("basePath"),
                  d.getJSONObject("body"),
                  fields,
                  labels,
                  d.opt("baseline"),
                  this::drafts);
            } catch (Exception e) {
              status.setText("پیش‌نویس قابل نمایش نیست");
            }
          });
      button(
          "حذف پیش‌نویس • " + d.optString("title"),
          () ->
              task(
                  () -> {
                    model.repository.discard(key);
                    return true;
                  },
                  v -> drafts()));
    }
  }

  void logout() {
    String token = model.api.token;
    model.worker.execute(
        () -> {
          try {
            StaffApi logout = new StaffApi();
            logout.token = token;
            logout.json("DELETE", "/api/user/logout", null);
          } catch (Exception ignored) {
          }
        });
    model.repository.clearReads();
    model.api.token = "";
    model.account = "";
    model.repository.account = "";
    model.area = "";
    store.remove("session:" + BuildConfig.API_BASE_URL);
    login();
  }

  void more() {
    if (model.area.isEmpty()) {
      accountTools();
      return;
    }
    layout("بیشتر", this::home, null);
    navigation("پیش‌نویس‌ها", this::drafts);
    navigation("دریافت‌ها و فضای ذخیره‌سازی", () -> new DownloadWorkflow(this).open());
    if (model.owner) {
      navigation("مدیریت منطقه", () -> new OwnerWorkflow(this).menu());
      navigation("گزارش منطقه", () -> new ReportsWorkflow(this).area());
      navigation("حضور و غیاب", () -> new ReportsWorkflow(this).attendance());
    }
    navigation("موجودی دارو", () -> new InventoryWorkflow(this).drugs(0));
    navigation("انبار دارو", () -> new WarehouseWorkflow(this, false).open());
    navigation("انبار تجهیزات", () -> new WarehouseWorkflow(this, true).open());
    if (model.owner || model.permissions.optBoolean("equipment"))
      navigation("تجهیزات منطقه", () -> new InventoryWorkflow(this).equipment());
    navigation("اعلان‌های من", () -> new NotificationWorkflow(this).list(0, false));
    if (model.owner) button("اعلان‌های منطقه", () -> new NotificationWorkflow(this).list(0, true));
    navigation("انتخاب اردو", this::areas);
    navigation("حساب من و امنیت", () -> new ProfileWorkflow(this).menu());
    navigation("خروج", this::logout);
  }
}
