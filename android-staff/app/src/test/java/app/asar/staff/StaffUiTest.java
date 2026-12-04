package app.asar.staff;

import static org.junit.Assert.*;

import android.view.*;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StaffUiTest {
  boolean contains(View view, String text) {
    if (view instanceof TextView && ((TextView) view).getText().toString().contains(text))
      return true;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        if (contains(((ViewGroup) view).getChildAt(i), text)) return true;
    return false;
  }

  @Test
  public void startsWithStaffLoginAndRecoveryRatherThanPatientOnboarding() {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      View root = controller.get().findViewById(android.R.id.content);
      assertTrue(contains(root, "ورود مسئول منطقه و جهادگر"));
      assertTrue(contains(root, "بازیابی رمز عبور"));
      assertFalse(contains(root, "ثبت‌نام"));
    }
  }

  @Test
  public void unsupportedDefinitionsCannotSubmitPartialClinicalAnswers() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      WorkspaceFragment ui =
          (WorkspaceFragment)
              controller.get().getSupportFragmentManager().findFragmentById(R.id.staff_host);
      ClinicalForm form = new ClinicalForm(ui);
      form.render(
          new org.json.JSONArray("[{\"id\":\"synthetic\",\"questionType\":\"MULTI_ANSWER\"}]"),
          new org.json.JSONArray());
      assertFalse(form.supported);
      assertThrows(IllegalStateException.class, form::answers);
    }
  }
}
