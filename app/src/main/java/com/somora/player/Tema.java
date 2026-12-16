package com.somora.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

/** Cores e formas do app. Visual escuro e quente, plano, com um acento só. */
class Tema {
    static final int FUNDO = Color.rgb(17, 15, 13), PAINEL = Color.rgb(32, 29, 25), LINHA = Color.rgb(52, 47, 41);
    static final int TEXTO = Color.rgb(245, 240, 232), SUAVE = Color.rgb(165, 156, 144);
    static final int[] ACENTOS = {Color.rgb(255, 184, 28), Color.rgb(255, 107, 87), Color.rgb(94, 214, 143), Color.rgb(92, 169, 255), Color.rgb(190, 140, 255)};
    static final String[] NOMES = {"Âmbar", "Coral", "Menta", "Céu", "Lavanda"};

    static int acento(SharedPreferences p) {
        if (p.getBoolean("conta_logado", false) && p.getLong("vip_ate", 0) > System.currentTimeMillis()) return Color.rgb(212, 160, 23);
        int i = p.getInt("tema", 0);
        return ACENTOS[i >= 0 && i < ACENTOS.length ? i : 0];
    }

    /** Cor do texto que fica legível em cima do acento. */
    static int sobre(int cor) {
        double l = 0.299 * Color.red(cor) + 0.587 * Color.green(cor) + 0.114 * Color.blue(cor);
        return l > 140 ? Color.rgb(24, 20, 14) : Color.WHITE;
    }

    static int dp(Context c, int v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable forma(Context c, int cor, int raio) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(cor);
        d.setCornerRadius(dp(c, raio));
        return d;
    }
}
