package app.asar.staff;

import android.widget.EditText;
import org.json.*;

final class WarehouseWorkflow {
  private final WorkspaceFragment ui;
  private final boolean equipment;
  private String targetArea, targetName;
  private JSONObject filters = new JSONObject();

  WarehouseWorkflow(WorkspaceFragment ui, boolean equipment) {
    this.ui = ui;
    this.equipment = equipment;
    targetArea = ui.model.area;
    targetName = ui.model.areaName;
  }

  String root() {
    return "/api/" + (equipment ? "equipment" : "drug") + "/";
  }

  String staffRoot() {
    return "/api/jahadgar/" + (equipment ? "equipment" : "drug") + "/";
  }

  void open() {
    ui.layout(equipment ? "انبار تجهیزات" : "انبار دارو", ui::more, this::open);
    ui.load(
        staffRoot() + "checkAccessToWareHouse",
        false,
        access -> {
          if (Boolean.TRUE.equals(access)) list("", 0);
          else ui.text("دسترسی این انبار برای شما واگذار نشده است");
        });
  }

  void list(String search, int page) {
    ui.layout(equipment ? "انبار تجهیزات" : "انبار دارو", ui::more, () -> list(search, page));
    EditText input = ui.input("جستجوی نام", search, false);
    ui.button("جستجو", () -> list(input.getText().toString().trim(), 0));
    ui.navigation("فیلترهای موجودی و مشخصات", () -> filters(search));
    ui.button("ثبت مورد جدید", () -> edit(new JSONObject(), "", null));
    ui.button(
        "واردسازی موجودی انبار از اکسل",
        () ->
            ui.files.pickImport(
                root() + "batchStore",
                "POST",
                equipment ? "واردسازی تجهیزات" : "واردسازی دارو",
                ""));
    ui.button(
        "دریافت الگوی اکسل انبار",
        () ->
            ui.startActivity(
                new android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(
                        "https://statics.asar.app/"
                            + (equipment ? "equipment_sample.xlsx" : "drug_sample.xlsx")))));
    if (!equipment) {
      ui.button("تخصیص دارو با اکسل", this::importAllocation);
      ui.button(
          "دریافت الگوی تخصیص دارو",
          () ->
              ui.startActivity(
                  new android.content.Intent(
                      android.content.Intent.ACTION_VIEW,
                      android.net.Uri.parse(
                          "https://statics.asar.app/add_drug_to_area_sample.xlsx"))));
    }
    ui.button("انتخاب منطقه برای تخصیص / موجودی", () -> chooseArea(() -> list(search, page)));
    ui.button("موجودی تخصیص‌یافته", this::allocated);
    if (!equipment) {
      ui.button("اکسل موجودی انبار", () -> ui.files.exportExcel("/api/drug/report"));
      ui.button("اکسل گردش انبار", () -> ui.files.exportExcel("/api/drug/logReport"));
    }
    String source =
        staffRoot()
            + "list?pageIndex="
            + page
            + "&pageSize=20&name="
            + StaffApi.query(search)
            + filterQuery(filters);
    ui.load(
        source,
        false,
        value -> {
          JSONArray rows = WorkspaceFragment.rows(value);
          if (rows.length() == 0) ui.text("موردی پیدا نشد");
          for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            ui.text(
                row.optString("name")
                    + "\nسازنده: "
                    + row.optString("producer")
                    + "\nموجودی: "
                    + row.optInt("available")
                    + "\nمحل: "
                    + row.optString("location")
                    + (equipment
                        ? "\nشماره اموال: " + row.optString("propertyId")
                        : "\nدوز: "
                            + row.optString("dose")
                            + "\nانقضا: "
                            + row.optString("expireAt")));
            ui.button("تخصیص به " + targetName, () -> allocate(row));
            ui.button("ویرایش • " + row.optString("name"), () -> edit(row, source, value));
            remove(
                "حذف • " + row.optString("name"),
                root() + "remove/" + row.optString("id"),
                null,
                () -> list(search, page));
            if (!equipment)
              remove(
                  "بایگانی • " + row.optString("name"),
                  root() + "archive/" + row.optString("id"),
                  null,
                  () -> list(search, page));
          }
          if (page > 0) ui.button("صفحه قبل", () -> list(search, page - 1));
          if (rows.length() == 20) ui.button("صفحه بعد", () -> list(search, page + 1));
        });
  }

  static String filterQuery(JSONObject filters) {
    StringBuilder query = new StringBuilder();
    for (java.util.Iterator<String> it = filters.keys(); it.hasNext(); ) {
      String key = it.next();
      if (filters.isNull(key) || filters.optString(key).trim().isEmpty()) continue;
      Object value = filters.opt(key);
      if ((key.startsWith("from") || key.startsWith("to")) && value instanceof Number) {
        var date =
            java.time.Instant.ofEpochMilli(((Number) value).longValue())
                .atZone(java.time.ZoneId.of("Asia/Tehran"))
                .toLocalDate();
        value =
            date.atTime(
                    key.startsWith("to")
                        ? java.time.LocalTime.of(23, 59, 59)
                        : java.time.LocalTime.MIDNIGHT)
                .toString();
      }
      query
          .append('&')
          .append(StaffApi.query(key))
          .append('=')
          .append(StaffApi.query(String.valueOf(value)));
    }
    return query.toString();
  }

  void filters(String search) {
    try {
      ui.layout("فیلتر موجودی انبار", () -> list(search, 0), null);
      JSONObject schema = new JSONObject();
      schema.put(
          equipment ? "minAvailable" : "minAvailableCount",
          NativeEditor.field("حداقل موجودی", "number", false));
      schema.put(
          equipment ? "maxAvailable" : "maxAvailableCount",
          NativeEditor.field("حداکثر موجودی", "number", false));
      JSONObject definition = schema(equipment);
      String type = equipment ? "equipmentType" : "drugType";
      JSONObject typeOptions = definition.getJSONObject(type);
      typeOptions.put("required", false);
      schema.put(type, typeOptions);
      if (equipment) {
        JSONObject health = definition.getJSONObject("healthStatus");
        health.put("required", false);
        schema.put("healthyStatus", health);
        for (String key : new String[] {"propertyId", "location", "rowNo", "shelfNo"}) {
          JSONObject field = definition.getJSONObject(key);
          field.put("required", false);
          schema.put(key, field);
        }
        schema.put("fromBuyAt", NativeEditor.field("خرید از تاریخ", "date", false));
        schema.put("toBuyAt", NativeEditor.field("خرید تا تاریخ", "date", false));
        schema.put(
            "fromGuaranteeExpireAt", NativeEditor.field("پایان گارانتی از تاریخ", "date", false));
        schema.put(
            "toGuaranteeExpireAt", NativeEditor.field("پایان گارانتی تا تاریخ", "date", false));
      } else {
        JSONObject location = definition.getJSONObject("location");
        location.put("required", false);
        schema.put("drugLocation", location);
        schema.put("boxNo", NativeEditor.field("شماره جعبه", "text", false));
        schema.put("shelfNo", NativeEditor.field("شماره قفسه", "text", false));
        schema.put("fromExpireAt", NativeEditor.field("انقضا از تاریخ", "date", false));
        schema.put("toExpireAt", NativeEditor.field("انقضا تا تاریخ", "date", false));
      }
      NativeEditor editor = new NativeEditor(ui, new JSONObject(filters.toString()), schema);
      editor.render();
      ui.button(
          "اعمال فیلترها",
          () -> {
            try {
              filters = editor.read(true);
              list(search, 0);
            } catch (Exception e) {
              new PatientWorkflow(ui).error(e);
            }
          });
      ui.navigation(
          "پاک کردن فیلترها",
          () -> {
            filters = new JSONObject();
            list(search, 0);
          });
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void allocate(JSONObject item) {
    if (targetArea.isEmpty()) {
      chooseArea(() -> allocate(item));
      return;
    }
    try {
      new PatientWorkflow(ui)
          .editor(
              "افزودن به موجودی اردو • " + item.optString("name"),
              "PUT",
              staffRoot()
                  + (equipment ? "addAllEquipmentsToArea/" : "addAllToDrugsList/")
                  + targetArea,
              StaffApi.obj(equipment ? "equipmentId" : "drugId", item.optString("id")),
              StaffApi.obj(
                  "totalCount",
                  NativeEditor.field("تعداد افزوده‌شده به موجودی اردو", "number", true)),
              () -> list("", 0));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  static JSONObject schema(boolean equipment) {
    JSONObject schema =
        StaffApi.obj(
            "name",
            NativeEditor.field("نام", "text", true),
            "producer",
            NativeEditor.field("سازنده", "text", true),
            "available",
            NativeEditor.field("موجودی انبار", "number", true),
            "shelfNo",
            NativeEditor.field("شماره قفسه", "text", true));
    try {
      if (equipment) {
        schema.put(
            "equipmentType",
            NativeEditor.options(
                "نوع تجهیز", "INFRASTRUCTURE", "سرمایه‌ای", "CONSUMPTION", "مصرفی"));
        schema.put(
            "healthStatus",
            NativeEditor.options(
                "سلامت تجهیز", "VALID", "سالم", "DAMAGED", "آسیب‌دیده", "FIXING", "در حال تعمیر"));
        schema.put("buyAt", NativeEditor.field("تاریخ خرید", "date", true));
        schema.put("usedAt", NativeEditor.field("تاریخ شروع استفاده", "date", false));
        schema.put(
            "guaranteeExpireAt",
            NativeEditor.field("پایان گارانتی (برای سرمایه‌ای الزامی)", "date", false));
        schema.put("rowNo", NativeEditor.field("شماره ردیف", "text", true));
        schema.put("location", NativeEditor.field("محل انبار", "text", true));
        schema.put("propertyId", NativeEditor.nullableText("شماره اموال (برای سرمایه‌ای الزامی)"));
        schema.put("description", NativeEditor.nullableText("توضیحات"));
      } else {
        schema.put("expireAt", NativeEditor.field("تاریخ انقضا", "date", true));
        schema.put(
            "drugType",
            NativeEditor.options(
                "نوع دارو",
                "TAB",
                "قرص",
                "CAP",
                "کپسول",
                "PEARL",
                "پرل",
                "OINT",
                "پماد",
                "CREAM",
                "کرم",
                "GEL",
                "ژل",
                "SUS",
                "سوسپانسیون",
                "SYR",
                "شربت",
                "SUPP",
                "شیاف",
                "AMP",
                "آمپول",
                "WATER",
                "آب",
                "SERUM",
                "سرم",
                "DROP",
                "قطره",
                "SPRAY",
                "اسپری",
                "EMULSION",
                "امولسیون",
                "LOTION",
                "لوسیون",
                "POWDER",
                "پودر",
                "SHAMPOO",
                "شامپو",
                "EFF_TAB",
                "قرص جوشان",
                "SOAP",
                "صابون"));
        schema.put(
            "location",
            NativeEditor.options(
                "محل انبار",
                "MAIN",
                "اصلی",
                "FUNCTIONAL",
                "کاربری",
                "LARGE",
                "بزرگ",
                "SMALL",
                "فرعی"));
        schema.put("availablePack", NativeEditor.field("موجودی بسته", "number", true));
        schema.put("price", NativeEditor.field("قیمت (ریال)", "number", false));
        schema.put("code", NativeEditor.field("کد دارو", "text", true));
        schema.put("boxNo", NativeEditor.field("شماره جعبه", "text", true));
        schema.put("dose", NativeEditor.field("دوز", "text", true));
      }
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
    return schema;
  }

  void edit(JSONObject item, String source, Object baseline) {
    try {
      boolean create = item.optString("id").isEmpty();
      JSONObject body = new JSONObject(), schema = schema(equipment);
      for (java.util.Iterator<String> it = schema.keys(); it.hasNext(); ) {
        String field = it.next();
        Object value = item.opt(field);
        if (schema.getJSONObject(field).optString("kind").equals("date"))
          value =
              item.isNull(field)
                  ? JSONObject.NULL
                  : StaffDates.patientBirthMillis(item.optString(field));
        body.put(field, value);
      }
      String path = root() + (create ? "store" : "update/" + item.getString("id"));
      String key = (create ? "POST:" : "PUT:") + path;
      if (!create && !ui.model.repository.drafts().has(key))
        ui.model.repository.draft(
            key, StaffApi.obj("body", body, "checkPath", source, "baseline", baseline));
      new PatientWorkflow(ui)
          .editor(
              create ? "ثبت در انبار" : "ویرایش موجودی انبار",
              create ? "POST" : "PUT",
              path,
              body,
              schema,
              () -> list("", 0));
    } catch (Exception e) {
      new PatientWorkflow(ui).error(e);
    }
  }

  void allocated() {
    if (targetArea.isEmpty()) {
      chooseArea(this::allocated);
      return;
    }
    ui.layout("موجودی اردوی جاری", () -> list("", 0), this::allocated);
    ui.load(
        root() + "list/" + targetArea + (equipment ? "" : "?pageIndex=0&pageSize=100"),
        false,
        value -> {
          JSONArray list = WorkspaceFragment.rows(value);
          for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.getJSONObject(i),
                item = row.getJSONObject(equipment ? "equipmentInfo" : "drugInfo");
            ui.text(item.optString("name") + "\nباقی‌مانده: " + row.optInt("reminder"));
            if (!equipment)
              ui.button(
                  "عودت تعدادی به انبار",
                  () -> {
                    try {
                      new PatientWorkflow(ui)
                          .editor(
                              "عودت دارو • " + item.optString("name"),
                              "PUT",
                              "/api/region/drug/returnDrug/"
                                  + targetArea
                                  + "/"
                                  + item.optString("id"),
                              new JSONObject(),
                              StaffApi.obj(
                                  "amount", NativeEditor.field("تعداد عودت", "number", true)),
                              this::allocated);
                    } catch (Exception e) {
                      new PatientWorkflow(ui).error(e);
                    }
                  });
            remove(
                "حذف تخصیص و بازگرداندن موجودی",
                staffRoot()
                    + (equipment ? "removeAllFromEquipmentsList/" : "removeAllFromDrugsList/")
                    + targetArea,
                new JSONArray().put(row.getString("id")),
                this::allocated);
          }
        });
  }

  void chooseArea(Runnable after) {
    DelegatedAreas.choose(
        ui,
        () -> list("", 0),
        area -> {
          targetArea = area.optString("id");
          targetName = area.optString("name");
          after.run();
        });
  }

  void importAllocation() {
    if (targetArea.isEmpty()) {
      chooseArea(this::importAllocation);
      return;
    }
    ui.files.pickImport(
        staffRoot() + "addBatchDrugsToList/" + targetArea,
        "PUT",
        "تخصیص دارو • " + targetName,
        targetArea);
  }

  void remove(String title, String path, Object body, Runnable after) {
    ui.button(
        title,
        () ->
            new com.google.android.material.dialog.MaterialAlertDialogBuilder(ui.requireContext())
                .setMessage(title + " انجام شود؟")
                .setNegativeButton("انصراف", null)
                .setPositiveButton("تأیید", (d, w) -> ui.mutate("DELETE", path, body, after))
                .show());
  }
}
