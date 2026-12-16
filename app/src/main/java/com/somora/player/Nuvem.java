package com.somora.player;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.json.JSONObject;

/** Conversa com o servidor de contas. Chamar fora da thread da tela. */
class Nuvem {
    /** A senha não sai do celular: só esta chave derivada dela (e do Gmail, que serve de sal). */
    static String chave(String email, String senha) throws Exception {
        String nome = email.trim().toLowerCase();
        byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(
                new PBEKeySpec(senha.toCharArray(), ("somora:" + nome).getBytes("UTF-8"), 100000, 256)).getEncoded();
        StringBuilder s = new StringBuilder();
        for (byte b : h) s.append(String.format("%02x", b & 255));
        return s.toString();
    }

    /** Lança IOException com a mensagem do servidor quando algo dá errado. */
    static JSONObject pedir(String servidor, String rota, JSONObject corpo) throws Exception {
        if (!servidor.startsWith("https://")) throw new IOException("Endereço do servidor inválido");
        HttpURLConnection c = (HttpURLConnection) new URL(servidor.replaceAll("/+$", "") + rota).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setDoOutput(true);
            c.setRequestProperty("content-type", "application/json");
            try (OutputStream out = c.getOutputStream()) { out.write(corpo.toString().getBytes("UTF-8")); }
            int status = c.getResponseCode();
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream()) {
                byte[] b = new byte[4096];
                int n;
                while (in != null && (n = in.read(b)) > 0 && body.size() < 10000) body.write(b, 0, n);
            }
            JSONObject r;
            try { r = new JSONObject(body.toString("UTF-8")); }
            catch (Exception e) { throw new IOException("O servidor respondeu com erro " + status); }
            if (status != 200) throw new IOException(r.optString("erro", "Erro " + status));
            return r;
        } finally { c.disconnect(); }
    }

    /** Envia um arquivo de áudio para outro usuário. */
    static void enviarMusica(String servidor, String token, String para, String titulo, InputStream dados, long tamanho) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(servidor.replaceAll("/+$", "") + "/musica").openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(tamanho);
            c.setRequestProperty("x-token", token);
            c.setRequestProperty("x-para", para);
            c.setRequestProperty("x-titulo", java.net.URLEncoder.encode(titulo, "UTF-8").replace("+", "%20"));
            try (OutputStream out = c.getOutputStream()) {
                byte[] b = new byte[16384];
                int n;
                while ((n = dados.read(b)) > 0) out.write(b, 0, n);
            }
            int status = c.getResponseCode();
            if (status != 200) {
                String m = "Erro " + status;
                try (InputStream in = c.getErrorStream()) {
                    ByteArrayOutputStream bo = new ByteArrayOutputStream();
                    byte[] b = new byte[2048];
                    int n;
                    while (in != null && (n = in.read(b)) > 0 && bo.size() < 4000) bo.write(b, 0, n);
                    m = new JSONObject(bo.toString("UTF-8")).optString("erro", m);
                } catch (Exception e) { }
                throw new IOException(m);
            }
        } finally { c.disconnect(); }
    }

    /** Baixa uma música recebida. Devolve o tipo do arquivo e grava em destino. */
    static String baixarMusica(String servidor, String token, String id, OutputStream destino) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(servidor.replaceAll("/+$", "") + "/baixar").openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(60000);
            c.setDoOutput(true);
            c.setRequestProperty("content-type", "application/json");
            try (OutputStream out = c.getOutputStream()) { out.write(new JSONObject().put("token", token).put("id", id).toString().getBytes("UTF-8")); }
            if (c.getResponseCode() != 200) throw new IOException("A música não está mais disponível");
            String tipo = c.getContentType() == null ? "audio/mpeg" : c.getContentType().split(";")[0].trim();
            long total = 0;
            try (InputStream in = c.getInputStream()) {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) {
                    if ((total += n) > 11L * 1024 * 1024) throw new IOException("Arquivo grande demais");
                    destino.write(b, 0, n);
                }
            }
            return tipo;
        } finally { c.disconnect(); }
    }
}
