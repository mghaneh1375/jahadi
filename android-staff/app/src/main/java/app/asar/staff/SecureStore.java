package app.asar.staff;

import android.content.Context;
import android.security.keystore.*;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypted app-private envelopes; neither tokens nor cached responses are stored as plaintext. */
final class SecureStore implements Vault {
  private final Context context;

  SecureStore(Context c) {
    context = c;
  }

  private javax.crypto.SecretKey key() throws Exception {
    KeyStore k = KeyStore.getInstance("AndroidKeyStore");
    k.load(null);
    if (!k.containsAlias("asar-cache")) {
      KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
      g.init(
          new KeyGenParameterSpec.Builder(
                  "asar-cache", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
              .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
              .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
              .build());
      g.generateKey();
    }
    return (javax.crypto.SecretKey) k.getKey("asar-cache", null);
  }

  private File path(String name) throws Exception {
    String id =
        android.util.Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(name.getBytes(StandardCharsets.UTF_8)),
            android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP);
    return new File(context.getFilesDir(), "cache-" + id);
  }

  public synchronized void put(String name, byte[] value) throws Exception {
    Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
    c.init(Cipher.ENCRYPT_MODE, key());
    byte[] encrypted = c.doFinal(value);
    byte[] all = new byte[12 + encrypted.length];
    System.arraycopy(c.getIV(), 0, all, 0, 12);
    System.arraycopy(encrypted, 0, all, 12, encrypted.length);
    File target = path(name), temp = new File(target + ".tmp");
    Files.write(temp.toPath(), all);
    Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
  }

  public synchronized byte[] get(String name) {
    try {
      byte[] all = Files.readAllBytes(path(name).toPath());
      Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
      c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
      return c.doFinal(all, 12, all.length - 12);
    } catch (Exception e) {
      return null;
    }
  }

  public synchronized void remove(String name) {
    try {
      Files.deleteIfExists(path(name).toPath());
    } catch (Exception e) {
      throw new IllegalStateException("حذف داده محلی ناموفق", e);
    }
  }

  synchronized void clear() {
    File[] files = context.getFilesDir().listFiles();
    if (files != null) for (File f : files) if (f.getName().startsWith("cache-")) f.delete();
  }
}
