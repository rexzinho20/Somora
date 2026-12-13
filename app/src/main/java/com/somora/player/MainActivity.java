package com.somora.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.*;

public class MainActivity extends Activity {
    private static final int PICK_AUDIO = 10, REQ_AUDIO = 11;
    private static final String PIX = "9a23b376-80cd-4c68-9fcd-9a664666ed79";
    private static final String[] PAGES = {"Músicas", "Online", "Recentes", "Favoritas", "Playlist", "Rede", "Conta", "Nos apoie"};
    private final int BG = Color.rgb(16,16,26), PANEL = Color.rgb(29,29,44);
    private int PURPLE = Color.rgb(124,92,252);
    private final int WHITE = Color.WHITE, MUTED = Color.rgb(170,170,190);

    private LinearLayout nav, header;
    private EditText search;
    private ListView list;
    private TextView empty, action, nowTitle, nowArtist, playButton, shuffleButton, repeatButton, elapsed, total;
    private SeekBar seek;
    private ScrollView support;
    private TrackAdapter adapter;
    private ScrollView panelScroll;
    private LinearLayout panelBox;
    private Conta conta;
    private TextView brand;
    private static final String API = "https://api.audius.co/v1/tracks/";
    /** Resultados atuais da aba Online e faixas online que o usuário guardou. */
    private final ArrayList<Track> online = new ArrayList<>(), kept = new ArrayList<>();
    private String onlineStatus = "";
    private int onlineRequest;
    private final Runnable onlineSearch = new Runnable() {
        @Override public void run() { loadOnline(); }
    };
    private Rede rede;
    private volatile ArrayList<String> offered;
    private final HashSet<String> downloading = new HashSet<>();

