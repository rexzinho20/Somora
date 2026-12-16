package com.somora.player;

import android.content.SharedPreferences;
import android.util.Base64;
import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Conta guardada só neste aparelho. A senha nunca é salva, apenas o resumo (hash) dela. */
class Conta {
    private final SharedPreferences p;
    Conta(SharedPreferences p) { this.p = p; }

    boolean existe() { return p.contains("conta_hash"); }
    /** Para usar o app agora é obrigatório ter entrado com uma conta do servidor. */
    boolean pronta() { return p.getBoolean("conta_logado", false) && !token().isEmpty(); }
    boolean logado() { return p.getBoolean("conta_logado", false) && (existe() || p.contains("conta_token")); }
    String token() { return p.getString("conta_token", ""); }
    void entrouNaNuvem(String nome, String token) {
        p.edit().putString("conta_nome", nome).putString("conta_token", token).putBoolean("conta_logado", true).apply();
    }
    String nome() { return p.getString("conta_nome", ""); }
    void sair() { p.edit().putBoolean("conta_logado", false).remove("conta_token").apply(); }

    boolean criar(String nome, String senha) {
        byte[] sal = new byte[16];
        new SecureRandom().nextBytes(sal);
        String h = hash(senha, sal);
        if (h == null) return false;
        p.edit().putString("conta_nome", nome).putString("conta_sal", Base64.encodeToString(sal, Base64.NO_WRAP))
                .putString("conta_hash", h).putBoolean("conta_logado", true).apply();
        return true;
    }

    boolean entrar(String nome, String senha) {
        byte[] sal = Base64.decode(p.getString("conta_sal", ""), Base64.NO_WRAP);
        boolean ok = nome.equals(nome()) && p.getString("conta_hash", "").equals(hash(senha, sal));
        if (ok) p.edit().putBoolean("conta_logado", true).apply();
        return ok;
    }

    private static String hash(String senha, byte[] sal) {
        try {
            byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
                    .generateSecret(new PBEKeySpec(senha.toCharArray(), sal, 20000, 160)).getEncoded();
            return Base64.encodeToString(h, Base64.NO_WRAP);
        } catch (Exception e) { return null; }
    }
}
