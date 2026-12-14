package com.somora.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.*;
import android.widget.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Vídeos do TikTok que a pessoa guardou, tocados no player oficial. */
public class VideosActivity extends Activity {
    private static final int MAXIMO = 30;
    private static final Pattern LINK = Pattern.compile("https://[^\\s]*tiktok\\.com/[^\\s]+");
    private static final Pattern ID = Pattern.compile("/(?:video|photo|player/v1)/(\\d{5,25})");
    private SharedPreferences prefs;
    private final ArrayList<String> videos = new ArrayList<>();
    private int current;
    private WebView web;
    private TextView status;
    private EditText link;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        for (String s : prefs.getString("videos", "").split(",")) if (s.matches("\\d+")) videos.add(s);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        box.setPadding(24, 16, 24, 16);
        button(box, "▶  YouTube Shorts", new View.OnClickListener() {
            @Override public void onClick(View v) { startActivity(new Intent(VideosActivity.this, YouTubeActivity.class)); }
        });
        link = new EditText(this);
        link.setHint("Cole um link do TikTok");
        link.setSingleLine(true);
        box.addView(link);
        button(box, "Adicionar vídeo", new View.OnClickListener() {
            @Override public void onClick(View v) { add(link.getText().toString()); }
        });
        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        box.addView(status);
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) { return true; } // não sai do player
        });
        web.setWebChromeClient(new WebChromeClient());
        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        String[] labels = {"Anterior", "Remover", "Próximo"};
        for (int i = 0; i < 3; i++) {
            final int action = i;
            Button btn = new Button(this);
            btn.setText(labels[i]);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { control(action); }
            });
            bar.addView(btn, new LinearLayout.LayoutParams(0, -2, 1));
        }
        box.addView(bar);
        setContentView(box);
        receive(getIntent());
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); receive(i); }

    private void receive(Intent i) {
        String shared = i == null ? null : i.getStringExtra(Intent.EXTRA_TEXT);
        if (shared != null) { i.removeExtra(Intent.EXTRA_TEXT); add(shared); }
    }

    private void button(LinearLayout box, String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(click);
        box.addView(b);
    }

    private void add(String text) {
        Matcher m = LINK.matcher(text);
        if (!m.find() || !trusted(m.group())) { toast("Isso não é um link do TikTok"); return; }
        final String url = m.group();
        status.setText("Abrindo o link...");
        new Thread() {
            @Override public void run() {
                final String id = findId(url);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (id == null) { status.setText("Não encontrei o vídeo nesse link."); return; }
                        videos.remove(id);
                        videos.add(0, id);
                        while (videos.size() > MAXIMO) videos.remove(videos.size() - 1);
                        current = 0;
                        link.setText("");
                        save();
                        show();
                    }
                });
            }
        }.start();
    }

    private static boolean trusted(String url) {
        Uri u = Uri.parse(url);
        String h = u.getHost();
        return "https".equals(u.getScheme()) && h != null && (h.equals("tiktok.com") || h.endsWith(".tiktok.com"));
    }

    /** Links curtos redirecionam para o endereço que contém o número do vídeo. */
    private static String findId(String url) {
        try {
            for (int hop = 0; hop < 5; hop++) {
                Matcher m = ID.matcher(url);
                if (m.find()) return m.group(1);
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(10000);
                c.setReadTimeout(10000);
                String next = c.getHeaderField("Location");
                c.disconnect();
                if (next == null) return null;
                url = new URL(new URL(url), next).toString();
                if (!trusted(url)) return null;
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void control(int action) {
        if (videos.isEmpty()) return;
        if (action == 1) videos.remove(current);
        else if (action == 0) current = Math.max(current - 1, 0);
        else if (current == videos.size() - 1) { toast("Você viu todos os seus vídeos"); return; } // a lista tem fim
        else current++;
        current = Math.max(0, Math.min(current, videos.size() - 1));
        save();
        show();
    }

    private void save() { prefs.edit().putString("videos", android.text.TextUtils.join(",", videos)).apply(); }

    private void show() {
        if (videos.isEmpty()) {
            web.loadUrl("about:blank");
            status.setText("No TikTok, toque em Compartilhar e escolha Somora, ou cole o link aqui.");
            return;
        }
        status.setText("Vídeo " + (current + 1) + " de " + videos.size());
        web.loadUrl("https://www.tiktok.com/player/v1/" + videos.get(current) + "?rel=0&description=1&music_info=1");
    }

    @Override protected void onResume() { super.onResume(); web.onResume(); show(); }
    @Override protected void onPause() { web.loadUrl("about:blank"); web.onPause(); super.onPause(); }
    @Override protected void onDestroy() { web.destroy(); super.onDestroy(); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
