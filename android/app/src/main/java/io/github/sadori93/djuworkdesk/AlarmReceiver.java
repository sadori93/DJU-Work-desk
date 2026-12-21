package io.github.sadori93.djuworkdesk;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

/** 예약한 시각이 되면 알림을 띄움. 누르면 앱(잠금 확인 → 해당 화면)으로 */
public class AlarmReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        Alarms.ensureChannels(c);
        String act = in.getAction();
        if (Alarms.ACT_MORNING.equals(act)) {
            try {
                String[] m = Alarms.morning(c);
                if (m != null) show(c, Alarms.CH_MORNING, 9001, m[0], m[1], "home");
            } finally { Alarms.scheduleMorning(c); DjuSync.refreshNow(c); }
            return;
        }
        if (!Alarms.ACT_ITEM.equals(act) || !Alarms.itemsOn(c)) return;
        String key = in.getStringExtra("key");
        show(c, Alarms.CH_ITEM, key == null ? 1 : key.hashCode(), in.getStringExtra("title"), in.getStringExtra("body"), in.getStringExtra("route"));
    }

    static void show(Context c, String ch, int id, String title, String body, String route) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Intent open = new Intent(c, LockActivity.class).setAction(Intent.ACTION_VIEW)
                .setData(Uri.parse(Alarms.BASE + "#" + (route == null ? "home" : route)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent p = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, ch) : new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat).setContentTitle(title == null ? "DJU 업무" : title)
                .setContentText(body == null ? "" : body.split("\n")[0])
                .setStyle(new Notification.BigTextStyle().bigText(body == null ? "" : body))
                .setAutoCancel(true).setContentIntent(p).setShowWhen(true)
                .setColor(0xFF1F4FA3);
        try { nm.notify(id, b.build()); } catch (SecurityException ignored) { }
    }
}
