package app.asar.patient;

import static org.junit.Assert.*;

import java.security.KeyPairGenerator;
import java.security.PublicKey;
import java.util.Base64;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DeviceSigningKeyTest {
  private static class Local implements DeviceSigningKey.Keys {
    PublicKey key;
    int generations;

    public PublicKey current() {
      return key;
    }

    public PublicKey generate() throws Exception {
      generations++;
      var generator = KeyPairGenerator.getInstance("EC");
      generator.initialize(256);
      key = generator.generateKeyPair().getPublic();
      return key;
    }
  }

  private JSONArray server(PublicKey key, boolean revoked) throws Exception {
    return new JSONArray()
        .put(
            new JSONObject()
                .put("id", "device-key")
                .put("publicKey", Base64.getEncoder().encodeToString(key.getEncoded()))
                .put("revoked", revoked));
  }

  @Test
  public void existingRegistrationIsRecoveredWithoutCachedKeyId() throws Exception {
    Local local = new Local();
    var first = DeviceSigningKey.resolve(local, new JSONArray());
    assertEquals("", first.registeredId);
    var registered = server(first.publicKey, false);
    var secondArea = DeviceSigningKey.resolve(local, registered);
    var afterLoginOrCacheClear = DeviceSigningKey.resolve(local, registered);
    assertEquals("device-key", secondArea.registeredId);
    assertEquals(secondArea.registeredId, afterLoginOrCacheClear.registeredId);
    assertEquals(first.publicKey, afterLoginOrCacheClear.publicKey);
    assertEquals(1, local.generations);
  }

  @Test
  public void cancelledEnrollmentDoesNotReplaceThePrivateKeyOnRetry() throws Exception {
    Local local = new Local();
    var first = DeviceSigningKey.resolve(local, new JSONArray());
    var retry = DeviceSigningKey.resolve(local, new JSONArray());
    assertEquals(first.publicKey, retry.publicKey);
    assertEquals("", retry.registeredId);
    assertEquals(1, local.generations);
  }

  @Test
  public void revokedKeyGetsAReplacementInsteadOfBeingEnrolledAgain() throws Exception {
    Local local = new Local();
    PublicKey old = local.generate();
    var replacement = DeviceSigningKey.resolve(local, server(old, true));
    assertNotEquals(old, replacement.publicKey);
    assertEquals("", replacement.registeredId);
    assertEquals(2, local.generations);
  }

  @Test
  public void anotherDevicesRegistrationIsNeverSelected() throws Exception {
    Local local = new Local(), another = new Local();
    PublicKey original = local.generate();
    var choice = DeviceSigningKey.resolve(local, server(another.generate(), false));
    assertEquals(original, choice.publicKey);
    assertEquals("", choice.registeredId);
    assertEquals(1, local.generations);
  }
}
