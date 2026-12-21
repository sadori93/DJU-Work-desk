package io.github.sadori93.djuworkdesk;

import android.accounts.Account;
import android.content.Context;
import android.util.Base64;

import androidx.work.Constraints;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** 드라이브 앱 전용 공간의 dju-mobile.json 을 받아 PIN으로 풀고, 오늘 위젯에 보일 요약만 저장 */
final class DjuSync {
    private DjuSync() {}
    static final String SCOPE_DRIVE = "https://www.googleapis.com/auth/drive.appdata";
    static final String SCOPE_EMAIL = "email";
    static final String FILE = "dju-mobile.json";

    static class NeedSetup extends Exception { NeedSetup(String m) { super(m); } }

    static AuthorizationRequest request(String email) {
        List<Scope> scopes = Arrays.asList(new Scope(SCOPE_DRIVE), new Scope(SCOPE_EMAIL));
        AuthorizationRequest.Builder b = AuthorizationRequest.builder().setRequestedScopes(scopes);
        if (email != null && !email.isEmpty()) b.setAccount(new Account(email, "com.google"));
        return b.build();
    }

    /** 백그라운드에서 토큰 받기 (사용자 확인이 필요하면 null) */
    static String token(Context c) throws Exception {
        AuthorizationResult r = Tasks.await(Identity.getAuthorizationClient(c).authorize(request(Store.get(c, "email"))), 40, TimeUnit.SECONDS);
        if (r.hasResolution()) return null;
        return r.getAccessToken();
    }

    static String http(String url, String token) throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(30000);
        con.setRequestProperty("Authorization", "Bearer " + token);
        int code = con.getResponseCode();
        if (code == 401 || code == 403) throw new NeedSetup("학교 계정 연결을 다시 해 주세요");
        if (code >= 400) throw new Exception("드라이브 요청 실패 (" + code + ")");
        try (InputStream in = con.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { con.disconnect(); }
    }

    static String email(String token) {
        try { return new JSONObject(http("https://www.googleapis.com/oauth2/v3/userinfo", token)).optString("email", null); }
        catch (Exception e) { return null; }
    }

    static JSONObject decrypt(JSONObject enc, String pin) throws Exception {
        byte[] salt = Base64.decode(enc.getString("salt"), Base64.DEFAULT);
        byte[] iv = Base64.decode(enc.getString("iv"), Base64.DEFAULT);
        byte[] ct = Base64.decode(enc.getString("ct"), Base64.DEFAULT);
        int it = enc.optInt("it", 210000);
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = f.generateSecret(new PBEKeySpec(pin.toCharArray(), salt, it, 256)).getEncoded();
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return new JSONObject(new String(ci.doFinal(ct), StandardCharsets.UTF_8));
    }

    /** 드라이브에서 받아서 풀기 */
    static JSONObject fetch(String token, String pin) throws Exception {
        String q = URLEncoder.encode("name='" + FILE + "'", "UTF-8");
        JSONArray files = new JSONObject(http("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id)&q=" + q, token)).optJSONArray("files");
        if (files == null || files.length() == 0) throw new Exception("PC에서 보낸 내용이 아직 없습니다");
        String id = files.getJSONObject(0).getString("id");
        JSONObject enc = new JSONObject(http("https://www.googleapis.com/drive/v3/files/" + id + "?alt=media", token));
        try { return decrypt(enc, pin); }
        catch (Exception e) { throw new NeedSetup("PIN이 맞지 않습니다. 위젯을 눌러 다시 설정해 주세요"); }
    }

    private static boolean open(JSONObject r) {
        String st = r.optString("st", "");
        return st.isEmpty() || st.equals("신청") || st.equals("접수") || st.equals("진행중");
    }

    /** 위젯에 보일 줄만 골라서 요약 */
    static JSONObject summarize(JSONObject d) throws Exception {
        String today = LocalDate.now().toString();
        JSONArray rows = new JSONArray();
        int total = 0;
        JSONArray ev = d.optJSONArray("events");
        if (ev != null) for (int i = 0; i < ev.length(); i++) {
            JSONObject e = ev.getJSONObject(i);
            String s = e.optString("s"), en = e.optString("e", s);
            if (s.compareTo(today) > 0 || en.compareTo(today) < 0) continue;
            if ("task".equals(e.optString("kind")) && !today.equals(s) && !today.equals(en)) continue;
            String time = e.optString("time", "");
            total++;
            if (rows.length() < 6) rows.put(new JSONObject().put("t", (time.isEmpty() ? "" : time + " ") + e.optString("t")).put("c", e.optString("cc", "#1F4FA3")));
        }
        JSONArray ts = d.optJSONArray("tasks");
        int todo = 0;
        if (ts != null) for (int i = 0; i < ts.length(); i++) {
            JSONObject t = ts.getJSONObject(i);
            if (t.optBoolean("done")) continue;
            String due = t.optString("due", "");
            if (due.isEmpty()) due = t.optString("e", "");
            boolean isTodo = t.optBoolean("todo");
            if (isTodo) {
                if (!due.isEmpty() && due.compareTo(today) > 0) continue;
                todo++;
                total++;
                if (rows.length() < 6) rows.put(new JSONObject().put("t", (!due.isEmpty() && due.compareTo(today) < 0 ? "[지남] " : "") + t.optString("n")).put("c", "#2F8FD0"));
            } else if (!due.isEmpty() && due.compareTo(today) <= 0) {
                total++;
                if (rows.length() < 6) rows.put(new JSONObject().put("t", (due.compareTo(today) < 0 ? "[마감 지남] " : "[오늘 마감] ") + t.optString("n")).put("c", "#C62828"));
            }
        }
        int wrOpen = 0, wrLate = 0;
        JSONArray wr = d.optJSONArray("workreqs");
        if (wr != null) for (int i = 0; i < wr.length(); i++) {
            JSONObject r = wr.getJSONObject(i);
            if (!open(r)) continue;
            wrOpen++;
            String due = r.optString("due", "");
            if (!due.isEmpty() && due.compareTo(today) < 0) wrLate++;
        }
        return new JSONObject().put("date", today).put("pcAt", d.optLong("at")).put("at", System.currentTimeMillis())
                .put("rows", rows).put("more", Math.max(0, total - rows.length()))
                .put("todo", todo).put("wrOpen", wrOpen).put("wrLate", wrLate);
    }

