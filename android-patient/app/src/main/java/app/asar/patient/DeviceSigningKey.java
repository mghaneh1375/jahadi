package app.asar.patient;

import java.security.PublicKey;
import java.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;

/** Resolves the patient/device key from Keystore and the server, independently of page caches. */
final class DeviceSigningKey {
  interface Keys {
    PublicKey current() throws Exception;

    PublicKey generate() throws Exception;
  }

  static final class Choice {
    final PublicKey publicKey;
    final String registeredId;

    Choice(PublicKey publicKey, String registeredId) {
      this.publicKey = publicKey;
      this.registeredId = registeredId;
    }
  }

  static Choice resolve(Keys local, JSONArray registered) throws Exception {
    PublicKey current = local.current();
    if (current != null) {
      String encoded = Base64.getEncoder().encodeToString(current.getEncoded());
      boolean revoked = false;
      for (int i = 0; i < registered.length(); i++) {
        JSONObject key = registered.optJSONObject(i);
        if (key == null || !encoded.equals(key.optString("publicKey"))) continue;
        if (!key.optBoolean("revoked")) return new Choice(current, key.getString("id"));
        revoked = true;
      }
      if (!revoked) return new Choice(current, "");
    }
    return new Choice(local.generate(), "");
  }
}
