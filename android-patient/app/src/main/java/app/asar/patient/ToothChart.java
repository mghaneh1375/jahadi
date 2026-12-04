package app.asar.patient;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import androidx.core.graphics.PathParser;
import org.json.*;

/** Native rendering of the website's original SVG paths, FDI order and action bands. */
final class ToothChart extends View {
  interface Selected {
    void select(int tooth);
  }

  private final JSONObject data;
  private final Selected selected;
  private final Paint paint = new Paint(3);
  private final boolean child;
  private static final String[] TYPES = {
    "SCALING", "FLUORIDE", "RESTORATION", "ROOT_CANAL", "SURGERY", "SSC", "PULPOTOMY", "SEALANT"
  };
  private static final int[] COLORS = {
    0xff93C5FD, 0xff67E8F9, 0xff86EFAC, 0xffFCA5A5, 0xffFDBA74, 0xffC4B5FD, 0xffF9A8D4, 0xffFDE68A
  };

  ToothChart(Context c, JSONObject d, Selected s) {
    super(c);
    data = d;
    selected = s;
    child = "CHILD".equals(d.optString("dentition"));
    setContentDescription("نمودار دندان‌ها؛ برای مشاهده جزئیات لمس کنید");
    setFocusable(true);
    setMinimumHeight(Math.round(300 * getResources().getDisplayMetrics().density));
  }

  @Override
  protected void onMeasure(int widthSpec, int heightSpec) {
    float density = getResources().getDisplayMetrics().density;
    setMeasuredDimension(
        resolveSize(Math.round((child ? 520 : 820) * density), widthSpec),
        resolveSize(Math.round(300 * density), heightSpec));
  }

  static String label(String type) {
    switch (type) {
      case "RESTORATION":
      case "FILLING":
        return "ترمیم";
      case "EXTRACTION":
        return "کشیدن";
      case "ROOT_CANAL":
      case "ENDO":
        return "درمان ریشه";
      case "SCALING":
        return "جرم‌گیری";
      case "FLUORIDE":
        return "فلوراید";
      case "SURGERY":
        return "جراحی";
      case "SSC":
        return "روکش SSC";
      case "PULPOTOMY":
        return "پالپوتومی";
      case "SEALANT":
        return "فیشورسیلنت";
      case "CROWN":
        return "روکش";
      default:
        return type;
    }
  }

  private int tooth(int row, int index) {
    int n = child ? 5 : 8;
    return row == 0
        ? (index < n ? (child ? 50 : 10) + n - index : (child ? 60 : 20) + index - n + 1)
        : (index < n ? (child ? 80 : 40) + n - index : (child ? 70 : 30) + index - n + 1);
  }

  private static String crown(int n) {
    return n <= 2
        ? "M8 58 C5 50 5 35 9 30 Q23 26 37 30 C41 35 41 50 38 58 Q23 65 8 58Z"
        : n == 3
            ? "M8 58 C5 49 7 36 14 31 L23 25 L32 31 C39 36 41 49 38 58 Q23 65 8 58Z"
            : "M5 58 C1 48 2 32 9 29 Q15 25 22 30 Q30 24 38 29 C45 33 45 48 41 58 Q23 65 5 58Z";
  }

  private static String root(int n) {
    return n <= 3
        ? "M10 55 Q12 84 22 111 Q26 116 28 105 L36 55Z"
        : "M8 55 C5 75 3 94 9 108 Q14 112 18 88 L23 72 L30 94 Q35 113 40 106 Q44 82 38 55Z";
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int count = child ? 10 : 16;
    float sx = getWidth() / (count * 50f + 20), sy = getHeight() / 300f;
    canvas.save();
    canvas.scale(sx, sy);
    canvas.drawColor(Color.WHITE);
    for (int row = 0; row < 2; row++)
      for (int index = 0; index < count; index++) {
        int tooth = tooth(row, index);
        canvas.save();
        canvas.translate(10 + index * 50, row == 0 ? 18 : 158);
        paint.setColor(0xff334155);
        paint.setTextSize(11);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("" + tooth, 23, row == 0 ? 0 : 133, paint);
        canvas.save();
        if (row == 0) {
          canvas.translate(0, 120);
          canvas.scale(1, -1);
        }
        Path roots = PathParser.createPathFromPathData(root(tooth % 10)),
            crown = PathParser.createPathFromPathData(crown(tooth % 10));
        paint.setColor(0xfff1e7d3);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(roots, paint);
        canvas.drawPath(crown, paint);
        JSONArray actions = data.optJSONArray("actions");
        java.util.LinkedHashMap<String, JSONObject> bands = new java.util.LinkedHashMap<>();
        if (actions != null)
          for (int i = 0; i < actions.length(); i++) {
            JSONObject a = actions.optJSONObject(i);
            if (a == null) continue;
            if (a.isNull("tooth") || a.optInt("tooth") == tooth)
              bands.put(a.optString("type") + a.optBoolean("done"), a);
          }
        canvas.save();
        canvas.clipPath(crown);
        int b = 0;
        for (JSONObject a : bands.values()) {
          int color = COLORS[Math.floorMod(a.optString("type").hashCode(), COLORS.length)];
          for (int k = 0; k < TYPES.length; k++)
            if (TYPES[k].equals(a.optString("type"))) color = COLORS[k];
          float left = b * 46f / bands.size(), right = ++b * 46f / bands.size();
          paint.setColor(color);
          canvas.drawRect(left, 25, right, 65, paint);
          if (!a.optBoolean("done")) {
            canvas.save();
            canvas.clipRect(left, 25, right, 65);
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(2);
            for (int x = -40; x < 90; x += 6) canvas.drawLine(x, 25, x + 40, 65, paint);
            canvas.restore();
          }
        }
        canvas.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(.8f);
        paint.setColor(0xffb5a48b);
        canvas.drawPath(crown, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.restore();
        JSONArray imgs = data.optJSONArray("images");
        if (imgs != null)
          for (int i = 0; i < imgs.length(); i++)
            if (imgs.optJSONObject(i) != null && imgs.optJSONObject(i).optInt("tooth") == tooth) {
              paint.setColor(0xff0f766e);
              canvas.drawCircle(38, 16, 5, paint);
              break;
            }
        canvas.restore();
      }
    canvas.restore();
  }

  @Override
  public boolean onTouchEvent(android.view.MotionEvent event) {
    if (event.getAction() == MotionEvent.ACTION_UP) {
      int count = child ? 10 : 16;
      int col = (int) ((event.getX() / getWidth() * (count * 50 + 20) - 10) / 50);
      if (col >= 0 && col < count)
        selected.select(tooth(event.getY() < getHeight() / 2 ? 0 : 1, col));
      performClick();
      return true;
    }
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
