package com.unis.assistant;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public class UnisWakePopupView {
    private static final String TAG = "UNIS-Overlay";
    private final Context context;
    private final WindowManager windowManager;
    private WebView webView;
    private boolean showing = false;

    public UnisWakePopupView(Context context) {
        this.context = context.getApplicationContext();
        this.windowManager = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
    }

    public void show() {
        if (windowManager == null || context == null) {
            return;
        }

        if (!Settings.canDrawOverlays(context)) {
            Log.i(TAG, "overlay permission unavailable");
            return;
        }

        if (showing || webView != null) {
            hide();
        }

        webView = new WebView(context);
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setLayerType(View.LAYER_TYPE_SOFTWARE, null);
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.setWebViewClient(new WebViewClient());
        webView.loadUrl("file:///android_asset/unis_wake_popup.html");

        WindowManager.LayoutParams params;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
        } else {
            params = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
        }

        params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        params.y = 180;

        try {
            windowManager.addView(webView, params);
            showing = true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Wake overlay addView failed; skipping popup", e);
            destroyWebView();
            showing = false;
        }
    }

    public void hide() {
        if (!showing && webView == null) {
            return;
        }

        WebView viewToRemove = webView;
        webView = null;
        showing = false;

        if (viewToRemove == null || windowManager == null) {
            return;
        }

        try {
            if (viewToRemove.getParent() != null) {
                windowManager.removeViewImmediate(viewToRemove);
            }
        } catch (RuntimeException ignored) {
            // Ignore stale removal attempts during service teardown.
        }

        destroyWebView(viewToRemove);
    }

    public boolean isShowing() {
        return showing;
    }

    private void destroyWebView() {
        destroyWebView(webView);
        webView = null;
        showing = false;
    }

    private void destroyWebView(WebView view) {
        if (view == null) {
            return;
        }
        try {
            view.stopLoading();
            view.onPause();
            view.loadUrl("about:blank");
            view.setWebViewClient(null);
        } catch (Exception ignored) {
        }
        try {
            view.destroy();
        } catch (Exception ignored) {
        }
    }
}
