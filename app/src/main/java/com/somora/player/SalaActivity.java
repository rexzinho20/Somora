package com.somora.player;

import android.app.Activity;
import android.content.*;
import android.graphics.Color;
import android.os.*;
import android.text.InputFilter;
import android.view.View;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;

/** Sala de chat privada pela internet. Só entra quem tem o código. */
public class SalaActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout box;
    private EditText server, room, input;
    private TextView messages;
    private String url, code;
    private boolean visible;
    private int session;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!visible || code == null) return;
            call("/ler", null);
            handler.postDelayed(this, 4000);
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        box.setPadding(32, 24, 32, 24);
        setContentView(box);
        showEntry();
    }

    @Override protected void onResume() { super.onResume(); visible = true; handler.removeCallbacks(poll); handler.post(poll); }
    @Override protected void onPause() { super.onPause(); visible = false; handler.removeCallbacks(poll); }

    private EditText field(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setSingleLine(true);
        box.addView(e);
        return e;
    }

    private void button(String label, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(click);
        box.addView(b);
    }

    private void label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setPadding(0, 8, 0, 8);
        box.addView(t);
    }

    private void showEntry() {
        session++;
        code = null;
        box.removeAllViews();
        label("Sala privada. Envie o código só para quem você conhece. Não mande senhas nem dados pessoais.");
        server = field("https://seu-servidor.onrender.com", prefs.getString("chat_servidor", ""));
        room = field("Código da sala (10 letras ou números)", prefs.getString("chat_sala", ""));
        button("Criar código novo", new View.OnClickListener() {
            @Override public void onClick(View v) { room.setText(Convite.novoCodigo() + Convite.novoCodigo().substring(0, 4)); }
        });
        button("Entrar na sala", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String u = server.getText().toString().trim();
                String c = room.getText().toString().trim().toUpperCase(java.util.Locale.US);
                if (!u.startsWith("https://") || !c.matches("[A-Z0-9]{10}")) { toast("Confira o endereço e o código"); return; }
                url = u;
                prefs.edit().putString("chat_servidor", u).putString("chat_sala", c).apply();
                showRoom(c);
            }
        });
    }

    private void showRoom(String c) {
        code = c;
        box.removeAllViews();
        label("Sala " + c);
        button("Convidar", new View.OnClickListener() {
            @Override public void onClick(View v) {
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "Entre na minha sala do Somora.\nServidor: " + url + "\nCódigo: " + code), "Convidar"));
            }
        });
        ScrollView scroll = new ScrollView(this);
        messages = new TextView(this);
        messages.setTextColor(Color.WHITE);
        messages.setTextSize(15);
        messages.setText("Conectando... o servidor gratuito pode demorar cerca de um minuto para acordar.");
        scroll.addView(messages);
        box.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        input = field("Mensagem", "");
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(300)});
        button("Enviar", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String t = input.getText().toString().trim();
                if (!t.isEmpty()) call("/enviar", t);
            }
        });
        button("Sair da sala", new View.OnClickListener() {
            @Override public void onClick(View v) { showEntry(); }
        });
        handler.removeCallbacks(poll);
        handler.post(poll);
    }

    private void call(final String route, final String text) {
        final int now = session;
        final String u = url, c = code, name = new Conta(prefs).nome();
        new Thread() {
            @Override public void run() {
                JSONObject answer = null;
                String error = null;
                try {
                    JSONObject body = new JSONObject().put("sala", c);
                    if (text != null) body.put("nome", name).put("texto", text);
                    answer = Nuvem.pedir(u, route, body);
                } catch (Exception e) { error = e.getMessage(); }
                final JSONObject ok = answer;
                final String problem = error;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (now != session) return;
                        if (ok == null) { if (text != null) toast("Não enviou: " + problem); return; }
                        JSONArray a = ok.optJSONArray("msgs");
                        StringBuilder s = new StringBuilder();
                        for (int i = 0; a != null && i < a.length(); i++) {
                            JSONObject m = a.optJSONObject(i);
                            if (m != null) s.append(m.optString("nome")).append(": ").append(m.optString("texto")).append("\n\n");
                        }
                        messages.setText(s.length() == 0 ? "Nenhuma mensagem ainda." : s.toString());
                        if (text != null && input.getText().toString().trim().equals(text)) input.setText("");
                    }
                });
            }
        }.start();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
