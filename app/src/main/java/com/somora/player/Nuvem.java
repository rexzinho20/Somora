package com.somora.player;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import org.json.JSONObject;

/** Conversa com o servidor de contas. Chamar fora da thread da tela. */
class Nuvem {
    /** A senha não sai do celular: só esta chave derivada dela. */
    static String chave(String nome, String senha) throws Exception {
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
}