    private MediaPlayer player;
    private boolean prepared, userSeeking, resumeAfterFocus;
    private int errorsInRow;
    private final ArrayList<Track> imported = new ArrayList<>(), device = new ArrayList<>(), library = new ArrayList<>();
    private final ArrayList<Track> visible = new ArrayList<>(), queue = new ArrayList<>();
    private ArrayList<String> recent, favorites, playlist;
    private final Random random = new Random();
    private Track current;
    private String page = PAGES[0];
    private boolean shuffle;
    private int repeat; // 0 = lista uma vez, 1 = repetir lista, 2 = repetir música
    private SharedPreferences prefs;
    private AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());

    static class Track {
        final String uri, name, artist;
        Track(String u, String n, String a) { uri = u; name = n; artist = a; }
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (player != null && prepared && !userSeeking) {
                int d = player.getDuration(), p = player.getCurrentPosition();
                seek.setProgress(d > 0 ? (int) (p * 1000L / d) : 0);
                elapsed.setText(time(p));
                total.setText(time(d));
            }
            handler.postDelayed(this, 500);
        }
    };

    /** Pausa durante ligações e outros apps de áudio. */
    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if (change == AudioManager.AUDIOFOCUS_GAIN) {
                if (resumeAfterFocus) start();
            } else {
                boolean wasPlaying = isPlaying();
                pause();
                resumeAfterFocus = change != AudioManager.AUDIOFOCUS_LOSS && (wasPlaying || resumeAfterFocus);
            }
        }
    };

    /** Pausa quando o fone é desconectado. */
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { resumeAfterFocus = false; pause(); }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        loadSaved();
        if (isVip()) PURPLE = Color.rgb(184,134,11); // tema dourado
        conta = new Conta(prefs);
        rede = new Rede(this, new Rede.Ouvinte() {
            @Override public void mudou() { if (page.equals("Rede")) renderPanel(); }
        });
        buildShell();
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        handler.post(tick);
        refresh();
        if (!hasPermission()) requestPermissions(new String[]{permission()}, REQ_AUDIO);
    }

    @Override protected void onResume() {
        super.onResume();
        scanDevice(); // músicas novas aparecem ao voltar para o app
    }

    private String permission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasPermission() { return checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED; }

    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        if (r == REQ_AUDIO) scanDevice();
    }

    private void scanDevice() {
        if (!hasPermission()) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final ArrayList<Track> found = new ArrayList<>();
                Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
                String[] cols = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST};
                try (Cursor c = getContentResolver().query(base, cols, MediaStore.Audio.Media.IS_MUSIC + " != 0", null,
                        MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")) {
                    while (c != null && c.moveToNext()) {
                        String artist = c.getString(2);
                        if (artist == null || artist.equals("<unknown>")) artist = "Artista desconhecido";
                        found.add(new Track(ContentUris.withAppendedId(base, c.getLong(0)).toString(), c.getString(1), artist));
                    }
                } catch (Exception e) { return; }
                runOnUiThread(new Runnable() {
                    @Override public void run() { device.clear(); device.addAll(found); refresh(); }
                });
            }
        }).start();
    }

    // ---------- Interface ----------

    private void buildShell() {
        LinearLayout root = column();
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true); // Android 15 desenha atrás das barras do sistema
        root.setFocusableInTouchMode(true); // evita o teclado abrir sozinho

        brand = text(isVip() ? "SOMORA  ★ VIP" : "SOMORA", 25, WHITE, true);
        android.graphics.drawable.Drawable logo = getDrawable(R.drawable.ic_launcher);
        logo.setBounds(0, 0, dp(34), dp(34));
        brand.setCompoundDrawables(logo, null, null, null);
        brand.setCompoundDrawablePadding(dp(10));
        brand.setGravity(Gravity.CENTER_VERTICAL);
        brand.setPadding(dp(18), dp(14), dp(18), 0);
        root.addView(brand);
        TextView tagline = text("Sua música. Do seu jeito.", 13, MUTED, false);
        tagline.setPadding(dp(20), 0, dp(18), dp(8));
        root.addView(tagline);

        HorizontalScrollView tabs = new HorizontalScrollView(this);
        tabs.setHorizontalScrollBarEnabled(false);
        nav = new LinearLayout(this);
        nav.setPadding(dp(10), dp(4), dp(10), dp(8));
        for (final String s : PAGES) {
            TextView t = text(s, 14, WHITE, false);
            t.setPadding(dp(16), dp(10), dp(16), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(4), 0, dp(4), 0);
            nav.addView(t, lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    page = s;
                    search.setText("");
                    refresh();
                    list.setSelection(0);
                    if (s.equals("Online")) { handler.removeCallbacks(onlineSearch); loadOnline(); }
                }
            });
        }
        tabs.addView(nav);
        root.addView(tabs);

        header = column();
        header.setPadding(dp(16), 0, dp(16), dp(8));
        search = new EditText(this);
        search.setHint("Buscar música ou artista");
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setTextColor(WHITE);
        search.setHintTextColor(MUTED);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                handler.removeCallbacks(onlineSearch);
                if (page.equals("Online")) handler.postDelayed(onlineSearch, 700); // espera parar de digitar
                else refresh();
            }
            public void afterTextChanged(Editable s) {}
        });
        header.addView(search);
        action = text("", 14, WHITE, true);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(16), dp(12), dp(16), dp(12));
        action.setBackground(round(PURPLE, 14));
        header.addView(action);
        action.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (page.equals("Playlist")) addCurrentToPlaylist(); else pickAudio();
            }
        });
        root.addView(header);

        FrameLayout body = new FrameLayout(this);
        list = new ListView(this); // recicla as linhas: aguenta milhares de músicas
        list.setDivider(null);
        list.setDividerHeight(dp(8));
        list.setPadding(dp(16), 0, dp(16), 0);
        adapter = new TrackAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> a, View v, int pos, long id) {
                queue.clear();
                queue.addAll(visible); // próxima/anterior seguem a lista escolhida
                errorsInRow = 0;
                play(visible.get(pos));
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(AdapterView<?> a, View v, int pos, long id) {
                trackMenu(visible.get(pos));
                return true;
            }
        });
        body.addView(list);
        empty = text("", 14, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(32), dp(24), dp(32), dp(24));
        body.addView(empty);
        support = buildSupport();
        body.addView(support);
        panelScroll = new ScrollView(this);
        panelBox = column();
        panelBox.setPadding(dp(18), dp(4), dp(18), dp(20));
        panelScroll.addView(panelBox);
        body.addView(panelScroll);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(buildPlayer(), margins(-1, 12, 6, 12, 10));
        setContentView(root);
    }

    private View buildPlayer() {
        LinearLayout panel = column();
        panel.setPadding(dp(14), dp(10), dp(14), dp(6));
        panel.setBackground(round(PANEL, 18));
        nowTitle = text("Nada tocando", 15, WHITE, true);
        oneLine(nowTitle);
        nowArtist = text("Toque em uma música", 12, MUTED, false);
        oneLine(nowArtist);
        LinearLayout info = column();
        info.addView(nowTitle);
        info.addView(nowArtist);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        TextView send = text("Compartilhar", 13, PURPLE, true);
        send.setPadding(dp(12), dp(8), dp(4), dp(8));
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (current == null) toast("Toque uma música primeiro"); else share(current);
            }
        });
        top.addView(send);
        panel.addView(top);

        LinearLayout progress = new LinearLayout(this);
        progress.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = text("0:00", 11, MUTED, false);
        total = text("0:00", 11, MUTED, false);
        seek = new SeekBar(this);
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                if (user && prepared) elapsed.setText(time((int) (player.getDuration() * (long) p / 1000)));
            }
            public void onStartTrackingTouch(SeekBar s) { userSeeking = true; }
            public void onStopTrackingTouch(SeekBar s) {
                if (player != null && prepared) player.seekTo((int) (player.getDuration() * (long) s.getProgress() / 1000));
                userSeeking = false;
            }
        });
        progress.addView(elapsed);
        progress.addView(seek, new LinearLayout.LayoutParams(0, -2, 1));
        progress.addView(total);
        panel.addView(progress);

        LinearLayout controls = new LinearLayout(this);
        shuffleButton = control(controls, "🔀︎", "Ordem aleatória", new View.OnClickListener() {
            @Override public void onClick(View v) {
                shuffle = !shuffle;
                prefs.edit().putBoolean("shuffle", shuffle).apply();
                paintModes();
                toast(shuffle ? "Ordem aleatória ligada" : "Ordem aleatória desligada");
            }
        });
        control(controls, "⏮︎", "Anterior", new View.OnClickListener() {
            @Override public void onClick(View v) { previous(); }
        });
        playButton = control(controls, "▶︎", "Tocar ou pausar", new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        control(controls, "⏭︎", "Próxima", new View.OnClickListener() {
            @Override public void onClick(View v) { errorsInRow = 0; next(false); }
        });
        repeatButton = control(controls, "🔁︎", "Repetir", new View.OnClickListener() {
            @Override public void onClick(View v) {
                repeat = (repeat + 1) % 3;
                prefs.edit().putInt("repeat", repeat).apply();
                paintModes();
                toast(repeat == 0 ? "Sem repetição" : repeat == 1 ? "Repetindo a lista" : "Repetindo a música");
            }
        });
        panel.addView(controls);
        paintModes();
        return panel;
    }

    private void paintModes() {
        shuffleButton.setTextColor(shuffle ? PURPLE : MUTED);
        repeatButton.setTextColor(repeat > 0 ? PURPLE : MUTED);
        repeatButton.setText(repeat == 2 ? "🔂︎" : "🔁︎");
    }

    private ScrollView buildSupport() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = column();
        box.setPadding(dp(18), dp(4), dp(18), dp(20));
        paragraph(box, "O Somora nasceu de uma ideia simples: criar um reprodutor de música leve, bonito e fácil de usar, onde você tenha controle sobre seus próprios arquivos.", 15, WHITE, false);
        paragraph(box, "Por que criamos?", 18, WHITE, true);
        paragraph(box, "A ideia é oferecer uma experiência prática para ouvir músicas no celular, organizar favoritas, acessar as faixas recentes e montar sua própria playlist. O foco inicial é a reprodução offline, sem depender de uma conexão com a internet.", 14, MUTED, false);
        paragraph(box, "Ajude o projeto", 18, WHITE, true);
        paragraph(box, "Sua contribuição voluntária pode ajudar a manter o desenvolvimento, melhorar o aplicativo e, no futuro, estudar recursos como sincronização e streaming, respeitando os direitos dos artistas e das músicas.", 14, MUTED, false);
        paragraph(box, "Chave Pix (copia e cola)", 13, MUTED, true);
        paragraph(box, PIX, 13, WHITE, false);
        TextView copy = text("Copiar chave Pix", 14, WHITE, true);
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(dp(16), dp(12), dp(16), dp(12));
        copy.setBackground(round(PURPLE, 14));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("Chave Pix Somora", PIX));
                toast("Chave Pix copiada");
            }
        });
        box.addView(copy);
        paragraph(box, "Apoiar é opcional. Obrigado por fortalecer o Somora!", 12, MUTED, false);
        try {
            paragraph(box, "Versão " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName, 12, MUTED, false);
        } catch (PackageManager.NameNotFoundException ignored) {}
        scroll.addView(box);
        return scroll;
    }

    /** Recalcula a biblioteca e o que aparece na aba atual. */
    private void refresh() {
        library.clear();
        library.addAll(device);
        HashSet<String> seen = new HashSet<>();
        for (Track t : device) seen.add(t.uri);
        for (Track t : imported) if (seen.add(t.uri)) library.add(t);

        ArrayList<Track> base = new ArrayList<>();
        if (page.equals("Músicas")) base.addAll(library);
        else if (page.equals("Online")) base.addAll(online);
        else if (page.equals("Recentes") || page.equals("Favoritas") || page.equals("Playlist")) {
            HashMap<String, Track> byUri = new HashMap<>();
            for (Track t : library) byUri.put(t.uri, t);
            for (Track t : kept) byUri.put(t.uri, t);
            for (String id : page.equals("Recentes") ? recent : page.equals("Favoritas") ? favorites : playlist) {
                Track t = byUri.get(id);
                if (t != null) base.add(t);
            }
        }
        String q = page.equals("Online") ? "" : search.getText().toString().trim().toLowerCase(); // Online já vem filtrado
        visible.clear();
        for (Track t : base) if ((t.name + " " + t.artist).toLowerCase().contains(q)) visible.add(t);
        adapter.notifyDataSetChanged();

        boolean isSupport = page.equals("Nos apoie");
        boolean isPanel = page.equals("Rede") || page.equals("Conta");
        boolean isList = !isSupport && !isPanel;
        support.setVisibility(isSupport ? View.VISIBLE : View.GONE);
        panelScroll.setVisibility(isPanel ? View.VISIBLE : View.GONE);
        header.setVisibility(isList ? View.VISIBLE : View.GONE);
        list.setVisibility(isList ? View.VISIBLE : View.GONE);
        if (isPanel && !(page.equals("Conta") && panelBox.findFocus() != null)) renderPanel(); // não apaga o que está sendo digitado
        action.setVisibility(page.equals("Músicas") || page.equals("Playlist") ? View.VISIBLE : View.GONE);
        action.setText(page.equals("Playlist") ? "＋  Adicionar música atual" : "＋  Importar músicas");
        empty.setVisibility(isList && visible.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(page.equals("Online") ? onlineStatus : q.length() > 0 ? "Nada encontrado."
                : page.equals("Músicas") ? "Sua biblioteca está vazia.\n\nPermita o acesso às músicas ou toque em “Importar músicas”."
                : page.equals("Favoritas") ? "Toque no ♡ de uma música para guardá-la aqui."
                : page.equals("Playlist") ? "Segure o dedo em uma música para colocá-la na playlist."
                : "As músicas que você tocar aparecem aqui.");
        for (int i = 0; i < nav.getChildCount(); i++)
            nav.getChildAt(i).setBackground(round(PAGES[i].equals(page) ? PURPLE : PANEL, 22));
    }

    private class TrackAdapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int i) { return visible.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View reuse, ViewGroup parent) {
            LinearLayout row = (LinearLayout) reuse;
            if (row == null) {
                row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(12), dp(8), dp(2), dp(8));
                LinearLayout labels = column();
                TextView n = text("", 14, WHITE, true), a = text("", 12, MUTED, false);
                oneLine(n);
                oneLine(a);
                labels.addView(n);
                labels.addView(a);
                row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
                TextView heart = text("", 23, WHITE, true);
                heart.setPadding(dp(14), dp(4), dp(14), dp(4));
                heart.setFocusable(false); // mantém o toque na linha funcionando
                row.addView(heart);
            }
            final Track t = visible.get(i);
            LinearLayout labels = (LinearLayout) row.getChildAt(0);
            TextView name = (TextView) labels.getChildAt(0);
            name.setText(t.name);
            boolean playing = current != null && current.uri.equals(t.uri);
            name.setTextColor(playing ? PURPLE : WHITE);
            int stars = prefs.getInt("nota:" + t.uri, 0);
            String note = prefs.getString("coment:" + t.uri, "");
            ((TextView) labels.getChildAt(1)).setText(t.artist + (stars > 0 ? "  ·  " + stars + "★" : "") + (note.length() > 0 ? "  ·  " + note : ""));
            TextView heart = (TextView) row.getChildAt(1);
            boolean fav = favorites.contains(t.uri);
            heart.setText(fav ? "♥" : "♡");
            heart.setTextColor(fav ? PURPLE : WHITE);
            heart.setContentDescription(fav ? "Remover das favoritas" : "Favoritar");
            heart.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggle(favorites, t.uri); keep(t); save(); refresh(); }
            });
            row.setBackground(round(PANEL, 14));
            return row;
        }
    }

    private void trackMenu(final Track t) {
        final boolean inList = playlist.contains(t.uri);
        new AlertDialog.Builder(this).setTitle(t.name)
                .setItems(new String[]{inList ? "Remover da playlist" : "Adicionar à playlist", "Compartilhar música",
                        "Dar nota e comentar", offeredList().contains(t.uri) ? "Parar de oferecer na rede" : "Oferecer na rede"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 1) { share(t); return; }
                        if (which == 2) { review(t); return; }
                        if (which == 3) { offer(t); return; }
                        toggle(playlist, t.uri);
                        keep(t);
                        save();
                        refresh();
                        toast(inList ? "Removida da playlist" : "Adicionada à playlist");
                    }
                }).show();
    }

    /** Envia o arquivo pelo menu do Android (Quick Share, Bluetooth etc.), sem servidor. */
    private void share(Track t) {
        try {
            if (isOnline(t)) { // envia um texto em vez do arquivo
                Intent link = new Intent(Intent.ACTION_SEND).setType("text/plain");
                link.putExtra(Intent.EXTRA_TEXT, t.name + " — " + t.artist + " (procure no Audius: https://audius.co)");
                startActivity(Intent.createChooser(link, "Compartilhar música"));
                return;
            }
            Uri uri = Uri.parse(t.uri);
            String type = getContentResolver().getType(uri);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(type != null ? type : "audio/*");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.setClipData(ClipData.newUri(getContentResolver(), t.name, uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Compartilhar música"));
        } catch (Exception e) {
            toast("Não foi possível compartilhar este arquivo.");
        }
    }

    private void addCurrentToPlaylist() {
        if (current == null) { toast("Toque uma música primeiro"); return; }
        if (playlist.contains(current.uri)) { toast("Essa música já está na playlist"); return; }
        playlist.add(current.uri);
        keep(current);
        save();
        refresh();
    }

    // ---------- Online (Audius) ----------

    private static boolean isOnline(Track t) { return t.uri.startsWith(API); }

    private void keep(Track t) {
        if (!isOnline(t)) return;
        for (Track k : kept) if (k.uri.equals(t.uri)) return;
        kept.add(t);
    }

    /** Busca pelo texto digitado; sem texto, mostra as músicas em alta. */
    private void loadOnline() {
        if (!page.equals("Online")) return;
        final String q = search.getText().toString().trim();
        final int request = ++onlineRequest;
        online.clear();
        onlineStatus = "Carregando...";
        refresh();
        new Thread() {
            @Override public void run() {
                final ArrayList<Track> found = new ArrayList<>();
                String error = null;
                java.net.HttpURLConnection c = null;
                try {
                    String url = API + (q.length() == 0 ? "trending?" : "search?query=" + Uri.encode(q) + "&") + "app_name=Somora&limit=50";
                    c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(15000);
                    if (c.getResponseCode() != 200) throw new java.io.IOException();
                    java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = c.getInputStream()) {
                        byte[] b = new byte[16384];
                        int n;
                        while ((n = in.read(b)) > 0) body.write(b, 0, n);
                    }
                    JSONArray data = new JSONObject(body.toString("UTF-8")).getJSONArray("data");
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject o = data.getJSONObject(i);
                        JSONObject access = o.optJSONObject("access");
                        // pula faixas bloqueadas ou pagas
                        if (!o.optBoolean("is_streamable", true) || (access != null && !access.optBoolean("stream", true))) continue;
                        JSONObject user = o.optJSONObject("user");
                        found.add(new Track(API + Uri.encode(o.getString("id")) + "/stream?app_name=Somora",
                                o.optString("title", "Sem título"), user == null ? "Audius" : user.optString("name", "Audius")));
                    }
                } catch (Exception e) {
                    error = "Não foi possível acessar o Audius.\nVerifique a internet e toque na aba Online de novo.";
                } finally {
                    if (c != null) c.disconnect();
                }
                final String problem = error;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (request != onlineRequest) return; // chegou uma busca mais nova
                        online.addAll(found);
                        onlineStatus = problem != null ? problem : "Nada encontrado.";
                        refresh();
                    }
                });
            }
        }.start();
    }

    // ---------- Nota, conta e rede ----------

    private void review(final Track t) {
        LinearLayout box = column();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        final RatingBar bar = new RatingBar(this);
        bar.setNumStars(5);
        bar.setStepSize(1);
        bar.setRating(prefs.getInt("nota:" + t.uri, 0));
        box.addView(bar, new LinearLayout.LayoutParams(-2, -2));
        final EditText note = field("O que você achou?", false);
        note.setText(prefs.getString("coment:" + t.uri, ""));
        box.addView(note);
        new AlertDialog.Builder(this).setTitle(t.name).setView(box)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        prefs.edit().putInt("nota:" + t.uri, (int) bar.getRating())
                                .putString("coment:" + t.uri, note.getText().toString().trim()).apply();
                        refresh();
                    }
                }).show();
    }

    private ArrayList<String> offeredList() {
        if (offered == null) offered = readArray("oferecidas");
        return offered;
    }

    private void offer(Track t) {
        if (isOnline(t)) { toast("Só músicas do seu aparelho podem ser oferecidas"); return; }
        ArrayList<String> next = new ArrayList<>(offeredList()); // cópia: a rede lê em outra thread
        if (!next.remove(t.uri)) {
            if (!conta.logado()) { toast("Entre na sua conta primeiro"); page = "Conta"; refresh(); return; }
            if (next.size() >= Protocolo.MAX_MUSICAS) { toast("Limite de 10 músicas na rede"); return; }
            next.add(t.uri);
            toast("Só ofereça músicas suas ou que você pode compartilhar");
        }
        offered = next;
        prefs.edit().putString("oferecidas", new JSONArray(next).toString()).apply();
        refresh();
    }

    /** O que este aparelho entrega à rede. Chamado fora da thread da tela. */
    private Protocolo.Fonte source() {
        final String author = conta.nome();
        return new Protocolo.Fonte() {
            @Override public List<Protocolo.Item> itens() {
                final ArrayList<Protocolo.Item> out = new ArrayList<>();
                final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        for (Track t : library) {
                            if (!offeredList().contains(t.uri)) continue;
                            Protocolo.Item m = new Protocolo.Item();
                            m.id = t.uri; m.titulo = t.name; m.artista = t.artist; m.autor = author;
                            m.estrelas = prefs.getInt("nota:" + t.uri, 0);
                            m.comentario = prefs.getString("coment:" + t.uri, "");
                            out.add(m);
                        }
                        done.countDown();
                    }
                });
                try { done.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) {}
                return out;
            }
            private void check(String id) throws java.io.IOException {
                if (!offered.contains(id)) throw new java.io.IOException("não oferecida");
            }
            @Override public java.io.InputStream abrir(String id) throws java.io.IOException {
                check(id);
                return getContentResolver().openInputStream(Uri.parse(id));
            }
            @Override public long tamanho(String id) throws java.io.IOException {
                check(id);
                try (java.io.InputStream in = abrir(id)) {
                    byte[] b = new byte[32768];
                    long n = 0;
                    int r;
                    while ((r = in.read(b)) > 0 && n <= Protocolo.MAX_BYTES) n += r;
                    return n;
                }
            }
        };
    }

    private void renderPanel() {
        panelBox.removeAllViews();
        if (page.equals("Conta")) renderAccount(); else renderNetwork();
    }

    private EditText field(String hint, boolean password) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(14);
        if (password) e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTextColor(WHITE);
        e.setHintTextColor(MUTED);
        return e;
    }

    private void panelButton(String label, View.OnClickListener click) {
        TextView b = text(label, 14, WHITE, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setBackground(round(PURPLE, 14));
        b.setOnClickListener(click);
        panelBox.addView(b, margins(-1, 0, 4, 0, 8));
    }

    private void renderAccount() {
        if (conta.logado()) {
            paragraph(panelBox, "Olá, " + conta.nome() + "!", 18, WHITE, true);
            paragraph(panelBox, "Seu nome aparece junto das músicas que você oferece na rede.", 14, MUTED, false);
            renderInvite();
            panelButton("Sair", new View.OnClickListener() {
                @Override public void onClick(View v) { rede.desligar(); conta.sair(); brand.setText("SOMORA"); renderPanel(); }
            });
            return;
        }
        final boolean exists = conta.existe();
        paragraph(panelBox, exists ? "Entrar" : "Criar conta", 18, WHITE, true);
        paragraph(panelBox, "A conta fica somente neste celular. Se esquecer a senha, não há como recuperar.", 13, MUTED, false);
        final EditText name = field("Nome de usuário", false), pass = field("Senha (mínimo 6 caracteres)", true);
        panelBox.addView(name);
        panelBox.addView(pass);
        panelButton(exists ? "Entrar" : "Criar conta", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String n = name.getText().toString().trim(), s = pass.getText().toString();
                if (n.length() == 0 || s.length() < 6) { toast("Preencha o nome e uma senha de 6 ou mais caracteres"); return; }
                if (exists ? conta.entrar(n, s) : conta.criar(n, s)) renderPanel();
                else toast("Nome ou senha incorretos");
            }
        });
    }

    private boolean isVip() {
        return prefs.getBoolean("conta_logado", false) && prefs.getLong("vip_ate", 0) > System.currentTimeMillis();
    }

    private String myCode() {
        String c = prefs.getString("convite_codigo", null);
        if (c == null) {
            c = Convite.novoCodigo();
            prefs.edit().putString("convite_codigo", c).apply();
        }
        return c;
    }

    private void copyText(String s) {
        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Somora", s));
        toast("Copiado");
    }

    private static String clean(EditText e) { return e.getText().toString().trim().toUpperCase(Locale.US); }

    private void renderInvite() {
        paragraph(panelBox, "Convide 3 amigos e ganhe VIP por 2 meses", 18, WHITE, true);
        if (isVip()) paragraph(panelBox, "★ VIP ativo até " + java.text.DateFormat.getDateInstance().format(new Date(prefs.getLong("vip_ate", 0)))
                + ". Tema dourado na próxima vez que abrir o app.", 14, WHITE, false);
        final Set<String> friends = new HashSet<>(prefs.getStringSet("convite_amigos", new HashSet<String>()));
        paragraph(panelBox, "Seu código: " + myCode() + "\nAmigos confirmados: " + (friends.size() % 3) + " de 3", 14, WHITE, false);
        panelButton("Convidar um amigo", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain");
                i.putExtra(Intent.EXTRA_TEXT, "Baixe o Somora: https://github.com/rexzinho20/Somora/releases/latest\nCrie sua conta, toque 3 músicas e digite meu código: " + myCode());
                startActivity(Intent.createChooser(i, "Convidar"));
            }
        });
        final EditText confirm = field("Cole a confirmação do seu amigo", false);
        panelBox.addView(confirm);
        panelButton("Confirmar amigo", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String friend = Convite.conferir(myCode(), clean(confirm));
                if (friend == null) { toast("Confirmação inválida"); return; }
                if (!friends.add(friend)) { toast("Esse amigo já foi contado"); return; }
                SharedPreferences.Editor e = prefs.edit().putStringSet("convite_amigos", friends);
                if (friends.size() % 3 == 0) { // a cada 3 amigos novos, +2 meses
                    Calendar c = Calendar.getInstance();
                    c.setTimeInMillis(Math.max(System.currentTimeMillis(), prefs.getLong("vip_ate", 0)));
                    c.add(Calendar.MONTH, 2);
                    e.putLong("vip_ate", c.getTimeInMillis());
                    toast("Parabéns, você é VIP!");
                } else toast("Amigo confirmado");
                e.apply();
                if (isVip()) brand.setText("SOMORA  ★ VIP");
                renderPanel();
            }
        });

        paragraph(panelBox, "Foi convidado?", 16, WHITE, true);
        final EditText code = field("Código de quem convidou", false);
        panelBox.addView(code);
        panelButton("Gerar minha confirmação", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String other = clean(code);
                if (other.length() != 6 || other.equals(myCode())) { toast("Código inválido"); return; }
                if (prefs.getInt("tocadas", 0) < 3) { toast("Toque 3 músicas primeiro"); return; }
                final String result = Convite.confirmacao(other, myCode());
                new AlertDialog.Builder(MainActivity.this).setTitle("Envie para seu amigo").setMessage(result)
                        .setPositiveButton("Copiar", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) { copyText(result); }
                        }).show();
            }
        });
    }

    private void renderNetwork() {
        if (!conta.logado()) {
            paragraph(panelBox, "Entre na sua conta para usar a rede.", 14, MUTED, false);
            panelButton("Ir para Conta", new View.OnClickListener() {
                @Override public void onClick(View v) { page = "Conta"; refresh(); }
            });
            return;
        }
        paragraph(panelBox, "Conecte os celulares no mesmo Wi-Fi. A rede funciona enquanto o Somora estiver aberto. Para oferecer uma música, segure o dedo nela.", 13, MUTED, false);
        paragraph(panelBox, "Você oferece " + offeredList().size() + " de " + Protocolo.MAX_MUSICAS + " músicas.", 13, WHITE, false);
        panelButton(rede.ativa() ? "Desligar a rede" : "Ligar a rede", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (rede.ativa()) rede.desligar();
                else try { offeredList(); rede.ligar(source()); } catch (Exception e) { toast("Não foi possível ligar a rede"); }
                renderPanel();
            }
        });
        if (!rede.ativa()) return;
        panelButton("Procurar de novo", new View.OnClickListener() {
            @Override public void onClick(View v) { rede.procurar(); }
        });
        if (rede.musicas.isEmpty()) paragraph(panelBox, "Procurando outros celulares...", 14, MUTED, false);
        for (final Rede.Remota m : rede.musicas) {
            String stars = m.item.estrelas > 0 ? "  ·  " + m.item.estrelas + "★" : "";
            paragraph(panelBox, m.item.titulo + "\n" + m.item.artista + "  ·  de " + m.item.autor + stars
                    + (m.item.comentario.length() > 0 ? "\n“" + m.item.comentario + "”" : ""), 14, WHITE, false);
            panelButton("Baixar", new View.OnClickListener() {
                @Override public void onClick(View v) { download(m); }
            });
        }
    }

    private void download(final Rede.Remota m) {
        final String key = m.host + m.item.id;
        if (!downloading.add(key)) return;
        toast("Baixando...");
        new Thread() {
            @Override public void run() {
                String saved = null;
                Uri pending = null;
                java.io.File file = null;
                String name = m.item.titulo.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
                if (name.length() > 60) name = name.substring(0, 60);
                name = (name.length() == 0 ? "musica" : name) + "-" + System.currentTimeMillis();
                try {
                    if (Build.VERSION.SDK_INT >= 29) { // vai para a pasta Música do celular
                        ContentValues v = new ContentValues();
                        v.put(MediaStore.Audio.Media.DISPLAY_NAME, name + ".mp3");
                        v.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg");
                        v.put("relative_path", "Music/Somora");
                        pending = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                        try (java.io.OutputStream out = getContentResolver().openOutputStream(pending)) {
                            Protocolo.baixar(m.host, m.porta, m.item.id, out);
                        }
                        saved = pending.toString();
                    } else {
                        file = new java.io.File(getExternalFilesDir(null), name + ".mp3");
                        try (java.io.OutputStream out = new java.io.FileOutputStream(file)) {
                            Protocolo.baixar(m.host, m.porta, m.item.id, out);
                        }
                        saved = Uri.fromFile(file).toString();
                    }
                } catch (Exception e) { // apaga o arquivo pela metade
                    if (pending != null) getContentResolver().delete(pending, null, null);
                    if (file != null) file.delete();
                }
                final String uri = saved;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        downloading.remove(key);
                        if (uri == null) { toast("O download falhou"); return; }
                        imported.add(new Track(uri, m.item.titulo, m.item.artista));
                        save();
                        scanDevice();
                        refresh();
                        toast("Música salva na sua biblioteca");
                    }
                });
            }
        }.start();
    }

    // ---------- Importação ----------

    private void pickAudio() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, PICK_AUDIO); } catch (ActivityNotFoundException e) { toast("Nenhum seletor de arquivos encontrado"); }
    }

    @Override protected void onActivityResult(int r, int c, Intent d) {
        super.onActivityResult(r, c, d);
        if (r != PICK_AUDIO || c != RESULT_OK || d == null) return;
        if (d.getClipData() != null) {
            for (int x = 0; x < d.getClipData().getItemCount(); x++) addUri(d.getClipData().getItemAt(x).getUri());
        } else if (d.getData() != null) addUri(d.getData());
        save();
        page = PAGES[0];
        refresh();
    }

    private void addUri(Uri u) {
        try { getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception ignored) {}
        String id = u.toString(), name = "Áudio";
        for (Track t : imported) if (t.uri.equals(id)) return;
        try (Cursor c = getContentResolver().query(u, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (n >= 0 && c.getString(n) != null) name = c.getString(n).replaceFirst("\\.[A-Za-z0-9]{2,4}$", "");
            }
        } catch (Exception ignored) {}
        imported.add(new Track(id, name, "Arquivo importado"));
    }

    // ---------- Reprodução ----------

    private void play(final Track t) {
        release();
        current = t;
        nowTitle.setText(t.name);
        nowArtist.setText(t.artist);
        seek.setProgress(0);
        elapsed.setText("0:00");
        total.setText("0:00");
        if (isOnline(t)) nowArtist.setText("Carregando...");
        try {
            player = new MediaPlayer();
            player.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK); // continua com a tela apagada
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(this, Uri.parse(t.uri));
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    prepared = true;
                    nowArtist.setText(t.artist);
                    errorsInRow = 0;
                    recent.remove(t.uri);
                    recent.add(0, t.uri);
                    keep(t);
                    prefs.edit().putInt("tocadas", prefs.getInt("tocadas", 0) + 1).apply();
                    while (recent.size() > 30) recent.remove(recent.size() - 1);
                    save();
                    start();
                    refresh();
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) { next(true); }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) { failed(); return true; }
            });
            player.prepareAsync();
        } catch (Exception e) {
            failed();
        }
    }

    /** Pula arquivos com defeito sem entrar em ciclo infinito. */
    private void failed() {
        release();
        toast("Não foi possível reproduzir este arquivo.");
        if (++errorsInRow < Math.min(queue.size(), 5)) next(false);
    }

    private void start() {
        if (player == null || !prepared) return;
        if (audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        resumeAfterFocus = false;
        player.start();
        playButton.setText("⏸︎");
    }

    private boolean isPlaying() { return player != null && prepared && player.isPlaying(); }

    private void pause() {
        if (isPlaying()) player.pause();
        if (playButton != null) playButton.setText("▶︎");
    }

    private void togglePlay() {
        if (player == null) {
            if (current != null) play(current);
            else if (!library.isEmpty()) {
                queue.clear();
                queue.addAll(library);
                play(queue.get(shuffle ? random.nextInt(queue.size()) : 0));
            }
        } else if (isPlaying()) {
            resumeAfterFocus = false;
            pause();
        } else start();
    }

    private void previous() {
        if (current == null || queue.isEmpty()) return;
        if (prepared && player.getCurrentPosition() > 3000) { player.seekTo(0); return; }
        errorsInRow = 0;
        int i = queue.indexOf(current);
        play(queue.get(i <= 0 ? queue.size() - 1 : i - 1));
    }

    private void next(boolean finished) {
        if (current == null || queue.isEmpty()) return;
        if (finished && repeat == 2) { play(current); return; }
        int i = queue.indexOf(current);
        if (shuffle && queue.size() > 1) {
            int r = random.nextInt(queue.size() - 1);
            i = r >= i ? r + 1 : r;
        } else {
            if (finished && repeat == 0 && i == queue.size() - 1) { pause(); player.seekTo(0); return; }
            i = (i + 1) % queue.size();
        }
        play(queue.get(i));
    }

    private void release() {
        prepared = false;
        if (player != null) { player.release(); player = null; }
        if (playButton != null) playButton.setText("▶︎");
    }

    // O botão voltar não interrompe a música.
    @Override public void onBackPressed() {
        if (!page.equals(PAGES[0])) { page = PAGES[0]; refresh(); }
        else if (isPlaying()) moveTaskToBack(true);
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(tick);
        rede.desligar();
        unregisterReceiver(noisy);
        audio.abandonAudioFocus(focus);
        release();
        super.onDestroy();
    }

    // ---------- Dados salvos ----------

    private void save() {
        try {
            JSONArray a = new JSONArray();
            for (Track t : imported) a.put(new JSONObject().put("uri", t.uri).put("name", t.name).put("artist", t.artist));
            JSONArray k = new JSONArray();
            for (Track t : kept) // descarta o que saiu das listas
                if (recent.contains(t.uri) || favorites.contains(t.uri) || playlist.contains(t.uri))
                    k.put(new JSONObject().put("uri", t.uri).put("name", t.name).put("artist", t.artist));
            prefs.edit().putString("tracks", a.toString()).putString("online", k.toString())
                    .putString("recent", new JSONArray(recent).toString())
                    .putString("favorites", new JSONArray(favorites).toString())
                    .putString("playlist", new JSONArray(playlist).toString()).apply();
        } catch (Exception ignored) {}
    }

    private void loadSaved() {
        try {
            JSONArray a = new JSONArray(prefs.getString("tracks", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                imported.add(new Track(o.getString("uri"), o.getString("name"), o.optString("artist", "Arquivo local")));
            }
        } catch (Exception ignored) {}
        try {
            JSONArray k = new JSONArray(prefs.getString("online", "[]"));
            for (int i = 0; i < k.length(); i++) {
                JSONObject o = k.getJSONObject(i);
                kept.add(new Track(o.getString("uri"), o.getString("name"), o.getString("artist")));
            }
        } catch (Exception ignored) {}
        recent = readArray("recent");
        favorites = readArray("favorites");
        playlist = readArray("playlist");
        shuffle = prefs.getBoolean("shuffle", false);
        repeat = prefs.getInt("repeat", 0);
    }

    private ArrayList<String> readArray(String k) {
        ArrayList<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString(k, "[]"));
            for (int i = 0; i < a.length(); i++) out.add(a.getString(i));
        } catch (Exception ignored) {}
        return out;
    }

    // ---------- Utilidades ----------

    private static void toggle(List<String> list, String id) { if (!list.remove(id)) list.add(id); }
    private static String time(int ms) { int s = Math.max(ms, 0) / 1000; return String.format(Locale.US, "%d:%02d", s / 60, s % 60); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private static void oneLine(TextView t) { t.setMaxLines(1); t.setEllipsize(TextUtils.TruncateAt.END); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }

    private LinearLayout.LayoutParams margins(int width, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, -2);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(null, 1);
        return t;
    }

    private void paragraph(LinearLayout box, String s, int size, int color, boolean bold) {
        TextView t = text(s, size, color, bold);
        t.setPadding(0, 0, 0, dp(12));
        box.addView(t);
    }

    private TextView control(LinearLayout bar, String symbol, String label, View.OnClickListener click) {
        TextView t = text(symbol, 24, WHITE, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(6), 0, dp(6));
        t.setContentDescription(label);
        t.setOnClickListener(click);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }
}
