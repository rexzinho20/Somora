package com.somora.player;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Troca de músicas entre dois aparelhos da mesma rede local. Java puro. */
class Protocolo {
    static final int MAX_MUSICAS = 10;
    static final long MAX_BYTES = 40L * 1024 * 1024;

    static class Item {
        String id, titulo, artista, autor, comentario;
        int estrelas;
    }

    interface Fonte {
        List<Item> itens();
        /** Só devolve algo para músicas que o dono escolheu oferecer. */
        InputStream abrir(String id) throws IOException;
        long tamanho(String id) throws IOException;
        void malha(Malha.Msg m);
    }

    static class Servidor {
        private final ServerSocket socket;
        private final ExecutorService pool = Executors.newFixedThreadPool(3);
        final int porta;

        Servidor(final String aparelho, final Fonte fonte) throws IOException {
            socket = new ServerSocket(0);
            porta = socket.getLocalPort();
            new Thread() {
                @Override public void run() {
                    while (!socket.isClosed()) {
                        try {
                            final Socket s = socket.accept();
                            pool.execute(new Runnable() { public void run() { atender(s, aparelho, fonte); } });
                        } catch (Exception e) { return; }
                    }
                }
            }.start();
        }

        void parar() {
            try { socket.close(); } catch (IOException ignored) {}
            pool.shutdownNow();
        }

        private void atender(Socket s, String aparelho, Fonte fonte) {
            try {
                InetAddress de = s.getInetAddress(); // recusa quem não é da rede local
                if (!(de.isSiteLocalAddress() || de.isLinkLocalAddress() || de.isLoopbackAddress())) return;
                s.setSoTimeout(15000);
                DataInputStream in = new DataInputStream(s.getInputStream());
                DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                String pedido = in.readUTF();
                if (pedido.equals("LISTA")) {
                    List<Item> itens = fonte.itens();
                    out.writeUTF(aparelho);
                    out.writeInt(Math.min(itens.size(), MAX_MUSICAS));
                    for (int i = 0; i < itens.size() && i < MAX_MUSICAS; i++) {
                        Item m = itens.get(i);
                        out.writeUTF(corta(m.id)); out.writeUTF(corta(m.titulo)); out.writeUTF(corta(m.artista));
                        out.writeUTF(corta(m.autor)); out.writeUTF(corta(m.comentario)); out.writeInt(m.estrelas);
                    }
                } else if (pedido.equals("MALHA")) {
                    int n = in.readInt();
                    for (int i = 0; i < n && i < Malha.MAXIMO; i++) fonte.malha(Malha.ler(in));
                    out.writeBoolean(true);
                } else if (pedido.equals("BAIXAR")) {
                    String id = in.readUTF();
                    long n = fonte.tamanho(id);
                    if (n <= 0 || n > MAX_BYTES) { out.writeLong(-1); }
                    else {
                        try (InputStream arquivo = fonte.abrir(id)) {
                            out.writeLong(n);
                            copiar(arquivo, out, n);
                        }
                    }
                }
                out.flush();
            } catch (Exception ignored) {
            } finally {
                try { s.close(); } catch (IOException ignored) {}
            }
        }
    }

    static class Resposta {
        String aparelho;
        final List<Item> itens = new ArrayList<>();
    }

    static Resposta listar(InetAddress host, int porta) throws IOException {
        try (Socket s = conectar(host, porta)) {
            enviar(s, "LISTA");
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            Resposta r = new Resposta();
            r.aparelho = in.readUTF();
            int n = in.readInt();
            if (n < 0 || n > MAX_MUSICAS) throw new IOException("lista inválida");
            for (int i = 0; i < n; i++) {
                Item m = new Item();
                m.id = in.readUTF(); m.titulo = in.readUTF(); m.artista = in.readUTF();
                m.autor = in.readUTF(); m.comentario = in.readUTF();
                m.estrelas = Math.max(0, Math.min(5, in.readInt()));
                r.itens.add(m);
            }
            return r;
        }
    }

    static void repassar(InetAddress host, int porta, List<Malha.Msg> msgs) throws IOException {
        try (Socket s = conectar(host, porta)) {
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeUTF("MALHA");
            out.writeInt(msgs.size());
            for (Malha.Msg m : msgs) Malha.escrever(out, m);
            out.flush();
            new DataInputStream(s.getInputStream()).readBoolean();
        }
    }

    static void baixar(InetAddress host, int porta, String id, OutputStream destino) throws IOException {
        try (Socket s = conectar(host, porta)) {
            enviar(s, "BAIXAR", id);
            DataInputStream in = new DataInputStream(s.getInputStream());
            long n = in.readLong();
            if (n <= 0 || n > MAX_BYTES) throw new IOException("música indisponível");
            copiar(in, destino, n);
        }
    }

    private static Socket conectar(InetAddress host, int porta) throws IOException {
        Socket s = new Socket();
        s.connect(new InetSocketAddress(host, porta), 5000);
        s.setSoTimeout(15000);
        return s;
    }

    private static void enviar(Socket s, String... partes) throws IOException {
        DataOutputStream out = new DataOutputStream(s.getOutputStream());
        for (String p : partes) out.writeUTF(p);
        out.flush();
    }

    private static void copiar(InputStream in, OutputStream out, long n) throws IOException {
        byte[] b = new byte[32768];
        while (n > 0) {
            int lido = in.read(b, 0, (int) Math.min(b.length, n));
            if (lido < 0) throw new EOFException("transferência interrompida");
            out.write(b, 0, lido);
            n -= lido;
        }
    }

    private static String corta(String s) { return s == null ? "" : s.length() > 300 ? s.substring(0, 300) : s; }
}
