package io.github.sadori93.djuworkdesk;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** v1.4 앱 자체 알림: PC가 보낸 알림 목록(al)과 아침 요약을 안드로이드 알람으로 예약 */
final class Alarms {
    private Alarms() {}
    static final String CH_ITEM = "dju_item", CH_MORNING = "dju_morning";
    static final String ACT_ITEM = "io.github.sadori93.djuworkdesk.ALARM_ITEM", ACT_MORNING = "io.github.sadori93.djuworkdesk.ALARM_MORNING";
    static final String BASE = "https://sadori93.github.io/DJU-Work-desk/m/";
    static final int MAX = 60;

    static void ensureChannels(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel a = new NotificationChannel(CH_ITEM, "일정·할 일 알림", NotificationManager.IMPORTANCE_HIGH);
        a.setDescription("PC나 휴대폰에서 알림을 지정한 일정·할 일");
        nm.createNotificationChannel(a);
        NotificationChannel b = new NotificationChannel(CH_MORNING, "아침 요약", NotificationManager.IMPORTANCE_DEFAULT);
        b.setDescription("매일 정한 시각에 오늘 일정·할 일 요약");
        nm.createNotificationChannel(b);
    }

    static boolean itemsOn(Context c) { return !"0".equals(Store.get(c, "al_on")); }

    /** 새로 받은 데이터로 알림 다시 예약 */
    static void update(Context c, JSONObject d) {
        JSONArray al = d.optJSONArray("al");
        Store.put(c, "al", al == null ? "[]" : al.toString());
        scheduleAll(c);
    }

