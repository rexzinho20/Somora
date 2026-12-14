package com.somora.player;

import java.io.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.zip.Deflater;
import java.util.zip.Inflater;
import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.*;

/** Mensagens que pulam de celular em celular e esperam até achar caminho. Java puro. */
class Malha {
    static final int PULOS = 8, MAXIMO = 60;
    static final long VALIDADE = 30 * 60000L;

    static final int LETRAS = 250;

    static class Msg {
        long id;
        String autor;
        byte[] corpo;
        int pulos;
        long chegada;
    }

    private final LinkedHashMap<Long, Msg> guardadas = new LinkedHashMap<>();
    private final LinkedHashSet<Long> vistas = new LinkedHashSet<>();

    synchronized Msg criar(String autor, byte[] corpo) {
        Msg m = new Msg();
        m.id = new SecureRandom().nextLong();
        m.autor = autor;
        m.corpo = corpo;
        m.pulos = PULOS;
        guardar(m);
        return m;
    }

    /** Devolve true se a mensagem é nova. */
    synchronized boolean receber(Msg m) {
        if (vistas.contains(m.id) || m.corpo.length > 1000 || m.autor.length() > 40) return false;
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
        o.writeLong(m.id); o.writeByte(m.pulos); o.writeUTF(m.autor); o.writeShort(m.corpo.length); o.write(m.corpo);
    }

    static Msg ler(DataInputStream i) throws IOException {
        Msg m = new Msg();
        m.id = i.readLong(); m.pulos = i.readByte(); m.autor = i.readUTF();
        int n = i.readUnsignedShort();
        if (n > 1000) throw new IOException("mensagem grande demais");
        m.corpo = new byte[n];
        i.readFully(m.corpo);
        return m;
    }

    // ---------- Compressão: DEFLATE com um dicionário de português ----------

    private static final int COMPRIMIDO = 1, CIFRADO = 2;
    // As expressões mais comuns ficam no fim, onde custam menos para citar. Mudar isto quebra a compatibilidade.
    private static final byte[] DICIONARIO = utf8(
            " amanhã depois agora hoje ontem noite semana escola trabalho casa rua praça shopping música playlist Somora "
            + "celular mensagem internet bluetooth wifi chegando saindo esperando ouvindo mandando quando onde porque como "
            + "quem qual quanto muito pouco também ainda já aqui ali lá tudo nada alguém ninguém pessoal galera amigo "
            + "quero quer vamos vai vou estou está estamos estão tem tenho pode posso sabe sei fazer falar ver ir vir "
            + "valeu obrigado obrigada por favor desculpa beleza blz kkkkk haha sim não nao talvez então mas com sem para pra "
            + "você vocês voce vc meu minha seu sua esse essa isso este que de do da no na em um uma os as e o a "
            + "Bom dia Boa tarde Boa noite Oi, tudo bem? Tô aqui, cadê você? Me avisa quando chegar. ");

    private static byte[] utf8(String s) {
        try { return s.getBytes("UTF-8"); } catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    private static byte[] comprimir(byte[] dados) {
        Deflater d = new Deflater(Deflater.BEST_COMPRESSION, true);
        d.setDictionary(DICIONARIO);
        d.setInput(dados);
        d.finish();
        byte[] saida = new byte[2000];
        int n = d.deflate(saida);
        d.end();
        return Arrays.copyOf(saida, n);
    }

    private static byte[] descomprimir(byte[] dados) throws Exception {
        Inflater i = new Inflater(true);
        try {
            i.setDictionary(DICIONARIO);
            i.setInput(Arrays.copyOf(dados, dados.length + 1)); // byte extra exigido sem cabeçalho
            byte[] saida = new byte[1000];
            int n = i.inflate(saida);
            if (!i.finished()) throw new IOException("mensagem inválida");
            return Arrays.copyOf(saida, n);
        } finally { i.end(); }
    }

    /** Texto para bytes: comprime se valer a pena e cifra se houver senha. */
    static byte[] empacotar(String texto, SecretKeySpec k) throws Exception {
        if (texto.length() > LETRAS) throw new IOException("mensagem grande demais");
        byte[] dados = utf8(texto), menor = comprimir(dados);
        int marca = 0;
        if (menor.length < dados.length) { dados = menor; marca = COMPRIMIDO; }
        if (k != null) { dados = cifrar(k, dados); marca |= CIFRADO; }
        byte[] saida = new byte[dados.length + 1];
        saida[0] = (byte) marca;
        System.arraycopy(dados, 0, saida, 1, dados.length);
        return saida;
    }

    /** Devolve null se a senha do grupo for outra ou os dados estiverem estragados. */
    static String abrir(byte[] corpo, SecretKeySpec k) {
        try {
            byte[] dados = Arrays.copyOfRange(corpo, 1, corpo.length);
            if ((corpo[0] & CIFRADO) != 0) {
                if (k == null) return null;
                Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
                c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, dados, 0, 12));
                dados = c.doFinal(dados, 12, dados.length - 12);
            }
            if ((corpo[0] & COMPRIMIDO) != 0) dados = descomprimir(dados);
            return new String(dados, "UTF-8");
        } catch (Exception e) { return null; }
    }

    // Com senha de grupo, quem só repassa não consegue ler.
    static SecretKeySpec chave(String senha) throws Exception {
        return new SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(
                new PBEKeySpec(senha.toCharArray(), "somora-malha".getBytes("UTF-8"), 50000, 128)).getEncoded(), "AES");
    }

    private static byte[] cifrar(SecretKeySpec k, byte[] dados) throws Exception {
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(128, iv));
        byte[] fechado = c.doFinal(dados), saida = Arrays.copyOf(iv, 12 + fechado.length);
        System.arraycopy(fechado, 0, saida, 12, fechado.length);
        return saida;
    }
}
