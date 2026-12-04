package app.asar.staff;

import static org.junit.Assert.*;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class StaffApiTest {
  @Test
  public void actualStaticAttachmentHostIsAllowedButNeverAnArbitraryHost() throws Exception {
    StaffApi api = new StaffApi("https://asar.app");
    assertEquals(
        "statics.asar.app",
        api.documentTarget("https://statics.asar.app/patients_docs/synthetic.pdf").getHost());
    assertThrows(
        java.io.IOException.class,
        () -> api.documentTarget("https://other.invalid/patients_docs/file.pdf"));
    assertThrows(
        java.io.IOException.class, () -> api.documentTarget("https://statics.asar.app/api/other"));
    assertThrows(
        java.io.IOException.class,
        () -> api.documentTarget("http://statics.asar.app/patients_docs/file.pdf"));
  }

  @Test
  public void publicDocumentsNeverReceiveTheStaffBearerToken() throws Exception {
    AtomicReference<String> authorization = new AtomicReference<>();
    try (LoopbackServer server =
        new LoopbackServer(
            (path, headers, body) -> {
              authorization.set(headers.get("authorization"));
              return new LoopbackServer.Reply(200, "synthetic file");
            })) {
      StaffApi api = new StaffApi(server.origin());
      api.token = "synthetic-token";
      api.document("/patients_docs/fixture.pdf");
      assertNull(authorization.get());
      api.document("/api/region/dental/fixture/images/fixture");
      assertEquals("Bearer synthetic-token", authorization.get());
    }
  }

  @Test
  public void validationFieldsSurviveJsonAndMultipartFailures() throws Exception {
    try (LoopbackServer server =
        new LoopbackServer(
            (path, headers, body) ->
                new LoopbackServer.Reply(
                    400,
                    "{\"msg\":\"invalid\",\"fields\":{\"amount\":\"Synthetic quantity"
                        + " reason\"}}"))) {
      StaffApi api = new StaffApi(server.origin());
      assertEquals(
          "Synthetic quantity reason",
          assertThrows(
                  StaffApi.Failure.class, () -> api.json("POST", "/api/example", new JSONObject()))
              .getMessage());
      assertEquals(
          "Synthetic quantity reason",
          assertThrows(
                  StaffApi.Failure.class,
                  () ->
                      api.upload(
                          "PUT",
                          "/api/user/setPic",
                          "file",
                          "profile.png",
                          "image/png",
                          new byte[] {1}))
              .getMessage());
    }
  }

  @Test
  public void rawJwtResponseAndStaffAuthorizationAreSupported() throws Exception {
    AtomicReference<String> body = new AtomicReference<>(), auth = new AtomicReference<>();
    try (LoopbackServer server =
        new LoopbackServer(
            (path, headers, bytes) -> {
              if (path.endsWith("signIn")) {
                body.set(new String(bytes, StandardCharsets.UTF_8));
                return new LoopbackServer.Reply(200, "synthetic.jwt.token");
              }
              auth.set(headers.get("authorization"));
              return new LoopbackServer.Reply(200, "{\"id\":\"synthetic\"}");
            })) {
      StaffApi api = new StaffApi(server.origin());
      assertEquals(
          "synthetic.jwt.token",
          api.json(
              "POST", "/api/user/signIn", StaffApi.obj("nid", "synthetic", "password", "fixture")));
      assertEquals("synthetic", new JSONObject(body.get()).getString("nid"));
      api.token = "synthetic-token";
      api.json("GET", "/api/user/myInfo", null);
      assertEquals("Bearer synthetic-token", auth.get());
    }
  }

  @Test
  public void multipartUploadUsesTheDentalFileField() throws Exception {
    AtomicReference<String> body = new AtomicReference<>(), type = new AtomicReference<>();
    try (LoopbackServer server =
        new LoopbackServer(
            (path, headers, bytes) -> {
              body.set(new String(bytes, StandardCharsets.UTF_8));
              type.set(headers.get("content-type"));
              return new LoopbackServer.Reply(200, "{}");
            })) {
      StaffApi api = new StaffApi(server.origin());
      api.upload(
          "/api/region/dental/fixture/images?tooth=18&version=1",
          "file",
          "tooth.png",
          "image/png",
          "synthetic-image".getBytes(StandardCharsets.UTF_8));
      assertTrue(type.get().startsWith("multipart/form-data; boundary="));
      assertTrue(body.get().contains("name=\"file\"; filename=\"tooth.png\""));
      assertTrue(body.get().contains("\r\n\r\nsynthetic-image\r\n"));
    }
  }

  @Test
  public void httpErrorsPreserveStatusAndMessageWithoutFollowingRedirects() throws Exception {
    try (LoopbackServer server =
        new LoopbackServer(
            (path, headers, body) ->
                path.endsWith("redirect")
                    ? new LoopbackServer.Reply(302, "", "/api/denied")
                    : new LoopbackServer.Reply(403, "{\"msg\":\"fixture denied\"}"))) {
      StaffApi api = new StaffApi(server.origin());
      StaffApi.Failure denied =
          assertThrows(StaffApi.Failure.class, () -> api.call("GET", "/api/denied", null));
      assertEquals(403, denied.status);
      assertEquals("fixture denied", denied.getMessage());
      assertEquals(
          302,
          assertThrows(StaffApi.Failure.class, () -> api.call("GET", "/api/redirect", null))
              .status);
    }
  }
}
