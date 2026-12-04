package app.asar.staff;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import org.json.*;

class StaffApi {
  volatile String token = "";
  private final String origin;

  StaffApi() {
    this(BuildConfig.API_BASE_URL);
  }

  StaffApi(String origin) {
    URI uri = URI.create(origin);
    if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
        || uri.getHost() == null
        || uri.getUserInfo() != null
        || uri.getQuery() != null
        || uri.getFragment() != null
        || (uri.getPath() != null && !uri.getPath().isEmpty() && !uri.getPath().equals("/")))
      throw new IllegalArgumentException("API origin required");
    this.origin = origin.replaceAll("/+$", "");
  }

  static final class Failure extends IOException {
    final int status;

    Failure(int status, String message) {
      super(message);
      this.status = status;
    }
  }

  static String query(String value) {
    try {
      return java.net.URLEncoder.encode(value, "UTF-8");
    } catch (java.io.UnsupportedEncodingException e) {
      throw new AssertionError(e);
    }
  }

  byte[] call(String method, String path, Object body) throws Exception {
    if (!path.startsWith("/api/")) throw new IllegalArgumentException("Invalid API path");
    HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    c.setRequestMethod(method);
    c.setInstanceFollowRedirects(false);
    c.setRequestProperty("Accept", "application/json");
    if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
    try {
      if (body != null) {
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try (var out = c.getOutputStream()) {
          out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
      }
      int status = c.getResponseCode();
      if (status < 200 || status >= 300) {
        String message = "درخواست انجام نشد (" + status + ")";
        throw new Failure(status, errorMessage(c, message));
      }
      try (var in = c.getInputStream()) {
        return read(in);
      }
    } finally {
      c.disconnect();
    }
  }

  byte[] upload(String path, String field, String filename, String mime, byte[] bytes)
      throws Exception {
    return upload("POST", path, field, filename, mime, bytes);
  }

  byte[] upload(
      String method, String path, String field, String filename, String mime, byte[] bytes)
      throws Exception {
    if (!method.equals("POST") && !method.equals("PUT"))
      throw new IllegalArgumentException("Invalid upload method");
    if (!path.startsWith("/api/")) throw new IllegalArgumentException("Invalid API path");
    String boundary = "asar-" + java.util.UUID.randomUUID();
    HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
    c.setRequestMethod(method);
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    c.setDoOutput(true);
    c.setRequestProperty("Authorization", "Bearer " + token);
    c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
    try {
      try (var out = c.getOutputStream()) {
        out.write(
            ("--"
                    + boundary
                    + "\r\nContent-Disposition: form-data; name=\""
                    + field
                    + "\"; filename=\""
                    + filename
                    + "\"\r\nContent-Type: "
                    + mime
                    + "\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
      }
      int status = c.getResponseCode();
      if (status < 200 || status >= 300)
        throw new Failure(
            status,
            errorMessage(
                c,
                status == 409
                    ? "پرونده تغییر کرده است؛ پیش‌نویس تصویر حفظ شد"
                    : "بارگذاری انجام نشد (" + status + ")"));
      try (var in = c.getInputStream()) {
        return read(in);
      }
    } finally {
      c.disconnect();
    }
  }

  URI documentTarget(String value) throws IOException {
    URI base = URI.create(origin), target;
    try {
      target = base.resolve(value).normalize();
    } catch (IllegalArgumentException e) {
      throw new IOException("نشانی پیوست معتبر نیست", e);
    }
    int basePort =
        base.getPort() < 0 ? ("https".equals(base.getScheme()) ? 443 : 80) : base.getPort();
    int targetPort =
        target.getPort() < 0 ? ("https".equals(target.getScheme()) ? 443 : 80) : target.getPort();
    boolean sameOrigin =
        base.getScheme().equals(target.getScheme())
            && target.getHost() != null
            && base.getHost().equalsIgnoreCase(target.getHost())
            && basePort == targetPort;
    boolean staticAttachment =
        "https".equals(target.getScheme())
            && "statics.asar.app".equalsIgnoreCase(target.getHost())
            && targetPort == 443
            && (target.getPath().startsWith("/patients_docs/")
                || target.getPath().startsWith("/userPics/"));
    if ((!sameOrigin && !staticAttachment) || target.getUserInfo() != null)
      throw new IOException("نشانی پیوست با سرور این نسخه متفاوت است");
    return target;
  }

  byte[] document(String value) throws Exception {
    URI target = documentTarget(value);
    HttpURLConnection c = (HttpURLConnection) target.toURL().openConnection();
    c.setRequestMethod("GET");
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    if (target.getPath().startsWith("/api/")
        && URI.create(origin).getHost().equalsIgnoreCase(target.getHost())
        && !token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
    try {
      int status = c.getResponseCode();
      if (status < 200 || status >= 300)
        throw new Failure(status, "پیوست دریافت نشد (" + status + ")");
      try (var in = c.getInputStream()) {
        return read(in);
      }
    } finally {
      c.disconnect();
    }
  }

  byte[] clinical(String path, ClinicalFiles.Prepared form) throws Exception {
    if (!path.startsWith("/api/region/patient/setPatientForm/"))
      throw new IllegalArgumentException("Invalid form path");
    String boundary = "asar-" + java.util.UUID.randomUUID();
    HttpURLConnection c = (HttpURLConnection) new URL(origin + path).openConnection();
    c.setRequestMethod("PUT");
    c.setDoOutput(true);
    c.setInstanceFollowRedirects(false);
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    c.setRequestProperty("Authorization", "Bearer " + token);
    c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
    try {
      try (var out = c.getOutputStream()) {
        out.write(
            ("--"
                    + boundary
                    + "\r\n"
                    + "Content-Disposition: form-data; name=\"forms\"\r\n"
                    + "Content-Type: text/plain; charset=UTF-8\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8));
        out.write(form.answers.toString().getBytes(StandardCharsets.UTF_8));
        out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        for (ClinicalFiles.Part file : form.files) {
          String name = file.name.replace("\"", "").replace("\r", "").replace("\n", "");
          out.write(
              ("--"
                      + boundary
                      + "\r\nContent-Disposition: form-data; name=\"files\"; filename=\""
                      + name
                      + "\"\r\nContent-Type: "
                      + file.mime
                      + "\r\n\r\n")
                  .getBytes(StandardCharsets.UTF_8));
          out.write(file.bytes);
          out.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        out.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
      }
      int status = c.getResponseCode();
      if (status < 200 || status >= 300)
        throw new Failure(status, errorMessage(c, "فرم ثبت نشد (" + status + ")؛ پیش‌نویس حفظ شد"));
      try (var in = c.getInputStream()) {
        return read(in);
      }
    } finally {
      c.disconnect();
    }
  }

  private static byte[] read(InputStream input) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    for (int n; (n = input.read(buffer)) != -1; ) out.write(buffer, 0, n);
    return out.toByteArray();
  }

  private static String errorMessage(HttpURLConnection connection, String fallback) {
    if (connection.getErrorStream() == null) return fallback;
    try (var in = connection.getErrorStream()) {
      JSONObject body = new JSONObject(new String(read(in), StandardCharsets.UTF_8));
      Object fields = body.opt("fields");
      if (fields instanceof String && ((String) fields).trim().startsWith("{")) {
        try {
          fields = new JSONObject((String) fields);
        } catch (JSONException ignored) {
        }
      }
      java.util.Set<String> messages = new java.util.LinkedHashSet<>();
      if (fields instanceof JSONObject) {
        JSONObject values = (JSONObject) fields;
        for (java.util.Iterator<String> it = values.keys(); it.hasNext(); ) {
          Object value = values.opt(it.next());
          if (value instanceof String && !((String) value).trim().isEmpty())
            messages.add((String) value);
        }
      } else if (fields instanceof String && !((String) fields).trim().isEmpty())
        messages.add((String) fields);
      if (!messages.isEmpty()) return String.join("؛ ", messages);
      String message = body.optString("msg");
      return message.isEmpty() ? fallback : message;
    } catch (IOException | JSONException e) {
      return fallback;
    }
  }

  Object json(String method, String path, Object body) throws Exception {
    String value = new String(call(method, path, body), StandardCharsets.UTF_8).trim();
    return value.isEmpty() ? JSONObject.NULL : new JSONTokener(value).nextValue();
  }

  static JSONObject obj(Object... pairs) {
    JSONObject result = new JSONObject();
    try {
      for (int i = 0; i < pairs.length; i += 2) result.put((String) pairs[i], pairs[i + 1]);
    } catch (JSONException e) {
      throw new IllegalArgumentException(e);
    }
    return result;
  }
}
