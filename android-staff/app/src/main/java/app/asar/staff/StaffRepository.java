package app.asar.staff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.*;

/** Cache namespaces include the API origin and the authenticated staff ID. Drafts are separate. */
final class StaffRepository {
  final StaffApi api;
  private final Vault store;
  String account = "";
  final java.util.Map<String, String> areaNames = new java.util.HashMap<>();
  private java.util.Set<String> downloading;

  StaffRepository(StaffApi api, Vault store) {
    this.api = api;
    this.store = store;
  }

  String namespace() {
    if (account.isEmpty()) throw new IllegalStateException("ورود مجدد لازم است");
    return BuildConfig.API_BASE_URL + ":" + account + ":";
  }

  JSONObject get(String path, boolean force) throws Exception {
    String key = namespace() + "read:" + path;
    byte[] saved = store.get(key);
    try {
      Object value = api.json("GET", path, null);
      JSONObject envelope = StaffApi.obj("value", value, "fetchedAt", System.currentTimeMillis());
      byte[] serialized = envelope.toString().getBytes(StandardCharsets.UTF_8);
      store.put(key, serialized);
      JSONObject reads = read(namespace() + "read-index");
      reads.put(key, serialized.length);
      store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
      if (downloading != null) downloading.add(path);
      return envelope;
    } catch (IOException e) {
      if (force || e instanceof StaffApi.Failure || saved == null) throw e;
      JSONObject envelope = new JSONObject(new String(saved, StandardCharsets.UTF_8));
      envelope.put("offline", true);
      return envelope;
    }
  }

  JSONObject form(String path, boolean force) throws Exception {
    if (!path.startsWith("/api/region/patient/getPatientForm/"))
      throw new IllegalArgumentException("Expected patient form path");
    try {
      return get(path, force);
    } catch (StaffApi.Failure e) {
      if (e.status != 400 && e.status != 404) throw e;
      JSONObject envelope =
          StaffApi.obj(
              "value", new JSONArray(), "fetchedAt", System.currentTimeMillis(), "emptyForm", true);
      String key = namespace() + "read:" + path;
      byte[] serialized = envelope.toString().getBytes(StandardCharsets.UTF_8);
      store.put(key, serialized);
      JSONObject reads = read(namespace() + "read-index");
      reads.put(key, serialized.length);
      store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
      if (downloading != null) downloading.add(path);
      return envelope;
    }
  }

  byte[] blob(String path, boolean force) throws Exception {
    String key = namespace() + "blob:" + path;
    try {
      byte[] bytes = api.call("GET", path, null);
      store.put(key, bytes);
      JSONObject reads = read(namespace() + "read-index");
      reads.put(key, bytes.length);
      store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
      return bytes;
    } catch (IOException e) {
      byte[] saved = store.get(key);
      if (force || e instanceof StaffApi.Failure || saved == null) throw e;
      return saved;
    }
  }

  byte[] document(String url) throws Exception {
    String key = namespace() + "document:" + url;
    try {
      byte[] bytes = api.document(url);
      store.put(key, bytes);
      JSONObject reads = read(namespace() + "read-index");
      reads.put(key, bytes.length);
      store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
      return bytes;
    } catch (IOException e) {
      byte[] saved = store.get(key);
      if (e instanceof StaffApi.Failure || saved == null) throw e;
      return saved;
    }
  }

  void attachment(String id, byte[] data) throws Exception {
    store.put(namespace() + "attachment:" + id, data);
  }

  byte[] attachment(String id) {
    return store.get(namespace() + "attachment:" + id);
  }

  void removeAttachment(String id) {
    store.remove(namespace() + "attachment:" + id);
  }

  synchronized void clearReads() {
    JSONObject reads = read(namespace() + "read-index");
    for (java.util.Iterator<String> it = reads.keys(); it.hasNext(); ) store.remove(it.next());
    store.remove(namespace() + "read-index");
    store.remove(namespace() + "download-index");
  }

  void beginDownload() {
    downloading = new java.util.LinkedHashSet<>();
  }

  void cancelDownload() {
    downloading = null;
  }

  synchronized void finishDownload(String area, String patient, String name) throws Exception {
    if (downloading == null) throw new IllegalStateException("دریافتی شروع نشده است");
    JSONObject index = downloads();
    JSONArray paths = new JSONArray();
    for (String path : downloading) paths.put(path);
    index.put(
        area + ":" + patient,
        StaffApi.obj(
            "area",
            area,
            "patient",
            patient,
            "name",
            name,
            "areaName",
            areaNames.getOrDefault(area, "اردو"),
            "fetchedAt",
            System.currentTimeMillis(),
            "paths",
            paths));
    store.put(namespace() + "download-index", index.toString().getBytes(StandardCharsets.UTF_8));
    downloading = null;
  }

