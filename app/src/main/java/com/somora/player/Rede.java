package com.somora.player;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import java.net.InetAddress;
import java.util.*;

/** Encontra outros Somora na mesma rede, sem servidor central. */
class Rede {
    private static final String TIPO = "_somora._tcp.";

    static class Remota {
        InetAddress host;
        int porta;
        Protocolo.Item item;
    }

    interface Ouvinte { void mudou(); }

    final List<Remota> musicas = new ArrayList<>();
    /** Celulares encontrados, mesmo os que não oferecem músicas. */
    private final Map<String, Remota> pares = new HashMap<>();
    private final NsdManager nsd;
    private final WifiManager.MulticastLock lock;
    private final String aparelho = UUID.randomUUID().toString().substring(0, 8);
    private final Handler tela = new Handler(Looper.getMainLooper());
    private final LinkedList<NsdServiceInfo> fila = new LinkedList<>();
    private final Ouvinte ouvinte;
    private Protocolo.Servidor servidor;
    private NsdManager.RegistrationListener registro;
    private NsdManager.DiscoveryListener busca;
    private boolean resolvendo, ativa;

    Rede(Context c, Ouvinte o) {
        nsd = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
        lock = ((WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).createMulticastLock("somora");
        lock.setReferenceCounted(false);
        ouvinte = o;
    }

    boolean ativa() { return ativa; }

    void ligar(Protocolo.Fonte fonte) throws Exception {
        if (ativa) return;
        servidor = new Protocolo.Servidor(aparelho, fonte);
        ativa = true;
        lock.acquire();
        NsdServiceInfo info = new NsdServiceInfo();
        info.setServiceName("Somora-" + aparelho);
        info.setServiceType(TIPO);
        info.setPort(servidor.porta);
        registro = new NsdManager.RegistrationListener() {
            public void onServiceRegistered(NsdServiceInfo i) {}
            public void onRegistrationFailed(NsdServiceInfo i, int e) {}
            public void onServiceUnregistered(NsdServiceInfo i) {}
            public void onUnregistrationFailed(NsdServiceInfo i, int e) {}
        };
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registro);
        procurar();
    }

    /** Recomeça a busca, atualizando a lista. */
    void procurar() {
        if (!ativa) return;
        pararBusca();
        musicas.clear();
        pares.clear();
        fila.clear();
        ouvinte.mudou();
        busca = new NsdManager.DiscoveryListener() {
            public void onDiscoveryStarted(String t) {}
            public void onDiscoveryStopped(String t) {}
            public void onStartDiscoveryFailed(String t, int e) {}
            public void onStopDiscoveryFailed(String t, int e) {}
            public void onServiceLost(NsdServiceInfo i) {}
            public void onServiceFound(final NsdServiceInfo i) {
                if (i.getServiceName().contains(aparelho)) return;
                tela.post(new Runnable() { public void run() { fila.add(i); resolverProximo(); } });
            }
        };
        nsd.discoverServices(TIPO, NsdManager.PROTOCOL_DNS_SD, busca);
    }

    // O Android só resolve um serviço por vez.
    private void resolverProximo() {
        if (resolvendo || fila.isEmpty() || !ativa) return;
        resolvendo = true;
        nsd.resolveService(fila.removeFirst(), new NsdManager.ResolveListener() {
            public void onResolveFailed(NsdServiceInfo i, int e) { terminar(); }
            public void onServiceResolved(final NsdServiceInfo i) {
                new Thread() {
                    @Override public void run() { carregar(i.getHost(), i.getPort()); }
                }.start();
                terminar();
            }
            private void terminar() {
                tela.post(new Runnable() { public void run() { resolvendo = false; resolverProximo(); } });
            }
        });
    }

    private void carregar(final InetAddress host, final int porta) {
        try {
            final Protocolo.Resposta r = Protocolo.listar(host, porta);
            if (r.aparelho.equals(aparelho)) return;
            tela.post(new Runnable() {
                public void run() {
                    if (!ativa) return;
                    Remota par = new Remota();
                    par.host = host; par.porta = porta;
                    pares.put(host.getHostAddress() + ":" + porta, par);
                    for (Iterator<Remota> it = musicas.iterator(); it.hasNext();) {
                        Remota m = it.next();
                        if (m.host.equals(host) && m.porta == porta) it.remove();
                    }
                    for (Protocolo.Item item : r.itens) {
                        Remota m = new Remota();
                        m.host = host; m.porta = porta; m.item = item;
                        musicas.add(m);
                    }
                    ouvinte.mudou();
                }
            });
        } catch (Exception ignored) {}
    }

    int quantos() { return pares.size(); }

    private final Map<String, Set<String>> enviadas = new HashMap<>();

    /** Manda a cada celular o que ele ainda não recebeu. */
    void repassar(List<Malha.Msg> msgs) {
        for (Map.Entry<String, Remota> e : pares.entrySet()) {
            Set<String> ja = enviadas.get(e.getKey());
            if (ja == null) enviadas.put(e.getKey(), ja = Collections.synchronizedSet(new HashSet<String>()));
            final Set<String> feitas = ja;
            final Remota r = e.getValue();
            final List<Malha.Msg> novas = new ArrayList<>();
            for (Malha.Msg m : msgs) if (!feitas.contains(m.id)) novas.add(m);
            if (novas.isEmpty()) continue;
            new Thread() {
                @Override public void run() {
                    try {
                        Protocolo.repassar(r.host, r.porta, novas);
                        for (Malha.Msg m : novas) feitas.add(m.id);
                    } catch (Exception ignored) {}
                }
            }.start();
        }
    }

    private void pararBusca() {
        if (busca != null) try { nsd.stopServiceDiscovery(busca); } catch (Exception ignored) {}
        busca = null;
    }

    void desligar() {
        if (!ativa) return;
        ativa = false;
        pararBusca();
        try { nsd.unregisterService(registro); } catch (Exception ignored) {}
        servidor.parar();
        lock.release();
        musicas.clear();
        pares.clear();
        fila.clear();
        resolvendo = false;
    }
}
