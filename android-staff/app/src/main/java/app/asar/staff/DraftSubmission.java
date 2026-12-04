package app.asar.staff;

import org.json.JSONObject;

/**
 * Record an uncertain outcome before transmission so process death cannot silently invite a retry.
 */
final class DraftSubmission {
  static Object run(StaffRepository repository, String key, WorkspaceFragment.Work request)
      throws Exception {
    JSONObject draft = repository.drafts().getJSONObject(key);
    if (draft.optBoolean("uncertain"))
      throw new Exception("نتیجه ارسال قبلی نامشخص است؛ ابتدا داده‌های سرور را بررسی کنید");
    draft.put("uncertain", true);
    repository.draft(key, draft);
    try {
      Object value = request.run();
      repository.discard(key);
      return value;
    } catch (StaffApi.Failure e) {
      if (e.status >= 400 && e.status < 500 && e.status != 408) {
        if (draft.optBoolean("operation")) {
          repository.discard(key);
          throw e;
        }
        draft.put("uncertain", false);
        repository.draft(key, draft);
      }
      throw e;
    }
  }
}
