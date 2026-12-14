package com.somora.player;

import java.io.*;
import java.security.SecureRandom;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.*;

/** Mensagens que pulam de celular em celular e esperam até achar caminho. Java puro. */
class Malha {
    static final int PULOS = 8, MAXIMO = 60;
    static final long VALIDADE = 30 * 60000L;

    static class Msg {
        String id, autor, corpo;
        int pulos;
        long chegada;
    }

    private final LinkedHashMap<String, Msg> guardadas = new LinkedHashMap<>();
    private final LinkedHashSet<String> vistas = new LinkedHashSet<>();

    synchronized Msg criar(String autor, String corpo) {
        Msg m = new Msg();
        m.id = UUID.randomUUID().toString();
        m.autor = autor;
        m.corpo = corpo;
        m.pulos = PULOS;
        guardar(m);
        return m;
    }

    /** Devolve true se a mensagem é nova. */
    synchronized boolean receber(Msg m) {
        if (vistas.contains(m.id) || m.corpo.length() > 1000 || m.autor.length() > 40 || m.id.length() > 40) return false;
        m.pulos = Math.min(m.pulos, PULOS) - 1;
        guardar(m);
        return true;
    }

    private void guardar(Msg m) {
        m.chegada = System.currentTimeMillis();
        vistas.add(m.id);
        if (vistas.size() > 1000) vistas.remove(vistas.iterator().next());
        guardadas.put(m.id, m);
        if (guardadas.size() > MAXIMO) guardadas.remove(guardadas.keySet().iterator().next());
    }

    /** O que ainda pode ser repassado. */
    synchronized List<Msg> paraRepassar() {
        List<Msg> out = new ArrayList<>();
        for (Iterator<Msg> it = guardadas.values().iterator(); it.hasNext();) {
            Msg m = it.next();
            if (System.currentTimeMillis() - m.chegada > VALIDADE) it.remove();
            else if (m.pulos > 0) out.add(m);
        }
        return out;
    }

    static void escrever(DataOutputStream o, Msg m) throws IOException {
        o.writeUTF(m.id); o.writeUTF(m.autor); o.writeUTF(m.corpo); o.writeInt(m.pulos);
    }

    static Msg ler(DataInputStream i) throws IOException {
        Msg m = new Msg();
        m.id = i.readUTF(); m.autor = i.readUTF(); m.corpo = i.readUTF(); m.pulos = i.readInt();
        return m;
    }

    // Com senha de grupo, quem só repassa não consegue ler.
    static SecretKeySpec chave(String senha) throws Exception {
        return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(
                new PBEKeySpec(senha.toCharArray(), "somora-malha".getBytes("UTF-8"), 50000, 128)).getEncoded(), "AES");
    }

    static String cifrar(SecretKeySpec k, String texto) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(128, iv));
        StringBuilder s = new StringBuilder("*");
        for (byte b : iv) s.append(String.format("%02x", b & 255));
        for (byte b : c.doFinal(texto.getBytes("UTF-8"))) s.append(String.format("%02x", b & 255));
        return s.toString();
    }

    /** Devolve null se a senha do grupo for outra. */
    static String decifrar(SecretKeySpec k, String s) {
        try {
            byte[] d = new byte[(s.length() - 1) / 2];
            for (int i = 0; i < d.length; i++) d[i] = (byte) Integer.parseInt(s.substring(1 + i * 2, 3 + i * 2), 16);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, d, 0, 12));
            return new String(c.doFinal(d, 12, d.length - 12), "UTF-8");
        } catch (Exception e) { return null; }
    }
}
