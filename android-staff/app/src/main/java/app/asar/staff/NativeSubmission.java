package app.asar.staff;

import org.json.*;

/** Preserve the existing endpoints' array and query-parameter contracts behind native editors. */
final class NativeSubmission {
  final String path;
  final Object body;

  NativeSubmission(String path, Object body) {
    this.path = path;
    this.body = body;
  }

  static boolean global(String path) {
    return path.startsWith("/api/user/")
        || path.startsWith("/api/public/note/")
        || path.startsWith("/api/drug/")
        || path.startsWith("/api/equipment/")
        || path.startsWith(ExternalReferralWorkflow.ROOT)
        || path.startsWith("/api/jahadgar/experiment/bookmarks")
        || path.startsWith("/api/jahadgar/drug/bookmark")
        || path.startsWith("/api/jahadgar/drug/addAllToDrugsList/")
        || path.startsWith("/api/jahadgar/drug/removeAllFromDrugsList/")
        || path.startsWith("/api/jahadgar/equipment/")
        || path.startsWith("/api/region/drug/returnDrug/");
  }

  static String area(String path, JSONObject body, String fallback) {
    if (path.startsWith(ExternalReferralWorkflow.ROOT)) {
      if (body.has("areaId")) return body.optString("areaId");
      String[] parts = path.substring(ExternalReferralWorkflow.ROOT.length()).split("/");
      if (parts.length > 1) return parts[1];
    }
    if (path.startsWith("/api/jahadgar/drug/addAllToDrugsList/")
        || path.startsWith("/api/jahadgar/equipment/addAllEquipmentsToArea/"))
      return path.substring(path.lastIndexOf('/') + 1);
    if (path.startsWith("/api/region/drug/returnDrug/"))
      return path.substring("/api/region/drug/returnDrug/".length()).split("/")[0];
    return global(path) ? "" : fallback;
  }

  static NativeSubmission prepare(String path, JSONObject value) throws Exception {
    if (path.equals("/api/user/updateInfo") && value.opt("birthDay") instanceof Number) {
      JSONObject body = new JSONObject(value.toString());
      body.put(
          "birthDay",
          java.time.Instant.ofEpochMilli(value.getLong("birthDay"))
              .atZone(java.time.ZoneId.of("Asia/Tehran"))
              .toLocalDate()
              .format(
                  java.time.format.DateTimeFormatter.ofPattern(
                      "yyyy/MM/dd", java.util.Locale.ROOT)));
      return new NativeSubmission(path, body);
    }
    if (path.startsWith("/api/region/patient/setPatientTrainStatus/"))
      return new NativeSubmission(path + "?hasTrained=" + value.getBoolean("hasTrained"), null);
    if (path.startsWith("/api/region/patient/setPatientInsuranceStatus/"))
      return new NativeSubmission(
          path + "?insurance=" + StaffApi.query(value.getString("insurance")), null);
    if (path.startsWith("/api/jahadgar/drug/addAllToDrugsList/")
        || path.startsWith("/api/jahadgar/equipment/addAllEquipmentsToArea/")) {
      long count = value.getLong("totalCount");
      if (count < 1 || count > 10000) throw new Exception("تعداد تخصیص باید بین ۱ و ۱۰۰۰۰ باشد");
      return new NativeSubmission(path, new JSONArray().put(value));
    }
    if (path.contains("/countDownEquipment/")) {
      long count = value.getLong("count");
      if (count < 1) throw new Exception("تعداد باید مثبت باشد");
      return new NativeSubmission(path + "?count=" + count, null);
    }
    if (path.startsWith("/api/region/drug/returnDrug/")) {
      long count = value.getLong("amount");
      if (count < 1 || count > 1000000) throw new Exception("تعداد عودت معتبر نیست");
      return new NativeSubmission(path + "/" + count, null);
    }
    return new NativeSubmission(path, value);
  }
}
