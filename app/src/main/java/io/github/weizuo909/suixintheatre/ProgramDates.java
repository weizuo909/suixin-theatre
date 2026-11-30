package io.github.weizuo909.suixintheatre;

import java.util.*;

final class ProgramDates {
  static final TimeZone ZONE = TimeZone.getTimeZone("Asia/Shanghai");

  static String date(long timestamp) {
    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    f.setTimeZone(ZONE);
    return f.format(new Date(timestamp));
  }

  static boolean validDate(String value) {
    if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return false;
    java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA);
    f.setTimeZone(ZONE);
    f.setLenient(false);
    try {
      return f.format(f.parse(value)).equals(value);
    } catch (Exception e) {
      return false;
    }
  }

  static long firstDay(long now) {
    Calendar c = Calendar.getInstance(ZONE);
    c.setTimeInMillis(now);
    c.set(Calendar.HOUR_OF_DAY, 0);
    c.set(Calendar.MINUTE, 0);
    c.set(Calendar.SECOND, 0);
    c.set(Calendar.MILLISECOND, 0);
    c.add(Calendar.DATE, -6);
    return c.getTimeInMillis();
  }

}
