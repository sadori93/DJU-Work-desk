package io.github.sadori93.djuworkdesk;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.TimePickerDialog;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.CheckBox;
import android.widget.Switch;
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

/** 휴대폰 앱 설정: 학교 계정·PIN(위젯·알림·공유에 씀) / 알림 / 아침 요약 / 지문 잠금 */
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
        box.addView(text("휴대폰 앱 설정", 22, Color.parseColor("#0C2252")));
        box.addView(text("위젯·알림·아침 요약·공유로 추가가 앱을 열지 않아도 동작하려면, 이 휴대폰에서 한 번 학교 계정을 연결하고 모바일 PIN을 넣어야 합니다. PIN은 휴대폰 보안 저장소에 암호화해서 보관합니다.", 15, Color.parseColor("#3D475C")));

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
        reset.setText("계정·PIN 연결 지우기");
        reset.setOnClickListener(v -> { Store.clear(this); TodayWidget.updateAll(this); Toast.makeText(this, "연결을 지웠습니다", Toast.LENGTH_SHORT).show(); finish(); });
        box.addView(reset);
        addMore(box);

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
                Store.putSecure(this, "snap", d.toString());
                Alarms.update(getApplicationContext(), d);
                Store.put(this, "needSetup", null);
                Store.put(this, "error", null);
                DjuSync.schedule(getApplicationContext());
                TodayWidget.updateAll(getApplicationContext());
                runOnUiThread(() -> { Toast.makeText(this, "연결을 마쳤습니다", Toast.LENGTH_SHORT).show(); status.setText("연결 완료 · 아래에서 알림을 설정할 수 있습니다"); save.setEnabled(true); askNotify(); });
            } catch (Exception e) {
                runOnUiThread(() -> { status.setText(e.getMessage() == null ? "확인하지 못했습니다" : e.getMessage()); save.setEnabled(true); });
            }
        }).start();
    }

    /* ───────── v1.4 알림 · 아침 요약 · 지문 잠금 ───────── */
    private static final int REQ_NOTI = 7002;
    private TextView notiState;

    private Switch sw(String label, boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(this); s.setText(label); s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16); s.setChecked(on); s.setPadding(0, dp(8), 0, dp(8)); s.setOnCheckedChangeListener(l); return s;
    }
    private CheckBox cb(String label, String key, boolean def) {
        CheckBox c = new CheckBox(this); c.setText(label); c.setChecked(Alarms.mFlag(this, key, def));
        c.setOnCheckedChangeListener((v, on) -> { Store.put(this, "m_" + key, on ? "1" : "0"); Alarms.scheduleMorning(this); }); return c;
    }
    private void askNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, REQ_NOTI);
        drawNoti();
    }
    @Override
    public void onRequestPermissionsResult(int req, String[] p, int[] r) { super.onRequestPermissionsResult(req, p, r); drawNoti(); }
    @Override
    protected void onResume() { super.onResume(); drawNoti(); }
    private void drawNoti() {
        if (notiState == null) return;
        boolean ok = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
        boolean exact = Build.VERSION.SDK_INT < 31 || (am != null && am.canScheduleExactAlarms());
        notiState.setText((ok ? "● 알림 허용됨" : "○ 알림이 꺼져 있습니다 → [알림 허용하기]") + (exact ? "" : "\n○ 정확한 시각 알림이 꺼져 있어 몇 분 늦을 수 있습니다 → [정확한 시각 허용]"));
    }

    private void addMore(LinearLayout box) {
        int dark = Color.parseColor("#18202F"), mut = Color.parseColor("#6B7489");
        // 알림
        box.addView(text(" ", 8, mut));
        box.addView(text("알림", 20, Color.parseColor("#0C2252")));
        box.addView(text("PC(또는 휴대폰)에서 [알림]을 지정한 일정·할 일만 알려 줍니다. 앱을 닫아도, 인터넷이 없어도 정해진 시각에 옵니다. 새 알림은 15분 안팎으로 받아 옵니다.", 14, mut));
        notiState = text("", 14, dark); box.addView(notiState);
        box.addView(sw("일정·할 일 알림 받기", Alarms.itemsOn(this), (v, on) -> { Store.put(this, "al_on", on ? "1" : "0"); Alarms.scheduleAll(this); }));
        Button allow = new Button(this); allow.setText("알림 허용하기"); allow.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askNotify();
            else if (Build.VERSION.SDK_INT >= 26) startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }); box.addView(allow);
        if (Build.VERSION.SDK_INT >= 31) { Button ex = new Button(this); ex.setText("정확한 시각 허용"); ex.setOnClickListener(v -> { try { startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))); } catch (Exception e) { Toast.makeText(this, "설정 화면을 열지 못했습니다", Toast.LENGTH_SHORT).show(); } }); box.addView(ex); }
        Button test = new Button(this); test.setText("시험 알림 띄우기"); test.setOnClickListener(v -> { Alarms.ensureChannels(this); AlarmReceiver.show(this, Alarms.CH_ITEM, 4242, "알림 시험", "이렇게 알림이 옵니다.", "home"); }); box.addView(test);

        // 아침 요약
        box.addView(text(" ", 8, mut));
        box.addView(text("아침 요약 알림", 20, Color.parseColor("#0C2252")));
        box.addView(text("정한 시각에 오늘 일정·할 일을 한 번 요약해 알려 줍니다.", 14, mut));
        box.addView(sw("아침 요약 받기", Alarms.mOn(this), (v, on) -> { Store.put(this, "m_on", on ? "1" : "0"); Alarms.scheduleMorning(this); if (on) askNotify(); }));
        Button time = new Button(this); time.setText("시각: " + Alarms.mTime(this));
        time.setOnClickListener(v -> { String[] t = Alarms.mTime(this).split(":"); new TimePickerDialog(this, (tp, h, m) -> { String s2 = String.format(java.util.Locale.KOREA, "%02d:%02d", h, m); Store.put(this, "m_time", s2); time.setText("시각: " + s2); Alarms.scheduleMorning(this); }, Integer.parseInt(t[0]), Integer.parseInt(t[1]), false).show(); });
        box.addView(time);
        box.addView(text("요일", 15, dark));
        LinearLayout days = new LinearLayout(this); days.setOrientation(LinearLayout.HORIZONTAL);
        String[] W = { "월", "화", "수", "목", "금", "토", "일" };
        CheckBox[] dc = new CheckBox[7];
        for (int i = 0; i < 7; i++) {
            final int k = i; dc[i] = new CheckBox(this); dc[i].setText(W[i]); dc[i].setChecked(Alarms.mDays(this).charAt(i) == '1');
            dc[i].setOnCheckedChangeListener((v, on) -> { char[] a = Alarms.mDays(this).toCharArray(); a[k] = on ? '1' : '0'; Store.put(this, "m_days", new String(a)); Alarms.scheduleMorning(this); });
            days.addView(dc[i]);
        }
        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this); hs.addView(days); box.addView(hs);
        LinearLayout pre = new LinearLayout(this); pre.setOrientation(LinearLayout.HORIZONTAL);
        for (String[] o : new String[][] { { "매일", "1111111" }, { "평일만", "1111100" } }) { Button bt = new Button(this); bt.setText(o[0]); bt.setOnClickListener(v -> { for (int i = 0; i < 7; i++) dc[i].setChecked(o[1].charAt(i) == '1'); }); pre.addView(bt); }
        box.addView(pre);
        CheckBox hol = new CheckBox(this); hol.setText("공휴일에는 보내지 않기"); hol.setChecked(Alarms.mFlag(this, "skipHol", true)); hol.setOnCheckedChangeListener((v, on) -> Store.put(this, "m_skipHol", on ? "1" : "0")); box.addView(hol);
        box.addView(text("포함할 내용", 15, dark));
        box.addView(cb("오늘 일정", "ev", true));
        box.addView(cb("오늘 마감·지난 할 일", "todo", true));
        box.addView(cb("이번 주 마감 업무", "task", true));
        box.addView(cb("새로 들어온·기한 지난 작업의뢰", "wr", true));
        box.addView(cb("오늘 알림 예정 목록", "al", false));
        box.addView(cb("내용이 없어도 '일정 없음'으로 보내기", "empty", false));
        Button prev = new Button(this); prev.setText("지금 미리 보기"); prev.setOnClickListener(v -> {
            String[] m = Alarms.morning(this);
            if (m == null) Toast.makeText(this, "보낼 내용이 없습니다 (또는 아직 데이터를 받지 않음)", Toast.LENGTH_LONG).show();
            else { Alarms.ensureChannels(this); AlarmReceiver.show(this, Alarms.CH_MORNING, 9001, m[0], m[1], "home"); }
        }); box.addView(prev);

        // 지문 잠금
        box.addView(text(" ", 8, mut));
        box.addView(text("지문 잠금", 20, Color.parseColor("#0C2252")));
        box.addView(text("앱 아이콘이나 알림으로 앱을 열 때 지문(또는 화면 잠금)을 확인합니다. 앱 화면의 PIN 입력 창에서 'PIN 기억하기'를 켜 두면, 이후에는 PIN 대신 지문만 확인하면 됩니다. 방금 연 경우 3분 동안은 다시 묻지 않습니다.", 14, mut));
        box.addView(sw("앱을 열 때 지문 확인", "1".equals(Store.get(this, "lock_on")), (v, on) -> {
            if (on && Build.VERSION.SDK_INT < 28) { Toast.makeText(this, "이 휴대폰(안드로이드 9 미만)에서는 쓸 수 없습니다", Toast.LENGTH_LONG).show(); v.setChecked(false); return; }
            Store.put(this, "lock_on", on ? "1" : "0");
        }));
        box.addView(text("공유로 추가: 카톡·문자·갤러리에서 [공유] → 'DJU 업무에 추가'를 고르면 할 일이나 메모로 저장됩니다.", 14, mut));
        drawNoti();
    }
}
