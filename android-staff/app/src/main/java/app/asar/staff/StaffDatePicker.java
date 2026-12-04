package app.asar.staff;

import android.content.Context;
import android.widget.*;
import java.util.function.LongConsumer;

/** Persian calendar input with strict day validation and Tehran timezone semantics. */
final class StaffDatePicker {
  static void show(Context context, String title, long initial, LongConsumer selected) {
    String[] current =
        StaffDates.jalaliDay(initial > 0 ? initial : System.currentTimeMillis()).split("-");
    LinearLayout fields = new LinearLayout(context);
    fields.setOrientation(LinearLayout.VERTICAL);
    fields.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_RTL);
    int padding = Math.round(context.getResources().getDisplayMetrics().density * 24);
    fields.setPadding(padding, padding / 2, padding, 0);
    EditText[] inputs = new EditText[3];
    String[] labels = {"سال شمسی", "ماه", "روز"};
    for (int i = 0; i < inputs.length; i++) {
      var box =
          new com.google.android.material.textfield.TextInputLayout(
              context, null, com.google.android.material.R.attr.textInputOutlinedStyle);
      box.setHint(labels[i]);
      inputs[i] = new com.google.android.material.textfield.TextInputEditText(box.getContext());
      inputs[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
      inputs[i].setText(current[i]);
      box.addView(inputs[i]);
      fields.addView(box);
    }
    var dialog =
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setView(fields)
            .setNegativeButton("انصراف", null)
            .setNeutralButton("پاک کردن", (d, w) -> selected.accept(0))
            .setPositiveButton("انتخاب", null)
            .create();
    dialog.setOnShowListener(
        ignored ->
            dialog
                .getButton(android.content.DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(
                    v -> {
                      try {
                        int year = number(inputs[0]),
                            month = number(inputs[1]),
                            day = number(inputs[2]);
                        if (year < 1 || year > 9999) throw new IllegalArgumentException();
                        selected.accept(StaffDates.jalali(year, month, day));
                        dialog.dismiss();
                      } catch (RuntimeException e) {
                        inputs[2].setError("تاریخ شمسی معتبر وارد کنید");
                      }
                    }));
    dialog.show();
  }

  static int number(EditText input) {
    StringBuilder ascii = new StringBuilder();
    for (char c : input.getText().toString().trim().toCharArray()) {
      int digit = Character.digit(c, 10);
      if (digit < 0) throw new IllegalArgumentException();
      ascii.append((char) ('0' + digit));
    }
    return Integer.parseInt(ascii.toString());
  }
}
