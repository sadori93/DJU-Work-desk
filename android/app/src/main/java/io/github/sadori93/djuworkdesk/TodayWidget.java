package io.github.sadori93.djuworkdesk;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Date;
import java.util.Locale;

/** C. 오늘 목록 위젯 */
public class TodayWidget extends AppWidgetProvider {
    static final String ACTION_REFRESH = "io.github.sadori93.djuworkdesk.REFRESH";
    static final int[] ROW = { R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6 };
    static final int[] DOT = { R.id.dot1, R.id.dot2, R.id.dot3, R.id.dot4, R.id.dot5, R.id.dot6 };
    static final int[] TXT = { R.id.txt1, R.id.txt2, R.id.txt3, R.id.txt4, R.id.txt5, R.id.txt6 };
    static final String[] WD = { "", "월", "화", "수", "목", "금", "토", "일" };

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        render(c, m, ids);
        if (Store.getPin(c) != null) { DjuSync.schedule(c); DjuSync.refreshNow(c); }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        super.onReceive(c, intent);
        if (ACTION_REFRESH.equals(intent.getAction())) {
            Store.put(c, "error", "새로 고치는 중…");
            updateAll(c);
            DjuSync.refreshNow(c);
        }
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        render(c, m, m.getAppWidgetIds(new ComponentName(c, TodayWidget.class)));
    }

    static void render(Context c, AppWidgetManager m, int[] ids) {
        LocalDate d = LocalDate.now();
        String title = "오늘 · " + d.getMonthValue() + "/" + d.getDayOfMonth() + "(" + WD[d.getDayOfWeek().getValue()] + ")";
        boolean setup = Store.getPin(c) == null || "1".equals(Store.get(c, "needSetup"));
        String err = Store.get(c, "error");
        JSONObject sum = null;
        try { String s = Store.get(c, "summary"); if (s != null) sum = new JSONObject(s); } catch (Exception ignored) { }

        PendingIntent openApp = QuickWidget.open(c, "home", 21);
        PendingIntent openSetup = PendingIntent.getActivity(c, 22, new Intent(c, SetupActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent refresh = PendingIntent.getBroadcast(c, 23, new Intent(c, TodayWidget.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_today);
            v.setTextViewText(R.id.w_title, title);
            v.setOnClickPendingIntent(R.id.w_root, setup ? openSetup : openApp);
            v.setOnClickPendingIntent(R.id.w_refresh, setup ? openSetup : refresh);
            for (int i = 0; i < 6; i++) v.setViewVisibility(ROW[i], View.GONE);
            v.setViewVisibility(R.id.w_empty, View.GONE);

            if (setup && sum == null) {
                v.setTextViewText(R.id.w_sub, err != null && !err.equals("눌러서 설정") ? err : "처음 한 번 설정이 필요합니다");
                v.setViewVisibility(R.id.w_empty, View.VISIBLE);
                v.setTextViewText(R.id.w_empty, "여기를 눌러 학교 계정 연결과 PIN을 설정해 주세요.");
                m.updateAppWidget(id, v);
                continue;
            }
            String sub = "";
            if (sum != null) {
                long pcAt = sum.optLong("pcAt");
                sub = "PC 기준 " + (pcAt > 0 ? new SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(new Date(pcAt)) : "-")
                        + " · 미처리 의뢰 " + sum.optInt("wrOpen") + (sum.optInt("wrLate") > 0 ? " (기한 지남 " + sum.optInt("wrLate") + ")" : "");
                if (!d.toString().equals(sum.optString("date"))) sub = "어제 내용 · ↻로 새로 고침";
            }
            if (err != null) sub = err + (sub.isEmpty() ? "" : " · " + sub);
            if (setup) sub = "눌러서 다시 설정 · " + sub;
            v.setTextViewText(R.id.w_sub, sub);

            JSONArray rows = sum == null ? new JSONArray() : sum.optJSONArray("rows");
            if (rows == null) rows = new JSONArray();
            for (int i = 0; i < Math.min(6, rows.length()); i++) {
                JSONObject r = rows.optJSONObject(i);
                if (r == null) continue;
                v.setViewVisibility(ROW[i], View.VISIBLE);
                v.setTextViewText(TXT[i], r.optString("t"));
                int col = Color.parseColor("#1F4FA3");
                try { col = Color.parseColor(r.optString("c", "#1F4FA3")); } catch (Exception ignored) { }
                v.setTextColor(DOT[i], col);
            }
            int more = sum == null ? 0 : sum.optInt("more");
            if (rows.length() == 0) {
                v.setViewVisibility(R.id.w_empty, View.VISIBLE);
                v.setTextViewText(R.id.w_empty, sum == null ? "불러오는 중…" : "오늘 일정과 할 일이 없습니다.");
            } else if (more > 0) {
                v.setViewVisibility(R.id.w_empty, View.VISIBLE);
                v.setTextViewText(R.id.w_empty, "외 " + more + "건 · 눌러서 앱 열기");
            }
            m.updateAppWidget(id, v);
        }
    }
}
