package app.asar.staff;

import androidx.lifecycle.ViewModel;
import java.util.concurrent.*;
import org.json.JSONObject;

public final class StaffViewModel extends ViewModel {
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  final StaffApi api = new StaffApi();
  StaffRepository repository;
  String account = "", area = "", areaName = "";
  boolean owner = false;
  JSONObject permissions = new JSONObject();

  @Override
  protected void onCleared() {
    worker.shutdown();
  }
}
