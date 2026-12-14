package com.somora.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.webkit.*;
import android.widget.FrameLayout;

/** O site do YouTube como ele é (com anúncios e regras dele), dentro do app. */
public class YouTubeActivity extends Activity {
    private static final long PAUSA = 20 * 60000L;
    private WebView web;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable lembrete = new Runnable() {
        @Override public void run() {
            new AlertDialog.Builder(YouTubeActivity.this).setTitle("Já se passaram 20 minutos")
                    .setMessage("Que tal uma pausa?").setPositiveButton("Continuar", null)
                    .setNegativeButton("Sair dos vídeos", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) { finish(); }
                    }).show();
            handler.postDelayed(this, PAUSA);
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout box = new FrameLayout(this);
        box.setBackgroundColor(Color.BLACK);
        box.setFitsSystemWindows(true);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                Uri u = Uri.parse(url);
                String h = u.getHost();
                // só navega dentro do YouTube e da tela de consentimento do Google
                return !("https".equals(u.getScheme()) && h != null && (h.equals("youtube.com") || h.endsWith(".youtube.com")
                        || h.equals("youtu.be") || h.equals("consent.google.com")));
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        box.addView(web);
        setContentView(box);
        web.loadUrl("https://m.youtube.com/shorts");
    }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); handler.postDelayed(lembrete, PAUSA); }
    @Override protected void onPause() { handler.removeCallbacks(lembrete); web.onPause(); super.onPause(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
}
