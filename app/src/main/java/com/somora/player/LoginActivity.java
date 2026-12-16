package com.somora.player;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;

/** Tela de entrada. Sem conta não dá para usar o app. */
public class LoginActivity extends Activity {
    private boolean criar = true;
    private EditText nome, email, senha;
    private TextView titulo, trocar, botao, aviso;
    private SharedPreferences prefs;
    private int acento;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        acento = Tema.acento(prefs);
        ScrollView rolagem = new ScrollView(this);
        rolagem.setBackgroundColor(Tema.FUNDO);
        rolagem.setFillViewport(true);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        c.setPadding(Tema.dp(this, 28), Tema.dp(this, 40), Tema.dp(this, 28), Tema.dp(this, 28));
        rolagem.addView(c);

        TextView marca = texto("SOMORA", 14, acento, true);
        marca.setLetterSpacing(0.25f);
        c.addView(marca);
        titulo = texto("", 32, Tema.TEXTO, true);
        c.addView(titulo, margens(6, 0, 6));
        c.addView(texto("Entre com o seu Gmail. A conta é necessária para trocar mensagens e músicas com outras pessoas.", 15, Tema.SUAVE, false), margens(0, 0, 22));

        nome = campo("Nome de usuário", InputType.TYPE_CLASS_TEXT);
        email = campo("Seu Gmail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        senha = campo("Senha (mínimo 8 caracteres)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        c.addView(nome, margens(0, 0, 10));
        c.addView(email, margens(0, 0, 10));
        c.addView(senha, margens(0, 0, 16));

        botao = texto("", 16, Tema.sobre(acento), true);
        botao.setGravity(Gravity.CENTER);
        botao.setBackground(Tema.forma(this, acento, 14));
        botao.setPadding(0, Tema.dp(this, 16), 0, Tema.dp(this, 16));
        botao.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { enviar(); } });
        c.addView(botao, margens(0, 0, 8));

        trocar = texto("", 15, acento, true);
        trocar.setGravity(Gravity.CENTER);
        trocar.setPadding(0, Tema.dp(this, 14), 0, Tema.dp(this, 14));
        trocar.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { criar = !criar; pintar(); } });
        c.addView(trocar);

        aviso = texto("O Gmail não é confirmado por e-mail: usamos só para identificar a sua conta e guardamos apenas um resumo dele, nunca o endereço. A senha não sai do celular. Mensagens e músicas enviadas somem sozinhas em 12 dias.", 12, Tema.SUAVE, false);
        c.addView(aviso, margens(10, 0, 0));
        pintar();
        setContentView(rolagem);
    }

    private void pintar() {
        titulo.setText(criar ? "Crie sua conta" : "Bem-vindo de volta");
        botao.setText(criar ? "Criar conta" : "Entrar");
        trocar.setText(criar ? "Já tenho conta" : "Quero criar uma conta");
        nome.setVisibility(criar ? View.VISIBLE : View.GONE);
    }

    private void enviar() {
        final String n = nome.getText().toString().trim().toLowerCase(), e = email.getText().toString().trim().toLowerCase(), s = senha.getText().toString();
        if (criar && !n.matches("[a-z0-9_.]{3,20}")) { aviso("Nome de 3 a 20 letras, números, ponto ou _"); return; }
        if (!e.matches("[a-z0-9.+]{3,60}@(gmail|googlemail)\\.com")) { aviso("Use um endereço do Gmail"); return; }
        if (s.length() < 8) { aviso("A senha precisa ter 8 ou mais caracteres"); return; }
        botao.setEnabled(false);
        botao.setText("Conectando...");
        final String rota = criar ? "/criar" : "/entrar";
        new Thread() {
            @Override public void run() {
                String erro = null;
                JSONObject r = null;
                try {
                    JSONObject corpo = new JSONObject().put("email", e).put("chave", Nuvem.chave(e, s));
                    if (criar) corpo.put("nome", n);
                    r = Nuvem.pedir(getString(R.string.servidor), rota, corpo);
                } catch (java.net.UnknownHostException x) { erro = "Sem internet ou servidor fora do ar";
                } catch (Exception x) { erro = x.getMessage(); }
                final JSONObject ok = r;
                final String problema = erro;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        botao.setEnabled(true);
                        pintar();
                        if (ok == null) { aviso(problema != null ? problema : "Não foi possível conectar"); return; }
                        new Conta(prefs).entrouNaNuvem(ok.optString("nome"), ok.optString("token"));
                        startActivity(new Intent(LoginActivity.this, MainActivity.class));
                        finish();
                    }
                });
            }
        }.start();
    }

    private void aviso(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    @Override public void onBackPressed() { finishAffinity(); }

    private TextView texto(String s, int tam, int cor, boolean negrito) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(tam);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(null, 1);
        return t;
    }

    private EditText campo(String dica, int tipo) {
        EditText e = new EditText(this);
        e.setHint(dica);
        e.setHintTextColor(Tema.SUAVE);
        e.setTextColor(Tema.TEXTO);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setInputType(tipo);
        e.setBackground(Tema.forma(this, Tema.PAINEL, 12));
        e.setPadding(Tema.dp(this, 16), Tema.dp(this, 14), Tema.dp(this, 16), Tema.dp(this, 14));
        return e;
    }

    private LinearLayout.LayoutParams margens(int t, int l, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(Tema.dp(this, l), Tema.dp(this, t), 0, Tema.dp(this, b));
        return p;
    }
}
