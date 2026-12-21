package io.github.sadori93.djuworkdesk;

import android.app.Activity;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;

/** v1.4 앱 입구: '지문 잠금'을 켰으면 지문(또는 화면 잠금)으로 확인한 뒤 앱 화면을 엶 */
public class LockActivity extends Activity {
    static final long GRACE = 3 * 60 * 1000L; // 방금 풀었으면 3분 동안은 다시 묻지 않음

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent fwd = new Intent(this, MainLauncher.class);
        if (getIntent() != null && getIntent().getData() != null) { fwd.setAction(Intent.ACTION_VIEW); fwd.setData(getIntent().getData()); }
        fwd.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (!"1".equals(Store.get(this, "lock_on")) || Build.VERSION.SDK_INT < 28 || recentlyUnlocked()) { go(fwd); return; }
        BiometricPrompt.Builder pb = new BiometricPrompt.Builder(this).setTitle("DJU 업무").setSubtitle("지문으로 잠금을 풀어 주세요");
        if (Build.VERSION.SDK_INT >= 30) pb.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
        else pb.setNegativeButton("취소", getMainExecutor(), (d, w) -> finish());
        try {
            pb.build().authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) { Store.put(LockActivity.this, "lock_at", String.valueOf(System.currentTimeMillis())); go(fwd); }
                @Override public void onAuthenticationError(int code, CharSequence msg) { finish(); }
            });
        } catch (Exception e) { go(fwd); } // 지문을 쓸 수 없는 휴대폰이면 그냥 엶
    }

    private boolean recentlyUnlocked() {
        try { return System.currentTimeMillis() - Long.parseLong(Store.get(this, "lock_at")) < GRACE; } catch (Exception e) { return false; }
    }

    private void go(Intent fwd) { startActivity(fwd); finish(); overridePendingTransition(0, 0); }
}
