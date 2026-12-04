package app.asar.staff;

import static org.junit.Assert.*;

import android.view.*;
import android.widget.*;
import androidx.core.content.FileProvider;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class OwnerAndMediaTest {
  WorkspaceFragment workspace(MainActivity activity) {
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    return (WorkspaceFragment)
        activity.getSupportFragmentManager().findFragmentById(R.id.staff_host);
  }

  boolean contains(View view, String text) {
    if (view instanceof TextView && ((TextView) view).getText().toString().contains(text))
      return true;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
        if (contains(((ViewGroup) view).getChildAt(i), text)) return true;
    return false;
  }

  CheckBox checkbox(View view) {
    if (view instanceof CheckBox) return (CheckBox) view;
    if (view instanceof ViewGroup)
      for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
        CheckBox box = checkbox(((ViewGroup) view).getChildAt(i));
        if (box != null) return box;
      }
    return null;
  }

  @Test
  public void ownerMenuContainsDutiesAndModuleAssignmentsWithoutSendingRequests() {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var ui = workspace(controller.get());
      ui.model.owner = true;
      new OwnerWorkflow(ui).menu();
      View root = controller.get().findViewById(android.R.id.content);
      assertTrue(contains(root, "مسئولان داروخانه"));
      assertTrue(contains(root, "تخصیص کاربران به ماژول‌ها"));
      assertTrue(contains(root, "پایان فعالیت منطقه"));
    }
  }

  @Test
  public void selectingAColleagueOnlyCreatesALocalDraft() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var ui = workspace(controller.get());
      StaffRepositoryTest.Server server = new StaffRepositoryTest.Server();
      ui.model.account = "synthetic-staff";
      ui.model.area = "synthetic-area";
      ui.model.repository = new StaffRepository(server, new StaffRepositoryTest.Memory());
      ui.model.repository.account = ui.model.account;
      new OwnerWorkflow(ui)
          .selection(
              "همکاران",
              "PUT",
              "/api/region/manage_user/addMembers/synthetic-area",
              new JSONArray()
                  .put(StaffApi.obj("id", "synthetic-user", "name", "Synthetic colleague")),
              new JSONArray(),
              "",
              null,
              () -> {});
      checkbox(controller.get().findViewById(android.R.id.content)).setChecked(true);
      JSONObject saved =
          ui.model
              .repository
              .drafts()
              .getJSONObject("PUT:/api/region/manage_user/addMembers/synthetic-area");
      assertEquals("synthetic-user", saved.getJSONArray("selected").getString(0));
      assertEquals(0, server.writes);
    }
  }

  @Test
  public void discardingPhotoDraftRemovesOnlyItsOwnEncryptedAttachment() throws Exception {
    var storage = new StaffRepositoryTest.Memory();
    var repo = new StaffRepository(new StaffRepositoryTest.Server(), storage);
    repo.account = "first";
    repo.attachment("photo-a", new byte[] {1, 2});
    repo.draft("photo:photo-a", StaffApi.obj("photo", true, "attachment", "photo-a"));
    repo.account = "second";
    repo.attachment("photo-a", new byte[] {3});
    repo.account = "first";
    repo.discard("photo:photo-a");
    assertNull(repo.attachment("photo-a"));
    repo.account = "second";
    assertArrayEquals(new byte[] {3}, repo.attachment("photo-a"));
  }

  @Test
  public void cameraProviderDoesNotExposeOtherPrivateFiles() {
    var context = RuntimeEnvironment.getApplication();
    java.io.File camera = new java.io.File(context.getCacheDir(), "camera/synthetic.jpg");
    assertEquals(
        BuildConfig.APPLICATION_ID + ".files",
        FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + ".files", camera)
            .getAuthority());
    assertThrows(
        IllegalArgumentException.class,
        () ->
            FileProvider.getUriForFile(
                context,
                BuildConfig.APPLICATION_ID + ".files",
                new java.io.File(context.getFilesDir(), "private-session")));
  }
}
