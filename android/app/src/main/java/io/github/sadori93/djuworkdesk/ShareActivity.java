package io.github.sadori93.djuworkdesk;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** v1.4 다른 앱의 [공유] → 할 일 또는 메모로 저장 (사진·파일은 메모 첨부) */
public class ShareActivity extends Activity {
    static final long MAX = 25L * 1024 * 1024;
    private final List<Uri> uris = new ArrayList<>();
    private EditText text;
    private RadioButton asTodo, asMemo;
    private String due = LocalDate.now().toString();
    private TextView dueLabel, status;
    private Button save;

    private int dp(int v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }
    private TextView label(String s, int sp, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp); t.setTextColor(color); t.setPadding(0, dp(6), 0, dp(4)); return t; }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent in = getIntent();
        String t = in.getStringExtra(Intent.EXTRA_TEXT), sub = in.getStringExtra(Intent.EXTRA_SUBJECT);
        if (Intent.ACTION_SEND.equals(in.getAction())) { Uri u = in.getParcelableExtra(Intent.EXTRA_STREAM); if (u != null) uris.add(u); }
        else if (Intent.ACTION_SEND_MULTIPLE.equals(in.getAction())) { ArrayList<Uri> us = in.getParcelableArrayListExtra(Intent.EXTRA_STREAM); if (us != null) for (Uri u : us) if (uris.size() < 10) uris.add(u); }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(20));
        box.addView(label("DJU 업무에 추가", 21, Color.parseColor("#0C2252")));
        text = new EditText(this);
        text.setMinLines(3);
        text.setGravity(Gravity.TOP);
        String body = ((sub != null && !sub.isEmpty() && (t == null || !t.contains(sub))) ? sub + "\n" : "") + (t == null ? "" : t);
        text.setText(body.trim());
        text.setHint(uris.isEmpty() ? "내용" : "메모 내용 (선택)");
        box.addView(text);

        RadioGroup g = new RadioGroup(this);
        g.setOrientation(RadioGroup.HORIZONTAL);
        asTodo = new RadioButton(this); asTodo.setText("할 일로"); asTodo.setId(1);
        asMemo = new RadioButton(this); asMemo.setText("메모로"); asMemo.setId(2);
        g.addView(asTodo); g.addView(asMemo);
        box.addView(g);

        LinearLayout dueRow = new LinearLayout(this);
        dueRow.setOrientation(LinearLayout.HORIZONTAL);
        dueRow.setGravity(Gravity.CENTER_VERTICAL);
        dueLabel = label("", 15, Color.parseColor("#3D475C"));
        dueRow.addView(dueLabel);
        for (String[] o : new String[][] { { "오늘", "0" }, { "내일", "1" }, { "날짜", "p" }, { "없음", "-" } }) {
            Button bt = new Button(this); bt.setText(o[0]); bt.setAllCaps(false);
            bt.setOnClickListener(v -> {
                if ("p".equals(o[1])) { LocalDate d = due.isEmpty() ? LocalDate.now() : LocalDate.parse(due); new DatePickerDialog(this, (dp, y, m, dd) -> { due = LocalDate.of(y, m + 1, dd).toString(); drawDue(); }, d.getYear(), d.getMonthValue() - 1, d.getDayOfMonth()).show(); }
                else { due = "-".equals(o[1]) ? "" : LocalDate.now().plusDays(Integer.parseInt(o[1])).toString(); drawDue(); }
            });
            dueRow.addView(bt);
        }
        box.addView(dueRow);

        if (!uris.isEmpty()) {
            box.addView(label("첨부 " + uris.size() + "개 (메모에 붙여 PC로 보냅니다)", 15, Color.parseColor("#18202F")));
            for (Uri u : uris) box.addView(label("· " + nameOf(u), 14, Color.parseColor("#6B7489")));
            asMemo.setChecked(true); asTodo.setEnabled(false);
        } else asTodo.setChecked(true);
        g.setOnCheckedChangeListener((gr, id) -> dueRow.setVisibility(id == 1 ? android.view.View.VISIBLE : android.view.View.GONE));
        dueRow.setVisibility(asTodo.isChecked() ? android.view.View.VISIBLE : android.view.View.GONE);
        drawDue();

        status = label("", 14, Color.parseColor("#6B7489"));
        box.addView(status);
        save = new Button(this); save.setText("저장해서 PC로 보내기"); save.setOnClickListener(v -> doSave());
        Button cancel = new Button(this); cancel.setText("취소"); cancel.setOnClickListener(v -> finish());
        box.addView(save); box.addView(cancel);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(Color.WHITE); sv.addView(box);
        setContentView(sv);
    }

    private void drawDue() { dueLabel.setText(due.isEmpty() ? "기한 없음  " : "기한 " + due.substring(5).replace('-', '/') + "  "); }

    private String nameOf(Uri u) {
        try (Cursor c = getContentResolver().query(u, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) { }
        String s = u.getLastPathSegment(); return s == null ? "파일" : s;
    }

    private byte[] read(Uri u) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(u); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536]; int n; long total = 0;
            while ((n = in.read(buf)) > 0) { total += n; if (total > MAX) throw new Exception("25MB가 넘는 파일은 보낼 수 없습니다"); out.write(buf, 0, n); }
            return out.toByteArray();
        }
    }

    private void doSave() {
        String s = text.getText().toString().trim();
        if (s.isEmpty() && uris.isEmpty()) { status.setText("내용을 넣어 주세요"); return; }
        String pin = Store.getPin(this);
        if (pin == null) { status.setText("먼저 휴대폰 앱 설정에서 학교 계정과 PIN을 연결해 주세요."); startActivity(new Intent(this, SetupActivity.class)); return; }
        save.setEnabled(false);
        status.setText("보내는 중…");
        boolean todo = asTodo.isChecked();
        new Thread(() -> {
            try {
                String tk = DjuSync.token(getApplicationContext());
                if (tk == null) throw new DjuSync.NeedSetup("학교 계정 연결을 다시 해 주세요 (휴대폰 앱 설정)");
                JSONArray ops = new JSONArray();
                String firstLine = s.isEmpty() ? "" : s.split("\n")[0];
                if (todo) {
                    ops.put(new JSONObject().put("type", "todo.add").put("tid", DjuSync.rid()).put("name", firstLine.length() > 200 ? firstLine.substring(0, 200) : firstLine).put("due", due));
                } else {
                    String mid = DjuSync.rid();
                    String title = firstLine.isEmpty() ? (uris.isEmpty() ? "공유한 메모" : nameOf(uris.get(0))) : (firstLine.length() > 60 ? firstLine.substring(0, 60) : firstLine);
                    ops.put(new JSONObject().put("type", "memo.save").put("mid", mid).put("title", title).put("body", s));
                    if (!uris.isEmpty()) {
                        JSONArray files = new JSONArray();
                        int i = 0;
                        for (Uri u : uris) {
                            i++;
                            final int k = i;
                            runOnUiThread(() -> status.setText("첨부 올리는 중… (" + k + "/" + uris.size() + ")"));
                            String type = getContentResolver().getType(u);
                            files.put(new JSONObject().put("fid", DjuSync.uploadFile(tk, pin, read(u))).put("name", nameOf(u)).put("type", type == null ? "" : type));
                        }
                        ops.put(new JSONObject().put("type", "memo.att").put("mid", mid).put("files", files).put("title", title).put("body", s));
                    }
                }
                DjuSync.uploadOps(tk, pin, ops);
                runOnUiThread(() -> { Toast.makeText(this, (todo ? "할 일" : "메모") + "로 보냈습니다. PC에 반영되면 앱에 보입니다.", Toast.LENGTH_LONG).show(); finish(); });
            } catch (Exception e) {
                runOnUiThread(() -> { status.setText(e.getMessage() == null ? "보내지 못했습니다. 인터넷을 확인해 주세요." : e.getMessage()); save.setEnabled(true); });
            }
        }).start();
    }
}
