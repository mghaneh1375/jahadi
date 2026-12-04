package app.asar.staff;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StaffRepositoryTest {
  static class Memory implements Vault {
    Map<String, byte[]> values = new HashMap<>();

    public void put(String key, byte[] value) {
      values.put(key, value);
    }

    public byte[] get(String key) {
      return values.get(key);
    }

    public void remove(String key) {
      values.remove(key);
    }
  }

  static class Server extends StaffApi {
    Exception failure;
    int writes;

    @Override
    Object json(String method, String path, Object body) throws Exception {
      if (!method.equals("GET")) writes++;
      if (failure != null) throw failure;
      return new JSONArray().put(StaffApi.obj("name", "Synthetic patient"));
    }
  }

  @Test
  public void offlineCacheIsScopedToAuthenticatedAccount() throws Exception {
    Server api = new Server();
    StaffRepository repo = new StaffRepository(api, new Memory());
    repo.account = "first";
    repo.get("/api/example", false);
    api.failure = new IOException("offline");
    assertTrue(repo.get("/api/example", false).getBoolean("offline"));
    repo.account = "second";
    assertThrows(IOException.class, () -> repo.get("/api/example", false));
  }

  @Test
  public void forbiddenResponseNeverFallsBackToDownloadedData() throws Exception {
    Server api = new Server();
    StaffRepository repo = new StaffRepository(api, new Memory());
    repo.account = "staff";
    repo.get("/api/example", false);
    api.failure = new StaffApi.Failure(403, "denied");
    assertThrows(StaffApi.Failure.class, () -> repo.get("/api/example", false));
  }

  @Test
  public void explicitRefreshDoesNotPretendCachedDataIsFresh() throws Exception {
    Server api = new Server();
    StaffRepository repo = new StaffRepository(api, new Memory());
    repo.account = "staff";
    repo.get("/api/example", false);
    api.failure = new IOException("offline");
    assertThrows(IOException.class, () -> repo.get("/api/example", true));
  }

  @Test
  public void draftsSurviveRepositoryRecreationAndCacheRemovalWithoutSubmitting() throws Exception {
    Server api = new Server();
    Memory storage = new Memory();
    StaffRepository repo = new StaffRepository(api, storage);
    repo.account = "staff";
    repo.get("/api/example", false);
    repo.draft("form", StaffApi.obj("area", "area-a", "answer", "unsent"));
    repo.clearReads();
    StaffRepository restarted = new StaffRepository(api, storage);
    restarted.account = "staff";
    assertEquals("unsent", restarted.drafts().getJSONObject("form").getString("answer"));
    restarted.account = "another";
    assertEquals(0, restarted.drafts().length());
    assertEquals(0, api.writes);
  }
}
