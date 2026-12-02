package app.asar.patient;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

final class Api {
  String token = "";

  static final class Failure extends IOException {
    final int status;

    Failure(int s, String message) {
      super(message);
      status = s;
    }
  }

  byte[] call(String method, String path, JSONObject body) throws Exception {
    HttpURLConnection c =
        (HttpURLConnection)
            new URL(BuildConfig.API_BASE_URL + "/api/patient" + path).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(20000);
    c.setRequestMethod(method);
    c.setRequestProperty("Accept", "application/json");
    if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
    try {
      if (body != null) {
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (OutputStream out = c.getOutputStream()) {
          out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
      }
      int status = c.getResponseCode();
      if (status < 200 || status >= 300)
        throw new Failure(
            status,
            status == 401
                ? "ورود مجدد لازم است"
                : status == 409
                    ? "اطلاعات تغییر کرده است؛ تازه‌سازی کنید"
                    : status == 429
                        ? "تعداد تلاش بیش از حد؛ کمی بعد تلاش کنید"
                        : "درخواست انجام نشد (" + status + ")");
      try (InputStream in = c.getInputStream();
          ByteArrayOutputStream out = new ByteArrayOutputStream()) {
        byte[] b = new byte[8192];
        for (int n; (n = in.read(b)) != -1; ) out.write(b, 0, n);
        return out.toByteArray();
      }
    } finally {
      c.disconnect();
    }
  }

  JSONObject json(String method, String path, JSONObject body) throws Exception {
    return new JSONObject(new String(call(method, path, body), StandardCharsets.UTF_8));
  }

  static JSONObject obj(Object... pairs) {
    JSONObject o = new JSONObject();
    try {
      for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return o;
  }
}
