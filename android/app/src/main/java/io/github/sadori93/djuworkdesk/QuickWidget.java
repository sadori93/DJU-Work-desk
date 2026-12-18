package io.github.sadori93.djuworkdesk;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.RemoteViews;

/** A. 버튼형 위젯: 누르면 앱이 그 화면으로 열림 */
public class QuickWidget extends AppWidgetProvider {
    static final String URL = "https://sadori93.github.io/DJU-Work-desk/m/";

    static PendingIntent open(Context c, String hash, int code) {
        Intent i = new Intent(c, MainLauncher.class).setAction(Intent.ACTION_VIEW).setData(Uri.parse(URL + "#" + hash))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        for (int id : ids) {
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_quick);
            v.setOnClickPendingIntent(R.id.q_todo, open(c, "todo/add", 11));
            v.setOnClickPendingIntent(R.id.q_event, open(c, "evf/new", 12));
            v.setOnClickPendingIntent(R.id.q_memo, open(c, "memoe/new", 13));
            v.setOnClickPendingIntent(R.id.q_wr, open(c, "wr", 14));
            m.updateAppWidget(id, v);
        }
    }
}
