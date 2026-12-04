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
public class ClinicalFilesTest {
  @Test
  public void fileIndicesAreContiguousAndReadonlyFieldsStayOutOfDto() throws Exception {
    var repo =
        new StaffRepository(new StaffRepositoryTest.Server(), new StaffRepositoryTest.Memory());
    repo.account = "fixture";
    repo.attachment("first", new byte[] {1});
    repo.attachment("second", new byte[] {2});
    JSONObject draft =
        StaffApi.obj(
            "attachments",
            new JSONArray()
                .put(
                    StaffApi.obj(
                        "slot",
                        "slot-b",
                        "attachment",
                        "second",
                        "name",
                        "second.pdf",
                        "mime",
                        "application/pdf"))
                .put(
                    StaffApi.obj(
                        "slot",
                        "slot-a",
                        "attachment",
                        "first",
                        "name",
                        "first.pdf",
                        "mime",
                        "application/pdf")));
    JSONArray values =
        new JSONArray()
            .put(
                StaffApi.obj(
                    "questionId",
                    "a",
                    "answer",
                    "yes",
                    "_attachmentSlot",
                    "slot-a",
                    "uploadedFile",
                    "readonly",
                    "retainExistingFile",
                    true))
            .put(StaffApi.obj("questionId", "b", "answer", "yes", "_attachmentSlot", "slot-b"));
    var prepared = ClinicalFiles.prepare(values, draft, repo);
    assertEquals(0, prepared.answers.getJSONObject(0).getInt("fileIndex"));
    assertEquals(1, prepared.answers.getJSONObject(1).getInt("fileIndex"));
    assertArrayEquals(new byte[] {1}, prepared.files.get(0).bytes);
    assertFalse(prepared.answers.getJSONObject(0).has("uploadedFile"));
    assertFalse(prepared.answers.getJSONObject(0).has("_attachmentSlot"));
    assertFalse(prepared.answers.getJSONObject(0).getBoolean("retainExistingFile"));
  }

  @Test
  public void unchangedFileTokenIsRetainedWithoutSendingStorageUrl() throws Exception {
    var repo =
        new StaffRepository(new StaffRepositoryTest.Server(), new StaffRepositoryTest.Memory());
    repo.account = "fixture";
    JSONArray source =
        new JSONArray()
            .put(
                StaffApi.obj(
                    "questionId",
                    "q",
                    "retainExistingFile",
                    true,
                    "existingFileToken",
                    "scoped-token",
                    "uploadedFile",
                    "readonly-url"));
    var prepared = ClinicalFiles.prepare(source, new JSONObject(), repo);
    assertTrue(prepared.files.isEmpty());
    assertEquals("scoped-token", prepared.answers.getJSONObject(0).getString("existingFileToken"));
    assertFalse(prepared.answers.getJSONObject(0).has("uploadedFile"));
  }

  @Test
  public void clinicalMultipartContainsFormsInBodyAndFilesUnderTheCorrectName() throws Exception {
    AtomicReference<String> requestBody = new AtomicReference<>();
    try (var server =
        new LoopbackServer(
            (path, headers, bytes) -> {
              requestBody.set(new String(bytes, StandardCharsets.UTF_8));
              return new LoopbackServer.Reply(200, "");
            })) {
      var prepared =
          new ClinicalFiles.Prepared(
              new JSONArray().put(StaffApi.obj("questionId", "q", "fileIndex", 0)),
              java.util.List.of(
                  new ClinicalFiles.Part("fixture.pdf", "application/pdf", new byte[] {65, 66})));
      new StaffApi(server.origin())
          .clinical("/api/region/patient/setPatientForm/fixture/module/section/patient", prepared);
      String body = requestBody.get();
      assertTrue(body.contains("name=\"forms\""));
      assertTrue(body.contains("name=\"files\"; filename=\"fixture.pdf\""));
      assertTrue(body.contains("\"fileIndex\":0"));
      assertTrue(body.contains("\r\n\r\nAB\r\n"));
    }
  }
}
