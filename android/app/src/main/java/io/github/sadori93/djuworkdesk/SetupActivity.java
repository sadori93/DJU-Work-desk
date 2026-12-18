package io.github.sadori93.djuworkdesk;

import android.app.Activity;
import android.content.Intent;
import android.content.IntentSender;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;

import org.json.JSONObject;

/** 오늘 위젯 설정: 학교 계정 연결 → PIN 입력 → 확인 후 저장 */
public class SetupActivity extends Activity {
    private static final int REQ_AUTH = 7001;
    private String token;
    private TextView status;
    private EditText pin;
    private Button connect, save;

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    private TextView text(String s, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(6));
        t.setLineSpacing(0, 1.25f);
        return t;
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(18), dp(22), dp(24));
        box.addView(text("오늘 위젯", 22, Color.parseColor("#0C2252")));
        box.addView(text("홈 화면 위젯이 앱을 열지 않아도 오늘 일정과 할 일을 보여 주려면, 이 휴대폰에서 한 번 학교 계정을 연결하고 모바일 PIN을 넣어야 합니다. PIN은 휴대폰 보안 저장소에 암호화해서 보관합니다.", 15, Color.parseColor("#3D475C")));

        box.addView(text("1. 학교 계정 연결", 17, Color.parseColor("#18202F")));
        connect = new Button(this);
        connect.setText("학교 계정 연결하기");
        connect.setOnClickListener(v -> authorize());
        box.addView(connect);

        box.addView(text("2. 모바일 PIN (PC 환경설정 > 휴대폰 연동에서 정한 PIN)", 17, Color.parseColor("#18202F")));
        pin = new EditText(this);
        pin.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        pin.setHint("숫자 4~8자리");
        pin.setGravity(Gravity.CENTER);
        box.addView(pin);
        save = new Button(this);
        save.setText("확인하고 저장");
        save.setEnabled(false);
        save.setOnClickListener(v -> saveAndTest());
        box.addView(save);

        status = text("", 14, Color.parseColor("#6B7489"));
        box.addView(status);

        Button reset = new Button(this);
        reset.setText("위젯 설정 지우기");
        reset.setOnClickListener(v -> { Store.clear(this); TodayWidget.updateAll(this); Toast.makeText(this, "위젯 설정을 지웠습니다", Toast.LENGTH_SHORT).show(); finish(); });
        box.addView(reset);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        sv.addView(box);
        setContentView(sv);
        String email = Store.get(this, "email");
        status.setText(email != null ? "이전에 연결한 계정: " + email : "");
    }

    private void authorize() {
        status.setText("학교 계정 확인 중…");
        Identity.getAuthorizationClient(this).authorize(DjuSync.request(null))
                .addOnSuccessListener(r -> {
                    if (r.hasResolution()) {
                        try {
                            startIntentSenderForResult(r.getPendingIntent().getIntentSender(), REQ_AUTH, null, 0, 0, 0);
                        } catch (IntentSender.SendIntentException e) { status.setText("계정 확인 화면을 열지 못했습니다: " + e.getMessage()); }
                    } else onToken(r.getAccessToken());
                })
                .addOnFailureListener(e -> status.setText("연결하지 못했습니다: " + e.getMessage()));
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_AUTH) return;
        try {
            AuthorizationResult r = Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data);
            onToken(r.getAccessToken());
        } catch (Exception e) { status.setText("연결을 취소했거나 실패했습니다."); }
    }

    private void onToken(String tk) {
        if (tk == null) { status.setText("토큰을 받지 못했습니다. 다시 시도해 주세요."); return; }
        token = tk;
        new Thread(() -> {
            String email = DjuSync.email(tk);
            if (email != null) Store.put(this, "email", email);
            runOnUiThread(() -> {
                status.setText("연결됨" + (email != null ? ": " + email : "") + " · 이제 PIN을 넣어 주세요");
                connect.setText("다른 계정으로 다시 연결");
                save.setEnabled(true);
                pin.requestFocus();
            });
        }).start();
    }

    private void saveAndTest() {
        String p = pin.getText().toString().trim();
        if (!p.matches("\\d{4,8}")) { status.setText("PIN은 숫자 4~8자리입니다."); return; }
        if (token == null) { status.setText("먼저 학교 계정을 연결해 주세요."); return; }
        save.setEnabled(false);
        status.setText("PC에서 보낸 내용을 확인하는 중… (몇 초 걸려요)");
        new Thread(() -> {
            try {
                JSONObject d = DjuSync.fetch(token, p);
                Store.setPin(this, p);
                Store.put(this, "summary", DjuSync.summarize(d).toString());
                Store.put(this, "needSetup", null);
                Store.put(this, "error", null);
                DjuSync.schedule(getApplicationContext());
                TodayWidget.updateAll(getApplicationContext());
                runOnUiThread(() -> { Toast.makeText(this, "위젯 설정을 마쳤습니다", Toast.LENGTH_SHORT).show(); finish(); });
            } catch (Exception e) {
                runOnUiThread(() -> { status.setText(e.getMessage() == null ? "확인하지 못했습니다" : e.getMessage()); save.setEnabled(true); });
            }
        }).start();
    }
}
