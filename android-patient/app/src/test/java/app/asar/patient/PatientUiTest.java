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
}
