package app.asar.staff;

import static org.junit.Assert.*;

import java.io.IOException;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ExtendedWorkflowTest {
  @Test
  public void delegatedOperationsKeepTheirOwnAreaAndGlobalToolsNeedNoClinicalArea() {
    String allocation = "/api/jahadgar/drug/addAllToDrugsList/other-area";
    assertTrue(NativeSubmission.global(allocation));
    assertEquals(
        "other-area",
        NativeSubmission.area(allocation, StaffApi.obj("drugId", "catalog"), "clinical-area"));
    assertEquals(
        "", NativeSubmission.area("/api/public/note/store", new JSONObject(), "clinical-area"));
    assertFalse(
        NativeSubmission.global("/api/region/patient/setPatientTrainStatus/clinical-area/patient"));
    assertEquals(
        "referral-area",
        NativeSubmission.area(
            ExternalReferralWorkflow.ROOT + "addPatientExternalReferralsService",
            StaffApi.obj("areaId", "referral-area"),
            "clinical-area"));
  }

  @Test
  public void emptySavedFormsRemainAvailableOfflineButAccessErrorsAreNotMasked() throws Exception {
    var server = new StaffRepositoryTest.Server();
    var repository = new StaffRepository(server, new StaffRepositoryTest.Memory());
    repository.account = "staff";
    String path = "/api/region/patient/getPatientForm/area/module/section/patient";
    server.failure = new StaffApi.Failure(404, "no saved form");
    assertEquals(0, repository.form(path, false).getJSONArray("value").length());
    server.failure = new IOException("offline");
    assertTrue(repository.form(path, false).getBoolean("offline"));
    server.failure = new StaffApi.Failure(403, "access removed");
    assertThrows(StaffApi.Failure.class, () -> repository.form(path, false));
  }

  @Test
  public void optionalLimitedTextUsesNullAndProfileFreeTextCanBeCleared() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var editor =
          new NativeEditor(
              workspace(controller.get()),
              new JSONObject(),
              StaffApi.obj(
                  "job",
                  NativeEditor.nullableText("شغل"),
                  "diseases",
                  NativeEditor.field("بیماری‌ها", "text", false)));
      editor.render();
      assertTrue(editor.read(true).isNull("job"));
      assertEquals("", editor.read(true).getString("diseases"));
    }
  }

  @Test
  public void uncertainSubmissionSurvivesProcessRestartAndBlocksAnAutomaticRetry()
      throws Exception {
    var memory = new StaffRepositoryTest.Memory();
    var repository = new StaffRepository(new StaffRepositoryTest.Server(), memory);
    repository.account = "staff";
    repository.draft("clinical", StaffApi.obj("clinical", true, "answer", "unsent"));
    assertThrows(
        IOException.class,
        () ->
            DraftSubmission.run(
                repository,
                "clinical",
                () -> {
                  assertTrue(repository.drafts().getJSONObject("clinical").getBoolean("uncertain"));
                  throw new IOException("response lost");
                }));
    var restarted = new StaffRepository(new StaffRepositoryTest.Server(), memory);
    restarted.account = "staff";
    int[] transmissions = {0};
    assertThrows(
        Exception.class,
        () ->
            DraftSubmission.run(
                restarted,
                "clinical",
                () -> {
                  transmissions[0]++;
                  return true;
                }));
    assertEquals(0, transmissions[0]);
    restarted.draft("clinical", StaffApi.obj("clinical", true, "answer", "edited"));
    assertTrue(restarted.drafts().getJSONObject("clinical").getBoolean("uncertain"));
  }

  @Test
  public void definiteRejectionAllowsCorrectionAndSuccessRemovesTheSubmittedDraft()
      throws Exception {
    var repository =
        new StaffRepository(new StaffRepositoryTest.Server(), new StaffRepositoryTest.Memory());
    repository.account = "staff";
    repository.draft("native", StaffApi.obj("native", true, "answer", "correctable"));
    assertThrows(
        StaffApi.Failure.class,
        () ->
            DraftSubmission.run(
                repository,
                "native",
                () -> {
                  throw new StaffApi.Failure(400, "validation");
                }));
    assertFalse(repository.drafts().getJSONObject("native").getBoolean("uncertain"));
    assertEquals(Boolean.TRUE, DraftSubmission.run(repository, "native", () -> Boolean.TRUE));
    assertFalse(repository.drafts().has("native"));
    repository.draft("native", StaffApi.obj("native", true));
    assertThrows(
        StaffApi.Failure.class,
        () ->
            DraftSubmission.run(
                repository,
                "native",
                () -> {
                  throw new StaffApi.Failure(500, "unknown outcome");
                }));
    assertTrue(repository.drafts().getJSONObject("native").getBoolean("uncertain"));
  }

  @Test
  public void differentTeethNeverShareAnUnsentAction() {
    String endpoint = "/api/region/dental/area/module/patient/actions?version=4";
    assertNotEquals(
        PatientWorkflow.draftKey(
            "POST", endpoint, StaffApi.obj("tooth", 11, "type", "RESTORATION")),
        PatientWorkflow.draftKey(
            "POST", endpoint, StaffApi.obj("tooth", 12, "type", "RESTORATION")));
  }

  @Test
  public void persianDatesUseWebsiteWireFormatAndRejectInvalidDays() throws Exception {
    long day = StaffDates.jalali(1405, 9, 12);
    assertEquals("1405-09-12", StaffDates.jalaliDay(day));
    assertEquals(day, StaffDates.millis("1405-09-12"));
    assertEquals(day + (8 * 60L + 25) * 60000, StaffDates.millis("1405/09/12 08:25"));
    assertEquals(day + (8 * 60L + 25) * 60000, StaffDates.millis("۱۴۰۵/۰۹/۱۲ ۰۸:۲۵"));
    assertThrows(RuntimeException.class, () -> StaffDates.jalali(1404, 12, 30));
    NativeSubmission request =
        NativeSubmission.prepare("/api/user/updateInfo", StaffApi.obj("birthDay", day));
    assertEquals("2026/12/03", ((JSONObject) request.body).getString("birthDay"));
  }

  WorkspaceFragment workspace(MainActivity activity) {
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    return (WorkspaceFragment)
        activity.getSupportFragmentManager().findFragmentById(R.id.staff_host);
  }

  @Test
  public void laboratorySetsRequireASelectionAndKeepWireCodesAcrossRecreation() throws Exception {
    JSONObject schema =
        LaboratoryWorkflow.schema(
            new JSONArray()
                .put(StaffApi.obj("key", "CBC", "value", "شمارش خون"))
                .put(StaffApi.obj("key", "FBS", "value", "قند ناشتا")));
    JSONObject saved;
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var editor = new NativeEditor(workspace(controller.get()), new JSONObject(), schema);
      editor.render();
      assertThrows(Exception.class, () -> editor.read(true));
      editor.multiple.get("experiments").get(1).setChecked(true);
      editor.text.get("description").setText("Synthetic reason");
      saved = editor.read(true);
      assertEquals("FBS", saved.getJSONArray("experiments").getString(0));
    }
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var editor = new NativeEditor(workspace(controller.get()), saved, schema);
      editor.render();
      assertTrue(editor.multiple.get("experiments").get(1).isChecked());
      assertFalse(editor.multiple.get("experiments").get(0).isChecked());
      assertEquals("Synthetic reason", editor.read(true).getString("description"));
    }
  }

  @Test
  public void incompleteDecimalIsKeptInDraftAndOptionalDatesRemainAbsent() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var editor =
          new NativeEditor(
              workspace(controller.get()),
              new JSONObject(),
              StaffApi.obj(
                  "lat",
                  NativeEditor.field("عرض", "decimal", true),
                  "usedAt",
                  NativeEditor.field("استفاده", "date", false)));
      editor.render();
      editor.text.get("lat").setText("-");
      assertEquals("-", editor.read(false).getString("lat"));
      assertThrows(Exception.class, () -> editor.read(true));
      editor.text.get("lat").setText("35.5");
      assertEquals(35.5, editor.read(true).getDouble("lat"), 0);
      assertTrue(editor.read(true).isNull("usedAt"));
    }
  }

  @Test
  public void differentPatientsAndAllocatedItemsNeverShareAnEditorDraft() {
    String endpoint = ExternalReferralWorkflow.ROOT + "setPatientExternalReferralsTrackingStatus";
    assertNotEquals(
        PatientWorkflow.draftKey(
            "PUT", endpoint, StaffApi.obj("areaId", "a", "patientId", "first", "formId", "f1")),
        PatientWorkflow.draftKey(
            "PUT", endpoint, StaffApi.obj("areaId", "a", "patientId", "second", "formId", "f2")));
    assertNotEquals(
        PatientWorkflow.draftKey(
            "PUT", "/api/jahadgar/drug/addAllToDrugsList/a", StaffApi.obj("drugId", "first")),
        PatientWorkflow.draftKey(
            "PUT", "/api/jahadgar/drug/addAllToDrugsList/a", StaffApi.obj("drugId", "second")));
  }

  @Test
  public void removingAPatientDownloadKeepsSharedDefinitionsOtherAccountsAndUnsentFiles()
      throws Exception {
    var server = new StaffRepositoryTest.Server();
    var memory = new StaffRepositoryTest.Memory();
    var repo = new StaffRepository(server, memory);
    repo.account = "staff-one";
    repo.beginDownload();
    repo.get("/api/shared-definition", true);
    repo.get("/api/patient-one", true);
    repo.finishDownload("area", "one", "Synthetic one");
    repo.beginDownload();
    repo.get("/api/shared-definition", true);
    repo.get("/api/patient-two", true);
    repo.finishDownload("area", "two", "Synthetic two");
    repo.attachment("unsent", new byte[] {1, 2});
    repo.draft("draft", StaffApi.obj("answer", "keep", "attachment", "unsent"));
    repo.removeDownload("area:one");
    server.failure = new IOException("offline");
    assertTrue(repo.get("/api/shared-definition", false).getBoolean("offline"));
    assertThrows(IOException.class, () -> repo.get("/api/patient-one", false));
    assertTrue(repo.get("/api/patient-two", false).getBoolean("offline"));
    repo.account = "staff-two";
    assertEquals(0, repo.downloads().length());
    repo.account = "staff-one";
    repo.clearReads();
    assertEquals(0, repo.downloads().length());
    assertEquals(1, repo.drafts().length());
    assertArrayEquals(new byte[] {1, 2}, repo.attachment("unsent"));
    assertEquals(0, server.writes);
  }

  @Test
  public void nativeAllocationAndConsumptionUseTheExistingArrayAndQueryContracts()
      throws Exception {
    NativeSubmission allocation =
        NativeSubmission.prepare(
            "/api/jahadgar/drug/addAllToDrugsList/area",
            StaffApi.obj("drugId", "catalog", "totalCount", 3));
    assertEquals("catalog", ((JSONArray) allocation.body).getJSONObject(0).getString("drugId"));
    NativeSubmission count =
        NativeSubmission.prepare(
            "/api/region/equipment/countDownEquipment/area/catalog", StaffApi.obj("count", 2));
    assertEquals("/api/region/equipment/countDownEquipment/area/catalog?count=2", count.path);
    assertNull(count.body);
    assertThrows(
        Exception.class,
        () ->
            NativeSubmission.prepare(
                "/api/region/equipment/countDownEquipment/area/catalog",
                StaffApi.obj("count", -1)));
  }

  @Test
  public void bookmarkAdviceUsesCurrentAreaStockAndTheCorrectDosageFieldNames() throws Exception {
    assertEquals(
        "catalog",
        PharmacyWorkflow.catalogId(
            StaffApi.obj("id", "area-stock", "drugInfo", StaffApi.obj("id", "catalog"))));
    JSONObject body =
        PharmacyWorkflow.bookmarkAdvice(
            StaffApi.obj(
                "amount",
                2,
                "amountOfUse",
                "ONE",
                "howToUse",
                "ORAL",
                "useTime",
                "DAILY",
                "id",
                "bookmark",
                "areaDrugId",
                "current-area-stock"));
    assertEquals("ONE", body.getString("amountOfUse"));
    assertFalse(body.has("id"));
    assertFalse(body.has("areaDrugId"));
    assertEquals(2, body.getInt("amount"));
  }
}
