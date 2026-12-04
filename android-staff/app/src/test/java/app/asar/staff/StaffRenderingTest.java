package app.asar.staff;

import static org.junit.Assert.*;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.nio.file.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "w390dp-h844dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StaffRenderingTest {
  @Test
  public void materialStaffScreensRenderAtPhoneWidthWithPersianControls() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
      var ui =
          (WorkspaceFragment)
              controller.get().getSupportFragmentManager().findFragmentById(R.id.staff_host);
      View root = controller.get().getWindow().getDecorView();
      screenshot(root, "staff-login");
      ui.model.account = "synthetic-staff";
      ui.model.area = "synthetic-area";
      ui.model.areaName = "اردوی نمونه";
      ui.model.owner = true;
      ui.model.repository =
          new StaffRepository(new StaffRepositoryTest.Server(), new StaffRepositoryTest.Memory());
      ui.model.repository.account = ui.model.account;
      ui.model.permissions = StaffApi.obj("trainer", true, "insurance", true, "pharmacy", true);
      ui.home();
      screenshot(root, "staff-home");
      new OwnerWorkflow(ui).menu();
      screenshot(root, "staff-owner");
      ui.layout("فرم نمونه", ui::home, null);
      var editor =
          new NativeEditor(
              ui,
              StaffApi.obj("name", "بیمار نمونه", "amount", 2),
              StaffApi.obj(
                  "name",
                  NativeEditor.field("نام و نام خانوادگی", "text", true),
                  "amount",
                  NativeEditor.field("تعداد", "number", true),
                  "done",
                  NativeEditor.field("اقدام انجام شده است", "boolean", false)));
      editor.render();
      ui.button("ذخیره پیش‌نویس", () -> {});
      ui.button("ثبت آنلاین", () -> {});
      screenshot(root, "staff-form");
      assertTrue(editor.text.get("name").getWidth() <= 390);
      assertEquals(View.LAYOUT_DIRECTION_RTL, ui.requireView().getLayoutDirection());
    }
  }

  void screenshot(View root, String name) throws Exception {
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    root.requestLayout();
    root.forceLayout();
    root.measure(
        View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(844, View.MeasureSpec.EXACTLY));
    root.layout(0, 0, 390, 844);
    Bitmap bitmap = Bitmap.createBitmap(390, 844, Bitmap.Config.ARGB_8888);
    root.draw(new Canvas(bitmap));
    java.nio.file.Path directory = java.nio.file.Path.of("build", "reports", "ui");
    Files.createDirectories(directory);
    try (var out = Files.newOutputStream(directory.resolve(name + ".png"))) {
      assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
    }
    assertTrue(Files.size(directory.resolve(name + ".png")) > 2000);
  }
}
