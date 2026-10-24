package com.unis.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyStore;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Reads the same staged URL and encrypted token used by MainActivity. */
public final class BackendConfigurationStore {
    private static final String PREFS = "unis_prefs";
    private static final String SECURE_PREFS = "unis_secure_blob_v2";
    private static final String KEY_ALIAS = "unis_smartthings_key_v2";
    private static final String URL_KEY = "server_stage_backend_url";
    private static final String TOKEN_KEY = "secure_server_stage_backend_token";
    private static final String LOCAL_VOIP_URL_KEY = "local_voip_backend_url";
    private static final String OWNER_APP_TOKEN_KEY = "secure_twilio_owner_app_token";
    private static final String CONFIG_LOCKED_KEY = "server_config_locked";
    private static final String DEFAULT_BACKEND_URL = BuildConfig.BACKEND_BASE_URL;

    private BackendConfigurationStore() { }

    public static String getBackendUrl(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean locked = preferences.getBoolean(CONFIG_LOCKED_KEY, false);
        String stagedUrl = locked ? "" : preferences.getString(URL_KEY, "");
        String legacyUrl = locked ? "" : preferences.getString("backend_url", "");
        String environmentUrl = firstNonEmpty(
                System.getenv("UNIS_BACKEND_URL"),
                System.getenv("UNIS_PUBLIC_BACKEND_URL"),
                System.getenv("PUBLIC_BASE_URL"),
                System.getenv("BACKEND_URL")
        );
        if (locked) {
            return SecureServerConfig.resolvePrimaryUrl(true, DEFAULT_BACKEND_URL, "", "", environmentUrl);
        }
        return SecureServerConfig.resolvePrimaryUrl(
                false,
                DEFAULT_BACKEND_URL,
                stagedUrl,
                legacyUrl,
                environmentUrl
        );
    }

    public static String getVoipBackendUrl(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String localUrl = SecureServerConfig.trimBackendUrl(
                preferences.getString(LOCAL_VOIP_URL_KEY, "")
        );
        return SecureServerConfig.isValidLocalHttpUrl(localUrl) ? localUrl : getBackendUrl(context);
    }

    public static String getLocalVoipBackendUrl(Context context) {
        String value = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(LOCAL_VOIP_URL_KEY, "");
        return SecureServerConfig.isValidLocalHttpUrl(value) ? value : "";
    }

    public static boolean setLocalVoipBackendUrl(Context context, String url) {
        String value = SecureServerConfig.trimBackendUrl(url);
        if (!SecureServerConfig.isValidLocalHttpUrl(value)) return false;
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(LOCAL_VOIP_URL_KEY, value)
                .apply();
        return true;
    }

    public static void clearLocalVoipBackendUrl(Context context) {
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(LOCAL_VOIP_URL_KEY)
                .apply();
    }

    public static String getBackendToken(Context context) {
        SharedPreferences preferences = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (preferences.getBoolean(CONFIG_LOCKED_KEY, false)) return BuildConfig.APP_CLIENT_TOKEN;

        SharedPreferences securePreferences = context.getApplicationContext()
                .getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE);
        String packed = securePreferences.getString(TOKEN_KEY, "");
        if (packed == null || packed.isEmpty()) return BuildConfig.APP_CLIENT_TOKEN;

        try {
            String[] parts = packed.split(":", 2);
            if (parts.length != 2) return "";
            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] encrypted = Base64.getDecoder().decode(parts[1]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return BuildConfig.APP_CLIENT_TOKEN;
        }
    }

    public static String getOwnerAppToken(Context context) {
        SharedPreferences securePreferences = context.getApplicationContext()
                .getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE);
        String packed = securePreferences.getString(OWNER_APP_TOKEN_KEY, "");
        if (packed == null || packed.isEmpty()) return "";

        try {
            String[] parts = packed.split(":", 2);
            if (parts.length != 2) return "";
            byte[] iv = Base64.getDecoder().decode(parts[0]);
            byte[] encrypted = Base64.getDecoder().decode(parts[1]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getSecretKey(), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception error) {
            android.util.Log.e("UNIS-CallPush", "Could not decrypt owner app credential", error);
            return "";
        }
    }

    public static boolean setOwnerAppToken(Context context, String token) {
        String value = token == null ? "" : token.trim();
        if (value.length() < 32 || value.length() > 512) return false;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getSecretKey());
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            String packed = Base64.getEncoder().encodeToString(cipher.getIV()) + ":" +
                    Base64.getEncoder().encodeToString(encrypted);
            context.getApplicationContext()
                    .getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(OWNER_APP_TOKEN_KEY, packed)
                    .apply();
            return true;
        } catch (Exception error) {
            android.util.Log.e("UNIS-CallPush", "Could not securely store owner app credential", error);
            return false;
        }
    }

    public static void clearOwnerAppToken(Context context) {
        context.getApplicationContext()
                .getSharedPreferences(SECURE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(OWNER_APP_TOKEN_KEY)
                .apply();
    }

    private static SecretKey getSecretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        Key existing = keyStore.getKey(KEY_ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;

        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    private static String firstNonEmpty(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value.trim();
        }
        return "";
    }
}