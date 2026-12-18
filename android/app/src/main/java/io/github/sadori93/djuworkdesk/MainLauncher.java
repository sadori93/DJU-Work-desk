package io.github.sadori93.djuworkdesk;

import android.os.Bundle;

import com.google.androidbrowserhelper.trusted.LauncherActivity;

/** 앱을 열 때마다 오늘 위젯도 같이 새로 고침 */
public class MainLauncher extends LauncherActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try { if (Store.getPin(this) != null) DjuSync.refreshNow(getApplicationContext()); } catch (Exception ignored) { }
    }
}
