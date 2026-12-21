package io.github.sadori93.djuworkdesk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 휴대폰을 껐다 켜거나 앱을 업데이트하면 예약한 알림이 지워지므로 다시 예약 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent in) {
        try { Alarms.scheduleAll(c); } catch (Exception ignored) { }
        try { if (Store.getPin(c) != null) { DjuSync.schedule(c); DjuSync.refreshNow(c); } } catch (Exception ignored) { }
    }
}