    private static PendingIntent pi(Context c, String action, String key, String title, String body, String route) {
        Intent i = new Intent(c, AlarmReceiver.class).setAction(action)
                .putExtra("key", key).putExtra("title", title).putExtra("body", body).putExtra("route", route);
        i.setData(Uri.parse("dju://alarm/" + Uri.encode(key)));
        return PendingIntent.getBroadcast(c, key.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void setAt(Context c, long at, PendingIntent p) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        boolean exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p); }
    }

    static String routeOf(String key) {
        String[] p = key.split(":");
        if (p.length < 2) return "home";
        switch (p[0]) {
            case "event": return "cal";
            case "todo": case "task": return "task/" + p[1];
            default: return "home";
        }
    }

    /** 저장해 둔 목록으로 모두 다시 예약 (부팅 후·데이터 갱신 후) */
    static void scheduleAll(Context c) {
        ensureChannels(c);
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        // 지난번에 예약한 것 취소
        String prev = Store.get(c, "al_keys");
        if (prev != null && am != null) for (String k : prev.split("\n")) if (!k.isEmpty()) am.cancel(pi(c, ACT_ITEM, k, "", "", ""));
        List<String> keys = new ArrayList<>();
        if (itemsOn(c)) {
            try {
                JSONArray al = new JSONArray(Store.get(c, "al") == null ? "[]" : Store.get(c, "al"));
                long now = System.currentTimeMillis();
                for (int i = 0; i < al.length() && keys.size() < MAX; i++) {
                    JSONObject x = al.getJSONObject(i);
                    long at = x.optLong("at");
                    String k = x.optString("k");
                    if (at <= now || k.isEmpty()) continue;
                    setAt(c, at, pi(c, ACT_ITEM, k, x.optString("title"), x.optString("body"), routeOf(k)));
                    keys.add(k);
                }
            } catch (Exception ignored) { }
        }
        Store.put(c, "al_keys", String.join("\n", keys));
        scheduleMorning(c);
    }

    /* ───── 아침 요약 설정 ───── */
    static boolean mOn(Context c) { return "1".equals(Store.get(c, "m_on")); }
    static String mTime(Context c) { String t = Store.get(c, "m_time"); return t == null ? "08:30" : t; }
    /** 요일 7자리 (월~일), 기본 평일 */
    static String mDays(Context c) { String d = Store.get(c, "m_days"); return d == null || d.length() != 7 ? "1111100" : d; }
    static boolean mFlag(Context c, String k, boolean def) { String v = Store.get(c, "m_" + k); return v == null ? def : "1".equals(v); }

    static void scheduleMorning(Context c) {
        PendingIntent p = pi(c, ACT_MORNING, "morning", "", "", "home");
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am != null) am.cancel(p);
        if (!mOn(c)) return;
        String days = mDays(c);
        if (!days.contains("1")) return;
        LocalTime t;
        try { t = LocalTime.parse(mTime(c)); } catch (Exception e) { t = LocalTime.of(8, 30); }
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < 8; i++) {
            LocalDate day = now.toLocalDate().plusDays(i);
            if (days.charAt(day.getDayOfWeek().getValue() - 1) != '1') continue;
            LocalDateTime at = LocalDateTime.of(day, t);
            if (!at.isAfter(now)) continue;
            setAt(c, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), p);
            return;
        }
    }

    /** 아침 요약 내용 (없으면 null) */
    static String[] morning(Context c) {
        JSONObject d;
        try { String s = Store.getSecure(c, "snap"); if (s == null) return null; d = new JSONObject(s); } catch (Exception e) { return null; }
        LocalDate today = LocalDate.now();
        String td = today.toString();
        if (mFlag(c, "skipHol", true)) { JSONObject hol = d.optJSONObject("hol"); if (hol != null && hol.has(td)) return null; }
        String[] WD = { "", "월", "화", "수", "목", "금", "토", "일" };
        StringBuilder lines = new StringBuilder();
        List<String> head = new ArrayList<>();
        try {
            if (mFlag(c, "ev", true)) {
                JSONArray ev = d.optJSONArray("events"); int n = 0; StringBuilder b = new StringBuilder();
                if (ev != null) for (int i = 0; i < ev.length(); i++) {
                    JSONObject e = ev.getJSONObject(i);
                    if (!"event".equals(e.optString("kind", "event"))) continue;
                    String s = e.optString("s"), en = e.optString("e", s);
                    if (s.compareTo(td) > 0 || en.compareTo(td) < 0) continue;
                    n++; if (n <= 5) b.append("· ").append(e.optString("time").isEmpty() ? "" : e.optString("time") + " ").append(e.optString("t")).append('\n');
                }
                if (n > 0) { head.add("일정 " + n); lines.append(b); if (n > 5) lines.append("  외 ").append(n - 5).append("건\n"); }
            }
            JSONArray ts = d.optJSONArray("tasks");
            if (mFlag(c, "todo", true) && ts != null) {
                int n = 0, late = 0; StringBuilder b = new StringBuilder();
                for (int i = 0; i < ts.length(); i++) {
                    JSONObject t = ts.getJSONObject(i);
                    if (!t.optBoolean("todo") || t.optBoolean("done")) continue;
                    String due = t.optString("due", "");
                    if (due.isEmpty() || due.compareTo(td) > 0) continue;
                    n++; if (due.compareTo(td) < 0) late++;
                    if (n <= 5) b.append("☐ ").append(due.compareTo(td) < 0 ? "[지남] " : "").append(t.optString("n")).append('\n');
                }
                if (n > 0) { head.add("할 일 " + n + (late > 0 ? "(지남 " + late + ")" : "")); lines.append(b); }
            }
            if (mFlag(c, "task", true) && ts != null) {
                int n = 0; String wk = today.plusDays(7).toString(); StringBuilder b = new StringBuilder();
                for (int i = 0; i < ts.length(); i++) {
                    JSONObject t = ts.getJSONObject(i);
                    if (t.optBoolean("todo") || t.optBoolean("done")) continue;
                    String due = t.optString("due", ""); if (due.isEmpty()) due = t.optString("e", "");
                    if (due.isEmpty() || due.compareTo(wk) > 0) continue;
                    n++; if (n <= 3) b.append("▶ ").append(t.optString("n")).append(" (").append(due.compareTo(td) < 0 ? "마감 지남" : due.substring(5).replace('-', '/')).append(")\n");
                }
                if (n > 0) { head.add("이번 주 마감 업무 " + n); lines.append(b); }
            }
            if (mFlag(c, "wr", true)) {
                JSONArray wr = d.optJSONArray("workreqs"); int nw = 0, late = 0; long since = System.currentTimeMillis() - 24L * 3600000;
                if (wr != null) for (int i = 0; i < wr.length(); i++) {
                    JSONObject r = wr.getJSONObject(i); String st = r.optString("st", "");
                    boolean open = st.isEmpty() || st.equals("신청") || st.equals("접수") || st.equals("진행중");
                    if (!open) continue;
                    if (r.optLong("first") >= since) nw++;
                    String due = r.optString("due", ""); if (!due.isEmpty() && due.compareTo(td) < 0) late++;
                }
                if (nw + late > 0) { head.add("작업의뢰 " + (nw > 0 ? "새 " + nw : "") + (nw > 0 && late > 0 ? "·" : "") + (late > 0 ? "기한 지남 " + late : "")); }
            }
            if (mFlag(c, "al", false)) {
                JSONArray al = d.optJSONArray("al"); int n = 0; StringBuilder b = new StringBuilder();
                long s0 = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(), s1 = s0 + 86400000L;
                if (al != null) for (int i = 0; i < al.length(); i++) {
                    JSONObject x = al.getJSONObject(i); long at = x.optLong("at");
                    if (at < s0 || at >= s1) continue;
                    n++; if (n <= 3) b.append("🔔 ").append(LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(at), ZoneId.systemDefault()).toLocalTime().toString(), 0, 5).append(' ').append(x.optString("body")).append('\n');
                }
                if (n > 0) { head.add("알림 " + n); lines.append(b); }
            }
        } catch (Exception ignored) { }
        String title = "오늘 " + today.getMonthValue() + "/" + today.getDayOfMonth() + "(" + WD[today.getDayOfWeek().getValue()] + ")";
        if (head.isEmpty()) {
            if (!mFlag(c, "empty", false)) return null;
            return new String[] { title, "오늘은 일정과 할 일이 없습니다." };
        }
        return new String[] { title + " — " + String.join(" · ", head), lines.toString().trim() };
    }

    static boolean isWeekend(DayOfWeek d) { return d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY; }
}
