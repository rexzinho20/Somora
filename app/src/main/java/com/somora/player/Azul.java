package com.somora.player;

import android.bluetooth.*;
import java.io.*;
import java.util.*;

/** Leva as mensagens da malha entre celulares pareados por Bluetooth. */
class Azul {
    private static final UUID SERVICO = UUID.fromString("6f0c2a52-9d1e-4c7b-9a35-50f0a0c0de01");

    interface Chegada { void chegou(Malha.Msg m); }

    private final Malha malha;
    private final Chegada chegada;
    private final Map<String, Set<String>> enviadas = new HashMap<>();
    private BluetoothServerSocket escuta;
    private volatile boolean ligado;

    Azul(Malha m, Chegada c) { malha = m; chegada = c; }

    boolean ligar() {
        final BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (ligado) return true;
        if (a == null || !a.isEnabled()) return false;
        try { escuta = a.listenUsingRfcommWithServiceRecord("Somora", SERVICO); }
        catch (Exception e) { return false; }
        ligado = true;
        final BluetoothServerSocket minha = escuta;
        new Thread() {
            @Override public void run() {
                while (ligado) {
                    try (BluetoothSocket s = minha.accept()) {
                        DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                        int n = in.readInt();
                        for (int i = 0; i < n && i < Malha.MAXIMO; i++) chegada.chegou(Malha.ler(in));
                        s.getOutputStream().write(1);
                    } catch (Exception e) {
                        if (!ligado) return;
                        try { Thread.sleep(1000); } catch (InterruptedException x) { return; }
                    }
                }
            }
        }.start();
        new Thread() {
            @Override public void run() {
                while (ligado) {
                    try {
                        for (BluetoothDevice d : a.getBondedDevices()) enviar(d);
                        Thread.sleep(15000);
                    } catch (Exception e) { return; }
                }
            }
        }.start();
        return true;
    }

    private void enviar(BluetoothDevice d) {
        Set<String> ja = enviadas.get(d.getAddress());
        if (ja == null) enviadas.put(d.getAddress(), ja = new HashSet<>());
        List<Malha.Msg> novas = new ArrayList<>();
        for (Malha.Msg m : malha.paraRepassar()) if (!ja.contains(m.id)) novas.add(m);
        if (novas.isEmpty() || !ligado) return;
        try (BluetoothSocket s = d.createRfcommSocketToServiceRecord(SERVICO)) {
            s.connect();
            DataOutputStream out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
            out.writeInt(novas.size());
            for (Malha.Msg m : novas) Malha.escrever(out, m);
            out.flush();
            if (s.getInputStream().read() == 1) for (Malha.Msg m : novas) ja.add(m.id);
        } catch (Exception ignored) {} // fora de alcance ou sem o Somora: tenta depois
    }

    void desligar() {
        ligado = false;
        try { if (escuta != null) escuta.close(); } catch (IOException ignored) {}
    }
}
