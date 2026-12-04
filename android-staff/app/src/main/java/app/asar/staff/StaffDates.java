package app.asar.staff;

final class StaffDates {
  static long millis(String value) {
    if (value == null || value.isEmpty() || value.equals("null")) return 0;
    StringBuilder normalized = new StringBuilder();
    for (char c : value.toCharArray()) {
      int digit = Character.digit(c, 10);
      normalized.append(digit >= 0 ? (char) ('0' + digit) : c);
    }
    value = normalized.toString();
    try {
      return java.time.Instant.parse(value).toEpochMilli();
    } catch (RuntimeException ignored) {
    }
    try {
      return java.time.LocalDateTime.parse(value)
          .atZone(java.time.ZoneId.of("Asia/Tehran"))
          .toInstant()
          .toEpochMilli();
    } catch (RuntimeException ignored) {
    }
    try {
      return java.time.OffsetDateTime.parse(value).toInstant().toEpochMilli();
    } catch (RuntimeException ignored) {
    }
    if (value.length() >= 10) {
      long day = patientBirthMillis(value.substring(0, 10).replace('-', '/'));
      String time = value.substring(10).trim();
      if (day > 0 && !time.isEmpty()) {
        try {
          return java.time.Instant.ofEpochMilli(day)
              .atZone(java.time.ZoneId.of("Asia/Tehran"))
              .toLocalDate()
              .atTime(java.time.LocalTime.parse(time))
              .atZone(java.time.ZoneId.of("Asia/Tehran"))
              .toInstant()
              .toEpochMilli();
        } catch (RuntimeException ignored) {
          return 0;
        }
      }
      return day;
    }
    return 0;
  }

  static long jalali(int year, int month, int day) {
    android.icu.util.Calendar calendar =
        android.icu.util.Calendar.getInstance(
            new android.icu.util.ULocale("fa_IR@calendar=persian"));
    calendar.setTimeZone(android.icu.util.TimeZone.getTimeZone("Asia/Tehran"));
    calendar.setLenient(false);
    calendar.clear();
    calendar.set(year, month - 1, day, 12, 0);
    return java.time.Instant.ofEpochMilli(calendar.getTimeInMillis())
        .atZone(java.time.ZoneId.of("Asia/Tehran"))
        .toLocalDate()
        .atStartOfDay(java.time.ZoneId.of("Asia/Tehran"))
        .toInstant()
        .toEpochMilli();
  }

  static String jalaliDay(long millis) {
    android.icu.util.Calendar calendar =
        android.icu.util.Calendar.getInstance(
            new android.icu.util.ULocale("fa_IR@calendar=persian"));
    calendar.setTimeZone(android.icu.util.TimeZone.getTimeZone("Asia/Tehran"));
    calendar.setTimeInMillis(millis);
    return String.format(
        java.util.Locale.ROOT,
        "%04d-%02d-%02d",
        calendar.get(android.icu.util.Calendar.YEAR),
        calendar.get(android.icu.util.Calendar.MONTH) + 1,
        calendar.get(android.icu.util.Calendar.DAY_OF_MONTH));
  }

  static long patientBirthMillis(String value) {
    if (value == null || value.isEmpty() || value.equals("null")) return 0;
    try {
      StringBuilder ascii = new StringBuilder();
      for (char c : value.substring(0, 10).toCharArray()) {
        int digit = Character.digit(c, 10);
        ascii.append(digit >= 0 ? (char) ('0' + digit) : c);
      }
      String[] date = ascii.toString().split("/");
      int year = Integer.parseInt(date[0]);
      if (year > 1700)
        return java.time.LocalDate.of(year, Integer.parseInt(date[1]), Integer.parseInt(date[2]))
            .atStartOfDay(java.time.ZoneId.of("Asia/Tehran"))
            .toInstant()
            .toEpochMilli();
      android.icu.util.Calendar calendar =
          android.icu.util.Calendar.getInstance(
              new android.icu.util.ULocale("fa_IR@calendar=persian"));
      calendar.setTimeZone(android.icu.util.TimeZone.getTimeZone("Asia/Tehran"));
      calendar.setLenient(false);
      calendar.clear();
      calendar.set(year, Integer.parseInt(date[1]) - 1, Integer.parseInt(date[2]), 12, 0);
      return java.time.Instant.ofEpochMilli(calendar.getTimeInMillis())
          .atZone(java.time.ZoneId.of("Asia/Tehran"))
          .toLocalDate()
          .atStartOfDay(java.time.ZoneId.of("Asia/Tehran"))
          .toInstant()
          .toEpochMilli();
    } catch (RuntimeException e) {
      return 0;
    }
  }

  static String date(String value) {
    if (value == null || value.isEmpty()) return "ثبت نشده";
    try {
      long millis =
          value.endsWith("Z")
              ? java.time.Instant.parse(value).toEpochMilli()
              : java.time.LocalDateTime.parse(value)
                  .atZone(java.time.ZoneId.of("Asia/Tehran"))
                  .toInstant()
                  .toEpochMilli();
      android.icu.util.Calendar cal =
          android.icu.util.Calendar.getInstance(
              new android.icu.util.ULocale("fa_IR@calendar=persian"));
      cal.setTimeZone(android.icu.util.TimeZone.getTimeZone("Asia/Tehran"));
      cal.setTimeInMillis(millis);
      android.icu.text.SimpleDateFormat f =
          new android.icu.text.SimpleDateFormat(
              "yyyy/MM/dd HH:mm", new android.icu.util.ULocale("fa_IR@calendar=persian"));
      f.setCalendar(cal);
      return f.format(new java.util.Date(millis));
    } catch (Exception e) {
      return value;
    }
  }
}
