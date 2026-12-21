package io.github.sadori93.djuworkdesk;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** 위젯 설정 보관: PIN은 휴대폰 보안 저장소(Android Keystore) 키로 암호화해서 저장 */
final class Store {
    private Store() {}
    private static final String KEY_ALIAS = "dju_widget_pin";

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("dju_widget", Context.MODE_PRIVATE); }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return kg.generateKey();
    }

    static void setPin(Context c, String pin) throws Exception {
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key());
        byte[] ct = ci.doFinal(pin.getBytes(StandardCharsets.UTF_8));
        prefs(c).edit()
                .putString("pin_iv", Base64.encodeToString(ci.getIV(), Base64.NO_WRAP))
                .putString("pin_ct", Base64.encodeToString(ct, Base64.NO_WRAP)).apply();
    }

    static String getPin(Context c) {
        try {
            SharedPreferences p = prefs(c);
            String iv = p.getString("pin_iv", null), ct = p.getString("pin_ct", null);
            if (iv == null || ct == null) return null;
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(ci.doFinal(Base64.decode(ct, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    /** 아침 요약용으로 받아 둔 데이터: 휴대폰 보안 저장소 키로 암호화한 파일 */
    static void putSecure(Context c, String name, String value) {
        try {
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.ENCRYPT_MODE, key());
            byte[] ct = ci.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] iv = ci.getIV();
            java.io.File f = new java.io.File(c.getFilesDir(), name + ".enc"), t = new java.io.File(c.getFilesDir(), name + ".tmp");
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(t)) { o.write(iv.length); o.write(iv); o.write(ct); }
            if (!t.renameTo(f)) { f.delete(); t.renameTo(f); }
        } catch (Exception ignored) { }
    }

    static String getSecure(Context c, String name) {
        try {
            java.io.File f = new java.io.File(c.getFilesDir(), name + ".enc");
            if (!f.exists()) return null;
            byte[] all = java.nio.file.Files.readAllBytes(f.toPath());
            int n = all[0];
            byte[] iv = java.util.Arrays.copyOfRange(all, 1, 1 + n), ct = java.util.Arrays.copyOfRange(all, 1 + n, all.length);
            Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(ci.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    static String get(Context c, String k) { return prefs(c).getString(k, null); }
    static void put(Context c, String k, String v) { prefs(c).edit().putString(k, v).apply(); }

    static void clear(Context c) { prefs(c).edit().clear().apply(); try { new java.io.File(c.getFilesDir(), "snap.enc").delete(); } catch (Exception ignored) { } }
}
