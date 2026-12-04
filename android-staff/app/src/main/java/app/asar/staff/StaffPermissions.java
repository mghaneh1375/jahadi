package app.asar.staff;

import org.json.*;

final class StaffPermissions {
  static boolean role(JSONObject module, String role) {
    JSONArray roles = module.optJSONArray("accesses");
    if (roles == null) return false;
    for (int i = 0; i < roles.length(); i++) if (role.equals(roles.optString(i))) return true;
    return false;
  }

  static boolean doctor(JSONObject module, boolean owner) {
    return owner
        || module.optBoolean("hasDoctorAccess")
        || role(module, "FULL")
        || role(module, "RESPONSIBLE");
  }

  static boolean reception(JSONObject module, boolean owner) {
    return doctor(module, owner)
        || module.optBoolean("hasSecretaryAccess")
        || role(module, "SECRETARY");
  }
}