  synchronized JSONObject downloads() {
    return read(namespace() + "download-index");
  }

  synchronized void removeDownload(String id) throws Exception {
    JSONObject index = downloads();
    JSONObject removed = index.optJSONObject(id);
    if (removed == null) return;
    index.remove(id);
    java.util.Set<String> retained = new java.util.HashSet<>();
    for (java.util.Iterator<String> it = index.keys(); it.hasNext(); ) {
      JSONArray paths = index.getJSONObject(it.next()).getJSONArray("paths");
      for (int i = 0; i < paths.length(); i++) retained.add(paths.getString(i));
    }
    JSONObject reads = read(namespace() + "read-index");
    JSONArray paths = removed.getJSONArray("paths");
    for (int i = 0; i < paths.length(); i++)
      if (!retained.contains(paths.getString(i))) {
        String key = namespace() + "read:" + paths.getString(i);
        store.remove(key);
        reads.remove(key);
      }
    store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
    store.put(namespace() + "download-index", index.toString().getBytes(StandardCharsets.UTF_8));
  }

  synchronized JSONObject cacheSummary() {
    JSONObject reads = read(namespace() + "read-index");
    long bytes = 0;
    for (java.util.Iterator<String> it = reads.keys(); it.hasNext(); ) {
      String key = it.next();
      Object size = reads.opt(key);
      if (size instanceof Number) bytes += ((Number) size).longValue();
      else {
        byte[] content = store.get(key);
        if (content != null) bytes += content.length;
      }
    }
    return StaffApi.obj(
        "entries", reads.length(), "bytes", bytes, "patients", downloads().length());
  }

  synchronized void clearDocuments() throws Exception {
    JSONObject reads = read(namespace() + "read-index");
    java.util.List<String> keys = new java.util.ArrayList<>();
    for (java.util.Iterator<String> it = reads.keys(); it.hasNext(); ) {
      String key = it.next();
      if (key.startsWith(namespace() + "document:") || key.startsWith(namespace() + "blob:"))
        keys.add(key);
    }
    for (String key : keys) {
      store.remove(key);
      reads.remove(key);
    }
    store.put(namespace() + "read-index", reads.toString().getBytes(StandardCharsets.UTF_8));
  }

  synchronized void draft(String key, JSONObject draft) throws Exception {
    String indexKey = namespace() + "draft-index";
    JSONObject index = read(indexKey);
    String area = draft.optString("area");
    if (draft.optBoolean("global") && area.isEmpty()) draft.put("areaName", "حساب من");
    if (!draft.has("areaName") && areaNames.containsKey(area))
      draft.put("areaName", areaNames.get(area));
    JSONObject prior = index.optJSONObject(key);
    if (prior != null)
      for (String preserved : new String[] {"checkPath", "baseline", "uncertain", "definition"})
        if (!draft.has(preserved) && prior.has(preserved))
          draft.put(preserved, prior.get(preserved));
    if (prior != null && prior.optJSONArray("attachments") != null && !draft.has("attachments"))
      draft.put("attachments", prior.getJSONArray("attachments"));
    index.put(key, draft);
    store.put(indexKey, index.toString().getBytes(StandardCharsets.UTF_8));
  }

  synchronized JSONObject drafts() {
    return read(namespace() + "draft-index");
  }

  synchronized void discard(String key) throws Exception {
    JSONObject index = drafts();
    JSONObject previous = index.optJSONObject(key);
    index.remove(key);
    store.put(namespace() + "draft-index", index.toString().getBytes(StandardCharsets.UTF_8));
    if (previous != null && !previous.optString("attachment").isEmpty())
      removeAttachment(previous.optString("attachment"));
    if (previous != null && previous.optJSONArray("attachments") != null) {
      JSONArray files = previous.getJSONArray("attachments");
      for (int i = 0; i < files.length(); i++)
        removeAttachment(files.getJSONObject(i).getString("attachment"));
    }
  }

  private JSONObject read(String key) {
    try {
      byte[] bytes = store.get(key);
      return bytes == null
          ? new JSONObject()
          : new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    } catch (JSONException e) {
      throw new IllegalStateException("خواندن پیش‌نویس ناموفق بود", e);
    }
  }
}
