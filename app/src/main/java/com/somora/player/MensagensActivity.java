package com.somora.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

/** Mensagens e músicas entre usuários. Tudo some em 12 dias. */
public class MensagensActivity extends Activity {
    private static final int ESCOLHER = 21;
    private static final long LIMITE = 10L * 1024 * 1024;
    private SharedPreferences prefs;
    private Conta conta;
    private int acento;
    private String servidor, eu = "", validadeTxt = "12 dias";
    private long validade = 12L * 24 * 3600 * 1000;
    private LinearLayout lista;
    private EditText para, texto;
    private TextView status;
    private final ArrayList<JSONObject> msgs = new ArrayList<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        conta = new Conta(prefs);
        if (!conta.pronta()) { finish(); return; }
        acento = Tema.acento(prefs);
        servidor = getString(R.string.servidor);

        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        raiz.setBackgroundColor(Tema.FUNDO);

        LinearLayout topo = new LinearLayout(this);
        topo.setGravity(Gravity.CENTER_VERTICAL);
        topo.setPadding(d(20), d(22), d(12), d(6));
        TextView voltar = t("←", 24, Tema.TEXTO, true);
        voltar.setPadding(0, 0, d(16), 0);
        voltar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { finish(); } });
        topo.addView(voltar);
        topo.addView(t("Mensagens", 30, Tema.TEXTO, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView atualizar = t("Atualizar", 14, acento, true);
        atualizar.setPadding(d(12), d(10), d(12), d(10));
        atualizar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { carregar(); } });
        topo.addView(atualizar);
        raiz.addView(topo);

        status = t("Mensagens e músicas somem sozinhas em 12 dias.", 13, Tema.SUAVE, false);
        status.setPadding(d(20), 0, d(20), d(10));
        raiz.addView(status);

        ScrollView rolagem = new ScrollView(this);
        lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setPadding(d(16), 0, d(16), d(12));
        rolagem.addView(lista);
        raiz.addView(rolagem, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout envio = new LinearLayout(this);
        envio.setOrientation(LinearLayout.VERTICAL);
        envio.setBackgroundColor(Tema.PAINEL);
        envio.setPadding(d(14), d(12), d(14), d(12));
        para = campo("Para (nome de usuário)", false);
        envio.addView(para);
        LinearLayout linha = new LinearLayout(this);
        linha.setGravity(Gravity.CENTER_VERTICAL);
        texto = campo("Escreva uma mensagem", true);
        linha.addView(texto, new LinearLayout.LayoutParams(0, -2, 1));
        TextView musica = botaoRedondo("♪", false);
        musica.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { escolherMusica(); } });
        linha.addView(musica, margens(8));
        TextView enviar = botaoRedondo("➤", true);
        enviar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { enviarTexto(); } });
        linha.addView(enviar, margens(8));
        envio.addView(linha, new LinearLayout.LayoutParams(-1, -2));
        raiz.addView(envio);
        setContentView(raiz);
        carregar();
    }

    private void carregar() {
        new Thread() {
            @Override public void run() {
                try {
                    JSONObject r = Nuvem.pedir(servidor, "/caixa", new JSONObject().put("token", conta.token()));
                    final JSONArray a = r.getJSONArray("msgs");
                    final String nome = r.optString("eu");
                    final long val = r.optLong("validade", validade);
                    runOnUiThread(new Runnable() { @Override public void run() {
                        eu = nome; validade = val;
                        msgs.clear();
                        for (int i = 0; i < a.length(); i++) msgs.add(a.optJSONObject(i));
                        desenhar();
                    }});
                } catch (final Exception e) { falha(e); }
            }
        }.start();
    }

    private void falha(final Exception e) {
        runOnUiThread(new Runnable() { @Override public void run() {
            String m = e instanceof java.net.UnknownHostException ? "Sem internet" : String.valueOf(e.getMessage());
            if (m.contains("Entre novamente")) {
                conta.sair();
                startActivity(new Intent(MensagensActivity.this, LoginActivity.class));
                finishAffinity();
                return;
            }
            Toast.makeText(MensagensActivity.this, m, Toast.LENGTH_LONG).show();
        }});
    }

    private void desenhar() {
        lista.removeAllViews();
        if (msgs.isEmpty()) {
            TextView v = t("Nada por aqui ainda.\n\nEscreva o nome de um amigo, digite uma mensagem ou toque em ♪ para mandar uma música de até 10 MB.", 15, Tema.SUAVE, false);
            v.setPadding(d(4), d(24), d(4), 0);
            lista.addView(v);
            return;
        }
        for (final JSONObject m : msgs) {
            boolean minha = m.optString("de").equals(eu);
            LinearLayout cartao = new LinearLayout(this);
            cartao.setOrientation(LinearLayout.VERTICAL);
            cartao.setBackground(Tema.forma(this, minha ? Tema.PAINEL : Tema.LINHA, 16));
            cartao.setPadding(d(14), d(10), d(14), d(10));
            TextView quem = t(minha ? "Você → " + m.optString("para") : m.optString("de"), 12, acento, true);
            cartao.addView(quem);
            boolean temMusica = m.optBoolean("arquivo");
            if (temMusica) {
                cartao.addView(t("♪  " + m.optString("titulo"), 16, Tema.TEXTO, true));
                if (!minha) {
                    TextView baixar = t("Salvar no meu celular", 14, Tema.sobre(acento), true);
                    baixar.setGravity(Gravity.CENTER);
                    baixar.setBackground(Tema.forma(this, acento, 10));
                    baixar.setPadding(d(14), d(9), d(14), d(9));
                    baixar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { baixar(m.optString("id"), m.optString("titulo")); } });
                    cartao.addView(baixar, margens2(8));
                }
            } else cartao.addView(t(m.optString("texto"), 16, Tema.TEXTO, false));
            long resta = validade - (System.currentTimeMillis() - m.optLong("criada"));
            long dias = Math.max(0, resta / 86400000L);
            cartao.addView(t(dias >= 1 ? "some em " + dias + (dias == 1 ? " dia" : " dias") : "some hoje", 11, Tema.SUAVE, false));
            cartao.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { apagar(m.optString("id")); return true; } });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(minha ? d(40) : 0, 0, minha ? 0 : d(40), d(8));
            lista.addView(cartao, lp);
        }
    }

    private void apagar(final String id) {
        new AlertDialog.Builder(this).setTitle("Apagar esta mensagem?").setNegativeButton("Cancelar", null)
                .setPositiveButton("Apagar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int w) {
                        new Thread() { @Override public void run() {
                            try { Nuvem.pedir(servidor, "/apagar-msg", new JSONObject().put("token", conta.token()).put("id", id)); runOnUiThread(new Runnable() { @Override public void run() { carregar(); }}); }
                            catch (Exception e) { falha(e); }
                        }}.start();
                    }
                }).show();
    }

    private void enviarTexto() {
        final String p = para.getText().toString().trim().toLowerCase(), m = texto.getText().toString().trim();
        if (p.length() == 0) { aviso("Diga para quem é"); return; }
        if (m.length() == 0) return;
        texto.setText("");
        new Thread() { @Override public void run() {
            try {
                Nuvem.pedir(servidor, "/enviar", new JSONObject().put("token", conta.token()).put("para", p).put("texto", m));
                runOnUiThread(new Runnable() { @Override public void run() { carregar(); }});
            } catch (final Exception e) { runOnUiThread(new Runnable() { @Override public void run() { texto.setText(m); }}); falha(e); }
        }}.start();
    }

    private void escolherMusica() {
        if (para.getText().toString().trim().length() == 0) { aviso("Primeiro diga para quem vai a música"); return; }
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        startActivityForResult(i, ESCOLHER);
    }

    @Override protected void onActivityResult(int req, int res, Intent dados) {
        if (req != ESCOLHER || res != RESULT_OK || dados == null || dados.getData() == null) return;
        final Uri uri = dados.getData();
        final String p = para.getText().toString().trim().toLowerCase();
        String nome = "Música";
        long tam = -1;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME), s = c.getColumnIndex(OpenableColumns.SIZE);
                if (n >= 0) nome = c.getString(n);
                if (s >= 0) tam = c.getLong(s);
            }
        } catch (Exception e) { }
        if (tam <= 0 || tam > LIMITE) { aviso("A música precisa ter até 10 MB"); return; }
        final String titulo = nome.replaceAll("\\.[A-Za-z0-9]{2,4}$", "");
        final long tamanho = tam;
        aviso("Enviando...");
        new Thread() { @Override public void run() {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                Nuvem.enviarMusica(servidor, conta.token(), p, titulo, in, tamanho);
                runOnUiThread(new Runnable() { @Override public void run() { aviso("Música enviada"); carregar(); }});
            } catch (Exception e) { falha(e); }
        }}.start();
    }

    private void baixar(final String id, final String titulo) {
        aviso("Baixando...");
        new Thread() { @Override public void run() {
            Uri pendente = null;
            File arquivo = null;
            try {
                String nome = titulo.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
                if (nome.length() == 0) nome = "musica";
                if (nome.length() > 60) nome = nome.substring(0, 60);
                nome += "-" + System.currentTimeMillis() + ".mp3";
                ByteArrayOutputStream mem = new ByteArrayOutputStream();
                String tipo = Nuvem.baixarMusica(servidor, conta.token(), id, mem);
                String ext = tipo.contains("ogg") ? ".ogg" : tipo.contains("flac") ? ".flac" : tipo.contains("wav") ? ".wav" : tipo.contains("mp4") ? ".m4a" : ".mp3";
                nome = nome.substring(0, nome.length() - 4) + ext;
                OutputStream saida;
                if (Build.VERSION.SDK_INT >= 29) {
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.Audio.Media.DISPLAY_NAME, nome);
                    v.put(MediaStore.Audio.Media.MIME_TYPE, tipo);
                    v.put("relative_path", "Music/Somora");
                    pendente = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                    saida = getContentResolver().openOutputStream(pendente);
                } else {
                    File pasta = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Somora");
                    pasta.mkdirs();
                    arquivo = new File(pasta, nome);
                    saida = new FileOutputStream(arquivo);
                }
                try (OutputStream o = saida) { mem.writeTo(o); }
                if (arquivo != null) MediaScannerConnection.scanFile(MensagensActivity.this, new String[]{arquivo.getPath()}, null, null);
                runOnUiThread(new Runnable() { @Override public void run() { aviso("Salvo na sua biblioteca"); }});
            } catch (final Exception e) {
                if (pendente != null) getContentResolver().delete(pendente, null, null);
                if (arquivo != null) arquivo.delete();
                falha(e);
            }
        }}.start();
    }

    private void aviso(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
    private int d(int v) { return Tema.dp(this, v); }

    private TextView t(String s, int tam, int cor, boolean negrito) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(tam);
        v.setTextColor(cor);
        if (negrito) v.setTypeface(null, 1);
        return v;
    }

    private EditText campo(String dica, boolean longo) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(Tema.SUAVE);
        e.setTextColor(Tema.TEXTO);
        e.setTextSize(15);
        e.setSingleLine(!longo);
        e.setMaxLines(3);
        e.setInputType(longo ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        e.setBackground(Tema.forma(this, Tema.FUNDO, 12));
        e.setPadding(d(14), d(11), d(14), d(11));
        return e;
    }

    private TextView botaoRedondo(String s, boolean forte) {
        TextView v = t(s, 20, forte ? Tema.sobre(acento) : Tema.TEXTO, true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(Tema.forma(this, forte ? acento : Tema.LINHA, 24));
        return v;
    }

    private LinearLayout.LayoutParams margens(int l) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(d(48), d(48));
        p.setMargins(d(l), 0, 0, 0);
        return p;
    }

    private LinearLayout.LayoutParams margens2(int t) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.setMargins(0, d(t), 0, d(t));
        return p;
    }
}