    /** 위젯 새로 고침 (백그라운드 작업에서 부름) */
    static void refresh(Context c) throws Exception {
        String pin = Store.getPin(c);
        if (pin == null) throw new NeedSetup("눌러서 설정");
        String tk = token(c);
        if (tk == null) throw new NeedSetup("학교 계정 연결을 다시 해 주세요");
        JSONObject d = fetch(tk, pin);
        JSONObject sum = summarize(d);
        Store.put(c, "summary", sum.toString());
        Store.putSecure(c, "snap", d.toString());
        Alarms.update(c, d);
        Store.put(c, "error", null);
        TodayWidget.updateAll(c);
    }

    /* ───── v1.4 휴대폰에서 PC로 보내기 (공유로 추가) ───── */
    static JSONObject encrypt(byte[] plain, String pin) throws Exception {
        java.security.SecureRandom rnd = new java.security.SecureRandom();
        byte[] salt = new byte[16], iv = new byte[12];
        rnd.nextBytes(salt); rnd.nextBytes(iv);
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        byte[] key = f.generateSecret(new PBEKeySpec(pin.toCharArray(), salt, 210000, 256)).getEncoded();
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = ci.doFinal(plain);
        return new JSONObject().put("v", 1).put("kdf", "PBKDF2-SHA256").put("it", 210000)
                .put("salt", Base64.encodeToString(salt, Base64.NO_WRAP)).put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                .put("ct", Base64.encodeToString(ct, Base64.NO_WRAP)).put("at", System.currentTimeMillis());
    }

    /** 드라이브 앱 전용 공간에 JSON 파일 하나 올리고 아이디를 돌려줌 */
    static String upload(String token, String name, String json) throws Exception {
        String bd = "dja" + Long.toHexString(System.nanoTime());
        String meta = new JSONObject().put("name", name).put("parents", new JSONArray().put("appDataFolder")).toString();
        byte[] body = ("--" + bd + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" + meta + "\r\n--" + bd
                + "\r\nContent-Type: application/json\r\n\r\n" + json + "\r\n--" + bd + "--").getBytes(StandardCharsets.UTF_8);
        HttpURLConnection con = (HttpURLConnection) new URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id").openConnection();
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        con.setDoOutput(true);
        con.setRequestMethod("POST");
        con.setRequestProperty("Authorization", "Bearer " + token);
        con.setRequestProperty("Content-Type", "multipart/related; boundary=" + bd);
        con.setFixedLengthStreamingMode(body.length);
        try (java.io.OutputStream o = con.getOutputStream()) { o.write(body); }
        int code = con.getResponseCode();
        if (code == 401 || code == 403) throw new NeedSetup("학교 계정 연결을 다시 해 주세요");
        if (code >= 400) throw new Exception("드라이브 올리기 실패 (" + code + ")");
        try (InputStream in = con.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)).getString("id");
        } finally { con.disconnect(); }
    }

    static String rid() { return Long.toString(System.currentTimeMillis(), 36) + Long.toString((long) (Math.random() * 1e9), 36); }

    static String uploadFile(String token, String pin, byte[] bytes) throws Exception {
        return upload(token, "dju-file-" + System.currentTimeMillis() + "-" + rid().substring(0, 6) + ".json", encrypt(bytes, pin).toString());
    }

    static void uploadOps(String token, String pin, JSONArray ops) throws Exception {
        long now = System.currentTimeMillis();
        for (int i = 0; i < ops.length(); i++) { JSONObject o = ops.getJSONObject(i); if (!o.has("id")) o.put("id", rid() + i); if (!o.has("ts")) o.put("ts", now); }
        JSONObject pack = new JSONObject().put("v", 1).put("ops", ops);
        upload(token, "dju-ops-" + now + "-" + rid().substring(0, 6) + ".json", encrypt(pack.toString().getBytes(StandardCharsets.UTF_8), pin).toString());
    }

    static Constraints net() { return new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build(); }

    static void schedule(Context c) {
        WorkManager.getInstance(c).enqueueUniquePeriodicWork("dju-today", ExistingPeriodicWorkPolicy.UPDATE,
                new PeriodicWorkRequest.Builder(SyncWorker.class, 15, TimeUnit.MINUTES).setConstraints(net()).build());
    }

    static void refreshNow(Context c) {
        WorkManager.getInstance(c).enqueueUniqueWork("dju-now", ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(SyncWorker.class).setConstraints(net()).build());
    }
}
