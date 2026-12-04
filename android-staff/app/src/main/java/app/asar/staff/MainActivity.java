package app.asar.staff;

import android.os.Bundle;
import android.view.WindowManager;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;

public final class MainActivity extends AppCompatActivity {
  @Override
  public void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow()
        .setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
    getOnBackPressedDispatcher()
        .addCallback(
            this,
            new androidx.activity.OnBackPressedCallback(true) {
              @Override
              public void handleOnBackPressed() {
                var fragment = getSupportFragmentManager().findFragmentById(R.id.staff_host);
                if (fragment instanceof WorkspaceFragment
                    && ((WorkspaceFragment) fragment).handleBack()) return;
                finish();
              }
            });
    FrameLayout host = new FrameLayout(this);
    host.setId(R.id.staff_host);
    setContentView(host);
    if (state == null)
      getSupportFragmentManager()
          .beginTransaction()
          .replace(R.id.staff_host, new WorkspaceFragment())
          .commit();
  }
}
