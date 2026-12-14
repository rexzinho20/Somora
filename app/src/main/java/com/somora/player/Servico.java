package com.somora.player;

import android.app.*;
import android.content.*;
import android.os.*;

/** Mantém o Somora vivo em segundo plano, com controles na notificação. */
public class Servico extends Service {
    static MainActivity app;
    static boolean ativo;

    static void atualizar(Context c, boolean precisa, String titulo) {
        Intent i = new Intent(c, Servico.class).putExtra("titulo", titulo);
        try {
            if (!precisa) { c.stopService(i); ativo = false; }
            else if (!ativo && Build.VERSION.SDK_INT >= 26)
                Context.class.getMethod("startForegroundService", Intent.class).invoke(c, i);
            else c.startService(i);
        } catch (Exception ignored) {} // o sistema pode recusar; o app continua funcionando
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String acao = i == null ? null : i.getAction();
        if (acao != null) {
            if (app != null) app.comando(acao);
            return START_NOT_STICKY;
        }
        Notification.Builder b = new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Somora")
                .setContentText(i == null ? "" : i.getStringExtra("titulo"))
                .setOngoing(true)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(android.R.drawable.ic_media_previous, "Anterior", botao("anterior", 1))
                .addAction(android.R.drawable.ic_media_pause, "Tocar/Pausar", botao("tocar", 2))
                .addAction(android.R.drawable.ic_media_next, "Próxima", botao("proxima", 3));
        if (Build.VERSION.SDK_INT >= 26) try { // Android 8+ exige um canal
            Class<?> canal = Class.forName("android.app.NotificationChannel");
            Object c = canal.getConstructor(String.class, CharSequence.class, int.class).newInstance("somora", "Somora", 2);
            NotificationManager.class.getMethod("createNotificationChannel", canal).invoke(getSystemService(NOTIFICATION_SERVICE), c);
            Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, "somora");
        } catch (Exception ignored) {}
        try {
            startForeground(1, b.build());
            ativo = true;
        } catch (Exception e) { stopSelf(); }
        return START_NOT_STICKY;
    }

    private PendingIntent botao(String acao, int n) {
        return PendingIntent.getService(this, n, new Intent(this, Servico.class).setAction(acao), PendingIntent.FLAG_IMMUTABLE);
    }

    @Override public void onDestroy() { ativo = false; super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
