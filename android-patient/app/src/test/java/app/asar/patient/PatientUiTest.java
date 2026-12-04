package app.asar.patient;

import static org.junit.Assert.*;

import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class PatientUiTest {
  private boolean contains(View v, String text) {
    if (v instanceof TextView && ((TextView) v).getText().toString().contains(text)) return true;
    if (v instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++)
        if (contains(((ViewGroup) v).getChildAt(i), text)) return true;
    return false;
  }

  @Test
  public void startsAtPatientLoginWithoutSelfRegistration() {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity activity = controller.get();
      View content = activity.findViewById(android.R.id.content);
      assertTrue(contains(content, "ورود بیمار"));
      assertTrue(contains(content, "توسط پذیرش"));
      assertFalse(contains(content, "فرم‌های پزشکی"));
      assertEquals(
          View.LAYOUT_DIRECTION_RTL, ((ViewGroup) content).getChildAt(0).getLayoutDirection());
    }
  }

  @Test
  public void adultChartPreservesFdiOrder() throws Exception {
    var context = org.robolectric.RuntimeEnvironment.getApplication();
    int[] selected = {0};
    ToothChart chart =
        new ToothChart(
            context, new JSONObject("{\"dentition\":\"ADULT\"}"), tooth -> selected[0] = tooth);
    chart.layout(0, 0, 820, 300);
    chart.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 30, 50, 0));
    assertEquals(18, selected[0]);
    chart.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 780, 220, 0));
    assertEquals(38, selected[0]);
  }

  @Test
  public void primaryChartUsesPrimaryToothNumbers() throws Exception {
    int[] selected = {0};
    ToothChart chart =
        new ToothChart(
            org.robolectric.RuntimeEnvironment.getApplication(),
            new JSONObject("{\"dentition\":\"CHILD\"}"),
            tooth -> selected[0] = tooth);
    chart.layout(0, 0, 520, 300);
    chart.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 30, 50, 0));
    assertEquals(55, selected[0]);
    chart.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 480, 220, 0));
    assertEquals(75, selected[0]);
  }

  private MainActivity dentalScreen(
      org.robolectric.android.controller.ActivityController<MainActivity> controller, String json)
      throws Exception {
    MainActivity activity = controller.get();
    var apiField = MainActivity.class.getDeclaredField("api");
    apiField.setAccessible(true);
    ((Api) apiField.get(activity)).token = "synthetic-ui-token";
    var screen = MainActivity.class.getDeclaredField("screen");
    screen.setAccessible(true);
    screen.setInt(activity, 5);
    var layout = MainActivity.class.getDeclaredMethod("layout", String.class);
    layout.setAccessible(true);
    layout.invoke(activity, "دندانپزشکی");
    activity.renderDental(new JSONObject(json));
    controller.visible();
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    View root = activity.getWindow().getDecorView();
    root.measure(
        View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(844, View.MeasureSpec.EXACTLY));
    root.layout(0, 0, 390, 844);
    return activity;
  }

  private <T extends View> T find(View root, Class<T> type) {
    if (type.isInstance(root)) return type.cast(root);
    if (root instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) root).getChildCount(); i++) {
        T match = find(((ViewGroup) root).getChildAt(i), type);
        if (match != null) return match;
      }
    return null;
  }

  private String bounds(View view) {
    StringBuilder b = new StringBuilder();
    while (view != null) {
      b.append(view.getClass().getSimpleName())
          .append(":")
          .append(view.getLeft())
          .append(",")
          .append(view.getTop())
          .append(" ")
          .append(view.getWidth())
          .append("x")
          .append(view.getHeight())
          .append(" scroll:")
          .append(view.getScrollX())
          .append(",")
          .append(view.getScrollY())
          .append("; ");
      view = view.getParent() instanceof View ? (View) view.getParent() : null;
    }
    return b.toString();
  }

  @Test
  public void chartAndTreatmentsAreVisibleInsideTheRealScrollingPage() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity activity =
          dentalScreen(
              controller,
              """
{"dentition":"ADULT","selfConsentEligible":true,
 "actions":[{"tooth":18,"type":"RESTORATION","done":true,"clinicianName":"پزشک نمونه"},
            {"tooth":null,"type":"SCALING","done":false}],
 "images":[{"id":"synthetic-photo","tooth":18}]}
""");
      View root = activity.getWindow().getDecorView();
      ToothChart chart = find(root, ToothChart.class);
      assertNotNull(chart);
      assertTrue(
          "Chart must be visible: " + bounds(chart),
          chart.getGlobalVisibleRect(new android.graphics.Rect()));
      assertTrue(chart.getHeight() >= 300);
      assertTrue(contains(root, "ترمیم • دندان 18"));
      assertTrue(contains(root, "جرم‌گیری • همه دندان‌ها"));
      assertTrue(contains(root, "پزشک نمونه"));
      assertTrue(contains(root, "تصویر دندان 18"));
      chart.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 30, 50, 0));
      assertTrue(contains(activity.findViewById(android.R.id.content), "دندان 18"));
      assertTrue(contains(activity.findViewById(android.R.id.content), "ترمیم"));
      activity.getOnBackPressedDispatcher().onBackPressed();
      assertNotNull(find(activity.findViewById(android.R.id.content), ToothChart.class));
    }
  }

  @Test
  public void emptyChildRecordStillShowsTeethAndExplicitEmptyState() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity activity =
          dentalScreen(
              controller,
              "{\"dentition\":\"CHILD\",\"actions\":[],\"images\":[],\"selfConsentEligible\":false}");
      View root = activity.getWindow().getDecorView();
      ToothChart chart = find(root, ToothChart.class);
      assertNotNull(chart);
      assertTrue(chart.getGlobalVisibleRect(new android.graphics.Rect()));
      assertTrue(contains(root, "هنوز اقدامی"));
      assertTrue(contains(root, "کادر درمان"));
      assertFalse(contains(root, "مطالعه و تأیید رضایت"));
    }
  }

  @Test
  @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
  public void chartDrawsTeethAndCompletedTreatmentBands() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      MainActivity activity =
          dentalScreen(
              controller,
              """
{"dentition":"ADULT","selfConsentEligible":true,
 "actions":[{"tooth":18,"type":"RESTORATION","done":true,"clinicianName":"پزشک نمونه"},
            {"tooth":null,"type":"SCALING","done":false}],
 "images":[{"id":"synthetic-photo","tooth":18}]}
""");
      View root = activity.getWindow().getDecorView();
      ToothChart chart = find(root, ToothChart.class);
      android.graphics.Bitmap teeth =
          android.graphics.Bitmap.createBitmap(
              chart.getWidth(), chart.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
      chart.draw(new android.graphics.Canvas(teeth));
      int colored = 0;
      for (int y = 0; y < teeth.getHeight(); y++)
        for (int x = 0; x < teeth.getWidth(); x++)
          if (teeth.getPixel(x, y) == 0xff86efac) colored++;
      assertTrue("Completed restoration must be painted on the tooth", colored > 50);
      preview(root, "dental");
      var scroll = find(root, ScrollView.class);
      scroll.scrollTo(0, scroll.getChildAt(0).getHeight());
      preview(root, "treatments");
    }
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      View root = controller.get().getWindow().getDecorView();
      root.measure(
          View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY),
          View.MeasureSpec.makeMeasureSpec(844, View.MeasureSpec.EXACTLY));
      root.layout(0, 0, 390, 844);
      preview(root, "login");
    }
  }

  @Test
  public void signedConsentIsShownWithoutOfferingAnotherSignature() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var activity =
          dentalScreen(
              controller,
              """
              {"dentition":"ADULT","selfConsentEligible":true,"actions":[],"images":[],
               "consentAt":"2026-12-03T08:00:00Z","consentSource":"PATIENT_MOBILE"}
              """);
      View root = activity.findViewById(android.R.id.content);
      assertTrue(contains(root, "رضایت ثبت شده است"));
      assertFalse(contains(root, "مطالعه و تأیید رضایت"));
    }
  }

  private void preview(View root, String name) throws Exception {
    java.nio.file.Path directory = java.nio.file.Path.of("build", "reports", "ui");
    java.nio.file.Files.createDirectories(directory);
    android.graphics.Bitmap bitmap =
        android.graphics.Bitmap.createBitmap(
            root.getWidth(), root.getHeight(), android.graphics.Bitmap.Config.ARGB_8888);
    root.draw(new android.graphics.Canvas(bitmap));
    try (var out = java.nio.file.Files.newOutputStream(directory.resolve(name + ".png"))) {
      bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
    }
  }
}
