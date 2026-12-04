package app.asar.staff;

import static org.junit.Assert.*;

import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class NativeWorkflowTest {
  WorkspaceFragment workspace(MainActivity activity) {
    Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    return (WorkspaceFragment)
        activity.getSupportFragmentManager().findFragmentById(R.id.staff_host);
  }

  @Test
  public void typedEditorsSendEnumCodesNumbersAndBooleans() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var ui = workspace(controller.get());
      JSONObject schema =
          StaffApi.obj(
              "name",
              NativeEditor.field("نام", "text", true),
              "amount",
              NativeEditor.field("تعداد", "number", true),
              "done",
              NativeEditor.field("انجام شده", "boolean", false),
              "sex",
              NativeEditor.options("جنسیت", "MALE", "آقا", "FEMALE", "خانم"));
      var editor = new NativeEditor(ui, StaffApi.obj("amount", 2, "done", false), schema);
      editor.render();
      editor.text.get("name").setText("Synthetic");
      editor.checks.get("done").setChecked(true);
      editor.choices.get("sex").setSelection(2);
      JSONObject body = editor.read(true);
      assertEquals("FEMALE", body.getString("sex"));
      assertEquals(2, body.getInt("amount"));
      assertTrue(body.getBoolean("done"));
    }
  }

  @Test
  public void incompleteFieldsCanBeDraftedButNotSubmitted() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var editor =
          new NativeEditor(
              workspace(controller.get()),
              new JSONObject(),
              StaffApi.obj("name", NativeEditor.field("نام", "text", true)));
      editor.render();
      assertEquals("", editor.read(false).getString("name"));
      assertThrows(Exception.class, () -> editor.read(true));
    }
  }

  @Test
  public void tableWireFormatExcludesTheFixedLabelColumn() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var form = new ClinicalForm(workspace(controller.get()));
      form.render(
          new JSONArray(
              "[{\"id\":\"table\",\"questionType\":\"TABLE\",\"rowsCount\":2,\"firstColumn\":[\"row1\",\"row2\"],\"headers\":[\"عنوان\",\"قبل\",\"بعد\"]}]"),
          new JSONArray(
              "[{\"questionId\":\"table\",\"answer\":\"1__2__3__4\",\"desc\":\"keep\"}]"));
      JSONObject body = form.answers().getJSONObject(0);
      assertEquals("1__2__3__4", body.getString("answer"));
      assertEquals("keep", body.getString("desc"));
    }
  }

  @Test
  public void unsupportedAnswersArePreservedInDrafts() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var form = new ClinicalForm(workspace(controller.get()));
      form.render(
          new JSONArray("[{\"id\":\"repeat\",\"questionType\":\"MULTI_ANSWER\"}]"),
          new JSONArray("[{\"questionId\":\"child\",\"answer\":\"retained\"}]"));
      assertEquals("retained", form.draftAnswers().getJSONObject(0).getString("answer"));
      assertFalse(form.supported);
    }
  }

  @Test
  public void repeatedAnswersFlattenRowsAndPreserveTheirOrder() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var form = new ClinicalForm(workspace(controller.get()));
      JSONArray definition =
          new JSONArray(
              "[{\"id\":\"repeat\",\"questionType\":\"MULTI_ANSWER\",\"questions\":[{\"id\":\"name\",\"questionType\":\"SIMPLE\",\"answerType\":\"TEXT\"},{\"id\":\"count\",\"questionType\":\"SIMPLE\",\"answerType\":\"NUMBER\"}]}]");
      JSONArray stored =
          new JSONArray(
              "[{\"questionId\":\"repeat\",\"answer\":[[{\"questionId\":\"name\",\"answer\":\"A\"},{\"questionId\":\"count\",\"answer\":\"1\"}],[{\"questionId\":\"name\",\"answer\":\"B\"},{\"questionId\":\"count\",\"answer\":\"2\"}]]}]");
      form.render(definition, stored);
      JSONArray values = form.answers();
      assertEquals(4, values.length());
      assertEquals("A", values.getJSONObject(0).getString("answer"));
      assertEquals("B", values.getJSONObject(2).getString("answer"));
    }
  }

  @Test
  public void checklistMetadataRoundTripsAndComputedMarksAreNotResubmitted() throws Exception {
    try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
      var form = new ClinicalForm(workspace(controller.get()));
      form.render(
          new JSONArray(
              "[{\"id\":\"q\",\"questionType\":\"SIMPLE\",\"answerType\":\"TEXT\",\"canWriteDesc\":true}]"),
          new JSONArray(
              "[{\"questionId\":\"q\",\"answer\":\"value\",\"desc\":\"retained\"},{\"questionId\":\"score\",\"answer\":\"__mark__10\"}]"));
      JSONArray values = form.answers();
      assertEquals(1, values.length());
      assertEquals("retained", values.getJSONObject(0).getString("desc"));
    }
  }
}
