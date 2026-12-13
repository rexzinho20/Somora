package com.somora.player;

import java.security.SecureRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Convites sem servidor. É um sistema de confiança: como o código é aberto,
 * quem souber programar consegue gerar confirmações falsas.
 */
class Convite {
    private static final String LETRAS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    static String novoCodigo() {
        SecureRandom r = new SecureRandom();
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 6; i++) s.append(LETRAS.charAt(r.nextInt(LETRAS.length())));
        return s.toString();
    }

    /** O amigo gera isto e devolve para quem convidou. */
    static String confirmacao(String convidou, String amigo) { return amigo + assinar(convidou + ":" + amigo); }

    /** Devolve o código do amigo, ou null se a confirmação não vale. */
    static String conferir(String meu, String confirmacao) {
        if (confirmacao.length() != 12) return null;
        String amigo = confirmacao.substring(0, 6);
        return !amigo.equals(meu) && confirmacao(meu, amigo).equals(confirmacao) ? amigo : null;
    }

    private static String assinar(String texto) {
        try {
            Mac m = Mac.getInstance("HmacSHA1");
            m.init(new SecretKeySpec("somora-leite-condensado".getBytes("UTF-8"), "HmacSHA1"));
            byte[] h = m.doFinal(texto.getBytes("UTF-8"));
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < 6; i++) s.append(LETRAS.charAt(h[i] & 31));
            return s.toString();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }
}
