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
    private static final String[] PAGES = {"Músicas", "Online", "Recentes", "Favoritas", "Playlist", "Rede", "Chat", "Conta", "Ajustes", "Nos apoie"};
    private final int BG = Tema.FUNDO, PANEL = Tema.PAINEL;
    private int PURPLE = Tema.ACENTOS[0];
    private final int WHITE = Tema.TEXTO, MUTED = Tema.SUAVE;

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
    private final ArrayList<String> messages = new ArrayList<>(); // só na memória
    private String draft = "";
    private TextView brand;
    private static final String[] GRUPOS = {"Músicas", "Online", "Biblioteca", "Mensagens", "Você"};
    private static final String[] ICONES = {"musica", "online", "biblioteca", "mensagem", "pessoa"};
    private LinearLayout bottom, fullPlayer;
    private HorizontalScrollView chips;
    private TextView miniPlay, miniCover, bigCover, bigTitle, bigArtist, bigHeart;
    private ProgressBar miniProgress;
    private static final String[] SEGREDOS = {"pão de mel", "romeu e julieta", "maçã do amor", "olho de sogra", "bem-casado", "suspiro", "maria-mole", "pé de moleque", "pudim", "leite condensado", "quindim", "paçoca", "cocada", "beijinho", "brigadeiro"};
    private FrameLayout screen;
    private int versionTaps, egg, brandTaps;
    private long lastBrandTap;
    private long lastTap;
    private static final String API = "https://api.audius.co/v1/tracks/";
    /** Resultados atuais da aba Online e faixas online que o usuário guardou. */
    private final ArrayList<Track> online = new ArrayList<>(), kept = new ArrayList<>();
    private String onlineStatus = "";
    private int onlineRequest;
    private boolean forYou;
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
                miniProgress.setProgress(seek.getProgress());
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
        @Override public void onReceive(Context c, Intent i) { if (!prefs.getBoolean("fone", true)) return; resumeAfterFocus = false; pause(); }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("somora", MODE_PRIVATE);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        conta = new Conta(prefs);
        if (!conta.pronta()) { // sem conta não dá para usar o app
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        loadSaved();
        PURPLE = Tema.acento(prefs);
        rede = new Rede(this, new Rede.Ouvinte() {
            @Override public void mudou() { if (page.equals("Rede") || page.equals("Chat")) renderPanel(); }
        });
        buildShell();
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        handler.post(tick);
        Servico.app = this;
        handler.post(relay);
        refresh();
        welcome();
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{permission(), "android.permission.POST_NOTIFICATIONS"}, REQ_AUDIO);
        else if (!hasPermission()) requestPermissions(new String[]{permission()}, REQ_AUDIO);
    }

    @Override protected void onResume() {
        super.onResume();
        if (conta == null || !conta.pronta()) return;
        scanDevice(); // músicas novas aparecem ao voltar para o app
    }

    private String permission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasPermission() { return Build.VERSION.SDK_INT < 23 || checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED; }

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
        screen = new FrameLayout(this);
        screen.setBackgroundColor(BG);
        screen.setFitsSystemWindows(true); // Android 15 desenha atrás das barras do sistema
        screen.setFocusableInTouchMode(true); // evita o teclado abrir sozinho
        LinearLayout root = column();

        brand = text("", 13, PURPLE, true);
        brand.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                long now = System.currentTimeMillis();
                brandTaps = now - lastBrandTap < 500 ? brandTaps + 1 : 1;
                lastBrandTap = now;
                if (brandTaps == 5) { brandTaps = 0; disco(); }
            }
        });
        brand.setPadding(dp(18), dp(12), dp(18), 0);
        root.addView(brand);
        paintBrand();
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        TextView hello = text(hour < 5 ? "Boa madrugada" : hour < 12 ? "Bom dia" : hour < 18 ? "Boa tarde" : "Boa noite", 28, WHITE, true);
        hello.setPadding(dp(18), 0, dp(18), dp(8));
        root.addView(hello);

        chips = new HorizontalScrollView(this);
        chips.setHorizontalScrollBarEnabled(false);
        nav = new LinearLayout(this);
        nav.setPadding(dp(12), 0, dp(12), dp(8));
        for (int i = 2; i < PAGES.length; i++) {
            final String s = PAGES[i];
            TextView t = text(s, 13, WHITE, false);
            t.setTag(s);
            t.setPadding(dp(14), dp(7), dp(14), dp(7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(4), 0, dp(4), 0);
            nav.addView(t, lp);
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { open(s); }
            });
        }
        chips.addView(nav);
        root.addView(chips);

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
        action = text("", 14, Tema.sobre(PURPLE), true);
        action.setGravity(Gravity.CENTER);
        action.setPadding(dp(16), dp(12), dp(16), dp(12));
        action.setBackground(round(PURPLE, 14));
        header.addView(action);
        action.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (page.equals("Playlist")) addCurrentToPlaylist();
                else if (page.equals("Online")) { forYou = !forYou; search.setText(""); handler.removeCallbacks(onlineSearch); loadOnline(); }
                else pickAudio();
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

        root.addView(buildMiniPlayer(), margins(-1, 8, 6, 8, 2));

        bottom = new LinearLayout(this);
        bottom.setBackgroundColor(PANEL);
        for (int i = 0; i < GRUPOS.length; i++) {
            final int g = i;
            TextView t = text(GRUPOS[i], 12, MUTED, true);
            t.setCompoundDrawablePadding(dp(4));
            icon(t, ICONES[i], MUTED, 28, true);
            ripple(t);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(12), 0, dp(12));
            t.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (g == 3) startActivity(new Intent(MainActivity.this, MensagensActivity.class));
                    else open(g == 0 ? "Músicas" : g == 1 ? "Online" : g == 2 ? "Recentes" : "Conta");
                }
            });
            bottom.addView(t, new LinearLayout.LayoutParams(0, dp(68), 1));
        }
        root.addView(bottom);
        screen.addView(root);
        screen.addView(buildPlayer());
        setContentView(screen);
    }

    private void open(String s) {
        page = s;
        search.setText("");
        refresh();
        list.setSelection(0);
        if (s.equals("Online")) { handler.removeCallbacks(onlineSearch); loadOnline(); }
    }

    private static int group(String s) {
        if (s.equals("Músicas")) return 0;
        if (s.equals("Online")) return 1;
        return s.equals("Recentes") || s.equals("Favoritas") || s.equals("Playlist") ? 2 : 3;
    }

    private void paintBrand() { brand.setText(isVip() ? "SOMORA  ★ VIP" : "SOMORA"); }

    /** Capa gerada: cada música ganha cores próprias e a inicial do nome. */
    private void cover(TextView v, Track t) {
        int hue = t == null ? 255 : Math.abs(t.name.hashCode() % 360);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.HSVToColor(new float[]{hue, .55f, .85f}), Color.HSVToColor(new float[]{(hue + 50) % 360, .7f, .4f})});
        d.setCornerRadius(dp(10));
        v.setBackground(d);
        v.setText(t == null || t.name.trim().length() == 0 ? "♪" : t.name.trim().substring(0, t.name.trim().offsetByCodePoints(0, 1)).toUpperCase());
        v.setGravity(Gravity.CENTER);
        v.setTextColor(WHITE);
    }

    private void paintNowPlaying() {
        cover(miniCover, current);
        cover(bigCover, current);
        bigTitle.setText(nowTitle.getText());
        boolean fav = current != null && favorites.contains(current.uri);
        bigHeart.setText(fav ? "♥  Favorita" : "♡  Favoritar");
    }

    private void setPlayIcon(String s) {
        String name = s.startsWith("⏸") ? "pausar" : "tocar";
        if (playButton != null) icon(playButton, name, WHITE, 40, true);
        if (miniPlay != null) icon(miniPlay, name, WHITE, 26, true);
    }

    private View buildMiniPlayer() {
        LinearLayout box = column();
        box.setBackground(round(PANEL, 12));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(8), dp(4), dp(6));
        miniCover = text("", 18, WHITE, true);
        row.addView(miniCover, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout info = column();
        info.setPadding(dp(10), 0, dp(6), 0);
        nowTitle = text("Nada tocando", 14, WHITE, true);
        oneLine(nowTitle);
        nowArtist = text("Toque em uma música", 12, MUTED, false);
        oneLine(nowArtist);
        info.addView(nowTitle);
        info.addView(nowArtist);
        row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
        miniPlay = text("", 1, WHITE, false);
        icon(miniPlay, "tocar", WHITE, 26, true);
        ripple(miniPlay);
        miniPlay.setPadding(dp(14), dp(8), dp(14), dp(8));
        miniPlay.setContentDescription("Tocar ou pausar");
        miniPlay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { togglePlay(); }
        });
        row.addView(miniPlay);
        box.addView(row);
        miniProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        miniProgress.setMax(1000);
        box.addView(miniProgress, new LinearLayout.LayoutParams(-1, dp(4)));
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (current == null) return;
                paintNowPlaying();
                bigArtist.setText(current.artist);
                fullPlayer.setVisibility(View.VISIBLE);
            }
        });
        cover(miniCover, null);
        return box;
    }

    private View buildPlayer() {
        fullPlayer = column();
        LinearLayout panel = fullPlayer;
        panel.setPadding(dp(24), dp(10), dp(24), dp(20));
        panel.setBackgroundColor(BG);
        panel.setClickable(true); // não deixa o toque passar para a tela de trás
        panel.setVisibility(View.GONE);
        TextView close = text("⌄  Fechar", 14, MUTED, true);
        close.setPadding(0, dp(8), dp(16), dp(8));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { fullPlayer.setVisibility(View.GONE); }
        });
        panel.addView(close);
        FrameLayout art = new FrameLayout(this);
        bigCover = text("", 80, WHITE, true);
        art.addView(bigCover, new FrameLayout.LayoutParams(dp(240), dp(240), Gravity.CENTER));
        panel.addView(art, new LinearLayout.LayoutParams(-1, 0, 1));
        bigTitle = text("", 22, WHITE, true);
        oneLine(bigTitle);
        bigArtist = text("", 14, MUTED, false);
        oneLine(bigArtist);
        panel.addView(bigTitle);
        panel.addView(bigArtist);
        LinearLayout actions = new LinearLayout(this);
        bigHeart = control(actions, "♡  Favoritar", "Favoritar", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (current == null) return;
                toggle(favorites, current.uri);
                keep(current);
                save();
                refresh();
                paintNowPlaying();
            }
        });
        bigHeart.setTextSize(14);
        control(actions, "Compartilhar", "Compartilhar", new View.OnClickListener() {
            @Override public void onClick(View v) { if (current != null) share(current); }
        }).setTextSize(14);
        control(actions, "Temporizador", "Temporizador para dormir", new View.OnClickListener() {
            @Override public void onClick(View v) { sleepTimer(); }
        }).setTextSize(14);
        panel.addView(actions);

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
                miniProgress.setProgress(s.getProgress());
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
        icon(shuffleButton, "aleatorio", shuffle ? PURPLE : MUTED, 26, true);
        icon(repeatButton, repeat == 2 ? "repetir1" : "repetir", repeat > 0 ? PURPLE : MUTED, 26, true);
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
        TextView copy = text("Copiar chave Pix", 14, Tema.sobre(PURPLE), true);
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
        box.addView(versionLabel());
        scroll.addView(box);
        return scroll;
    }

    // ---------- Easter eggs ----------

    private TextView versionLabel() {
        String v = "";
        try { v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (PackageManager.NameNotFoundException ignored) {}
        TextView t = text("Versão " + v, 12, MUTED, false);
        t.setPadding(0, dp(10), 0, dp(14));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                long now = System.currentTimeMillis();
                versionTaps = now - lastTap < 600 ? versionTaps + 1 : 1;
                lastTap = now;
                if (versionTaps == 3) { versionTaps = 0; egg = 0; showEgg(); }
            }
        });
        return t;
    }

    /** Um segredo por versão, da mais nova para a mais antiga. */
    private void showEgg() {
        final String[][] eggs = {
                {"1.16.0 Pão de Mel", "🍯", "Mandou música, mandou mensagem: some em 12 dias, que nem pão de mel esquecido na gaveta."},
                {"1.15.0 Romeu e Julieta", "🧀", "Queijo com goiabada: música com bom acabamento."},
                {"1.13.0 Maçã do Amor", "🍎", "Um vídeo de cada vez, e a lista tem fim."},
                {"1.12.0 Olho de Sogra", "👀", "De olho no seu gosto, sem contar para ninguém."},
                {"1.11.0 Bem-casado", "💍", "Palavra apertadinha cabe em qualquer lugar."},
                {"1.10.0 Suspiro", "🤍", "De suspiro em suspiro, a mensagem chega."},
                {"1.8.0 Maria-mole", "☁️", "Papo mole também é bom."},
                {"1.7.0 Pé de Moleque", "🥜", "Crocante por fora, com conta na nuvem por dentro."},
                {"1.6.0 Pudim", "🍮", "O pudim treme, mas a música não para."},
                {"1.5.0 Leite Condensado", "🥛", "Amigo bom é doce: divide o fone e a playlist."},
                {"1.4.0 Quindim", "🟡", "Brilha igual música nova descoberta na internet."},
                {"1.3.0 Paçoca", "🥜", "Tente falar “Somora” com a boca cheia de paçoca."},
                {"1.2.0 Cocada", "🥥", "De celular em celular, o som se espalha."},
                {"1.1.0 Beijinho", "😘", "Um beijinho para quem ouve no modo aleatório."},
                {"1.0.0 Brigadeiro", "🍫", "Foi aqui que o sonho de um app grátis começou."}};
        final String[] e = eggs[egg % eggs.length];
        final FrameLayout stage = new FrameLayout(this);
        stage.setMinimumHeight(dp(260));
        TextView message = text(e[2], 16, WHITE, false);
        message.setGravity(Gravity.CENTER);
        message.setPadding(dp(24), dp(20), dp(24), dp(20));
        stage.addView(message, new FrameLayout.LayoutParams(-1, -1));
        for (int i = 0; i < 18; i++) { // chuva de doces
            TextView candy = text(e[1], 26, WHITE, false);
            stage.addView(candy, new FrameLayout.LayoutParams(-2, -2));
            candy.setTranslationX(dp(random.nextInt(260)));
            candy.setTranslationY(-dp(50));
            candy.animate().translationY(dp(320)).rotation(random.nextInt(720) - 360)
                    .setStartDelay(random.nextInt(1500)).setDuration(1500 + random.nextInt(1200));
        }
        new AlertDialog.Builder(this).setTitle(e[1] + "  " + e[0]).setView(stage)
                .setPositiveButton("Fechar", null)
                .setNeutralButton("Próximo doce", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { egg++; showEgg(); }
                }).show();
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
        for (int k = 0; k < SEGREDOS.length; k++) if (q.equals(SEGREDOS[k])) { search.setText(""); egg = k; showEgg(); q = ""; break; }
        visible.clear();
        for (Track t : base) if ((t.name + " " + t.artist).toLowerCase().contains(q)) visible.add(t);
        adapter.notifyDataSetChanged();

        boolean isSupport = page.equals("Nos apoie");
        boolean isPanel = page.equals("Rede") || page.equals("Chat") || page.equals("Conta") || page.equals("Ajustes");
        chips.setVisibility(group(page) >= 2 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < bottom.getChildCount(); i++)
            {
            TextView tab = (TextView) bottom.getChildAt(i);
            int color = i == (group(page) < 3 ? group(page) : 4) ? PURPLE : MUTED;
            tab.setTextColor(color);
            icon(tab, ICONES[i], color, 28, true);
        }
        boolean isList = !isSupport && !isPanel;
        support.setVisibility(isSupport ? View.VISIBLE : View.GONE);
        panelScroll.setVisibility(isPanel ? View.VISIBLE : View.GONE);
        header.setVisibility(isList ? View.VISIBLE : View.GONE);
        list.setVisibility(isList ? View.VISIBLE : View.GONE);
        if (isPanel && !(page.equals("Conta") && panelBox.findFocus() != null)) renderPanel(); // não apaga o que está sendo digitado
        action.setVisibility(page.equals("Músicas") || page.equals("Playlist") || page.equals("Online") ? View.VISIBLE : View.GONE);
        action.setText(page.equals("Playlist") ? "＋  Adicionar música atual"
                : page.equals("Online") ? (forYou ? "Ver músicas em alta" : "✨  Para você") : "＋  Importar músicas");
        empty.setVisibility(isList && visible.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(page.equals("Online") ? onlineStatus : q.length() > 0 ? "Nada encontrado."
                : page.equals("Músicas") ? "Sua biblioteca está vazia.\n\nPermita o acesso às músicas ou toque em “Importar músicas”."
                : page.equals("Favoritas") ? "Toque no ♡ de uma música para guardá-la aqui."
                : page.equals("Playlist") ? "Segure o dedo em uma música para colocá-la na playlist."
                : "As músicas que você tocar aparecem aqui.");
        for (int i = 0; i < nav.getChildCount(); i++) {
            View chip = nav.getChildAt(i);
            String name = (String) chip.getTag();
            chip.setVisibility(group(name) == group(page) ? View.VISIBLE : View.GONE);
            chip.setBackground(round(name.equals(page) ? PURPLE : PANEL, 22));
            ((TextView) chip).setTextColor(name.equals(page) ? Tema.sobre(PURPLE) : WHITE);
        }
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
                row.addView(text("", 18, WHITE, true), new LinearLayout.LayoutParams(dp(46), dp(46)));
                LinearLayout labels = column();
                labels.setPadding(dp(12), 0, 0, 0);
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
            cover((TextView) row.getChildAt(0), t);
            LinearLayout labels = (LinearLayout) row.getChildAt(1);
            TextView name = (TextView) labels.getChildAt(0);
            name.setText(t.name);
            boolean playing = current != null && current.uri.equals(t.uri);
            name.setTextColor(playing ? PURPLE : WHITE);
            int stars = prefs.getInt("nota:" + t.uri, 0);
            String note = prefs.getString("coment:" + t.uri, "");
            ((TextView) labels.getChildAt(1)).setText(t.artist + (stars > 0 ? "  ·  " + stars + "★" : "") + (note.length() > 0 ? "  ·  " + note : ""));
            TextView heart = (TextView) row.getChildAt(2);
            boolean fav = favorites.contains(t.uri);
            heart.setText(fav ? "♥" : "♡");
            heart.setTextColor(fav ? PURPLE : WHITE);
            heart.setContentDescription(fav ? "Remover das favoritas" : "Favoritar");
            heart.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { toggle(favorites, t.uri); learn(t, favorites.contains(t.uri) ? 3 : -3); keep(t); save(); refresh(); }
            });
            row.setPadding(0, dp(4), 0, dp(4));
            return row;
        }
    }

    private void trackMenu(final Track t) {
        final boolean inList = playlist.contains(t.uri);
        new AlertDialog.Builder(this).setTitle(t.name)
                .setItems(new String[]{inList ? "Remover da playlist" : "Adicionar à playlist", "Compartilhar música",
                        "Dar nota e comentar", offeredList().contains(t.uri) ? "Parar de oferecer na rede" : "Oferecer na rede",
                        isOnline(t) ? "Baixar para ouvir sem internet" : "Sobre o arquivo"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == 1) { share(t); return; }
                        if (which == 2) { review(t); return; }
                        if (which == 3) { offer(t); return; }
                        if (which == 4) {
                            if (isOnline(t)) downloadOnline(t); else toast("Essa música já está no seu aparelho");
                            return;
                        }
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
        final List<String> tastes = forYou && q.length() == 0 ? topGenres() : new ArrayList<String>();
        if (forYou && q.length() == 0 && tastes.isEmpty()) toast("Toque e favorite músicas do Online para eu conhecer seu gosto");
        online.clear();
        onlineStatus = "Carregando...";
        refresh();
        new Thread() {
            @Override public void run() {
                final ArrayList<Track> found = new ArrayList<>();
                String error = null;
                try {
                    JSONArray data = new JSONArray();
                    if (q.length() > 0) data = getJson(API + "search?query=" + Uri.encode(q) + "&app_name=Somora&limit=50").getJSONArray("data");
                    else if (tastes.isEmpty()) data = getJson(API + "trending?app_name=Somora&limit=50").getJSONArray("data");
                    else for (String genre : tastes) { // mistura os gêneros favoritos com um pouco de novidade
                        JSONArray part = getJson(API + "trending?app_name=Somora&limit=20&genre=" + Uri.encode(genre)).getJSONArray("data");
                        for (int i = 0; i < part.length(); i++) data.put(part.getJSONObject(i));
                    }
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject o = data.getJSONObject(i);
                        JSONObject access = o.optJSONObject("access");
                        // pula faixas bloqueadas ou pagas
                        if (!o.optBoolean("is_streamable", true) || (access != null && !access.optBoolean("stream", true))) continue;
                        JSONObject user = o.optJSONObject("user");
                        String genre = o.optString("genre", "");
                        if (genre.length() > 0) prefs.edit().putString("genero:" + API + Uri.encode(o.getString("id")) + "/stream?app_name=Somora", genre).apply();
                        found.add(new Track(API + Uri.encode(o.getString("id")) + "/stream?app_name=Somora",
                                o.optString("title", "Sem título"), user == null ? "Audius" : user.optString("name", "Audius")));
                    }
                } catch (Exception e) {
                    error = "Não foi possível acessar o Audius.\nVerifique a internet e toque na aba Online de novo.";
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

    private static JSONObject getJson(String url) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        try {
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            if (c.getResponseCode() != 200) throw new java.io.IOException();
            java.io.ByteArrayOutputStream body = new java.io.ByteArrayOutputStream();
            try (java.io.InputStream in = c.getInputStream()) {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) > 0) body.write(b, 0, n);
            }
            return new JSONObject(body.toString("UTF-8"));
        } finally { c.disconnect(); }
    }

    // Recomendação: conta no próprio aparelho quais gêneros você mais ouve.
    private void learn(Track t, int points) {
        String genre = prefs.getString("genero:" + t.uri, null);
        if (genre == null) return;
        prefs.edit().putInt("gosto:" + genre, Math.max(0, prefs.getInt("gosto:" + genre, 0) + points)).apply();
    }

    private List<String> topGenres() {
        final ArrayList<Map.Entry<String, ?>> all = new ArrayList<Map.Entry<String, ?>>();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet())
            if (e.getKey().startsWith("gosto:") && (Integer) e.getValue() > 0) all.add(e);
        Collections.sort(all, new Comparator<Map.Entry<String, ?>>() {
            @Override public int compare(Map.Entry<String, ?> a, Map.Entry<String, ?> b) { return (Integer) b.getValue() - (Integer) a.getValue(); }
        });
        ArrayList<String> out = new ArrayList<>();
        for (int i = 0; i < all.size() && i < 3; i++) out.add(all.get(i).getKey().substring(6));
        return out;
    }

    /** Só baixa o que o artista liberou no Audius, no arquivo que ele publicou. */
    private void downloadOnline(final Track t) {
        if (!downloading.add(t.uri)) return;
        toast("Verificando...");
        new Thread() {
            @Override public void run() {
                String saved = null, problem = "O download falhou";
                Uri pending = null;
                java.io.File file = null;
                java.net.HttpURLConnection c = null;
                try {
                    JSONObject o = getJson(t.uri.substring(0, t.uri.indexOf("/stream")) + "?app_name=Somora").getJSONObject("data");
                    JSONObject d = o.optJSONObject("download");
                    if (!o.optBoolean("is_downloadable") || d == null || !d.optString("url").startsWith("https://")) {
                        problem = "O artista não liberou o download desta música";
                        throw new java.io.IOException();
                    }
                    c = (java.net.HttpURLConnection) new java.net.URL(d.getString("url")).openConnection();
                    c.setConnectTimeout(10000);
                    c.setReadTimeout(30000);
                    if (c.getResponseCode() != 200) throw new java.io.IOException();
                    String type = c.getContentType() == null ? "audio/mpeg" : c.getContentType().split(";")[0].trim();
                    String ext = type.contains("wav") ? ".wav" : type.contains("flac") ? ".flac" : type.contains("mp4") ? ".m4a" : ".mp3";
                    if (!type.startsWith("audio/")) type = "audio/mpeg";
                    String name = t.name.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
                    if (name.length() > 60) name = name.substring(0, 60);
                    name = (name.length() == 0 ? "musica" : name) + "-" + System.currentTimeMillis() + ext;
                    java.io.OutputStream out;
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues v = new ContentValues();
                        v.put(MediaStore.Audio.Media.DISPLAY_NAME, name);
                        v.put(MediaStore.Audio.Media.MIME_TYPE, type);
                        v.put("relative_path", "Music/Somora");
                        pending = getContentResolver().insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, v);
                        out = getContentResolver().openOutputStream(pending);
                    } else {
                        file = new java.io.File(getExternalFilesDir(null), name);
                        out = new java.io.FileOutputStream(file);
                    }
                    long total = 0;
                    try (java.io.InputStream in = c.getInputStream(); java.io.OutputStream o2 = out) {
                        byte[] b = new byte[32768];
                        int n;
                        while ((n = in.read(b)) > 0) {
                            if ((total += n) > 200L * 1024 * 1024) throw new java.io.IOException();
                            o2.write(b, 0, n);
                        }
                    }
                    if (total == 0 || (c.getContentLength() > 0 && total != c.getContentLength())) throw new java.io.IOException();
                    saved = (pending != null ? pending : Uri.fromFile(file)).toString();
                } catch (Exception e) { // apaga o arquivo pela metade
                    if (pending != null) getContentResolver().delete(pending, null, null);
                    if (file != null) file.delete();
                } finally {
                    if (c != null) c.disconnect();
                }
                final String uri = saved, message = problem;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        downloading.remove(t.uri);
                        if (uri == null) { toast(message); return; }
                        imported.add(new Track(uri, t.name, t.artist));
                        save();
                        scanDevice();
                        refresh();
                        toast("Baixada! Está em Músicas");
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
            @Override public void malha(Malha.Msg m) { arrived(m); }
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
        if (page.equals("Conta")) renderAccount();
        else if (page.equals("Ajustes")) renderSettings();
        else if (page.equals("Chat")) renderChat();
        else renderNetwork();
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
        TextView b = text(label, 14, Tema.sobre(PURPLE), true);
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
            panelButton("Ajustes", new View.OnClickListener() { @Override public void onClick(View v) { open("Ajustes"); } });
            panelButton("Sair", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (!conta.token().isEmpty()) cloud("/sair", null, null);
                    leave();
                }
            });
            if (!conta.token().isEmpty()) panelButton("Apagar minha conta", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this).setTitle("Apagar a conta do servidor?")
                            .setMessage("Essa ação não pode ser desfeita.").setNegativeButton("Cancelar", null)
                            .setPositiveButton("Apagar", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface d, int w) { cloud("/apagar", null, null); }
                            }).show();
                }
            });
            return;
        }
        if (!getString(R.string.servidor).isEmpty()) { renderCloudLogin(); return; }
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
                paintBrand();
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

    private void leave() {
        stopNetwork();
        conta.sair();
        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }

    private void renderCloudLogin() {
        paragraph(panelBox, "Entrar ou criar conta", 18, WHITE, true);
        paragraph(panelBox, "Sua conta fica no servidor do Somora. A senha não é enviada, só um código derivado dela.", 13, MUTED, false);
        final EditText name = field("Nome de usuário", false), pass = field("Senha (mínimo 8 caracteres)", true);
        panelBox.addView(name);
        panelBox.addView(pass);
        for (final String route : new String[]{"/entrar", "/criar"}) {
            panelButton(route.equals("/entrar") ? "Entrar" : "Criar conta", new View.OnClickListener() {
                @Override public void onClick(View v) {
                    String n = name.getText().toString().trim().toLowerCase(Locale.US), s = pass.getText().toString();
                    if (n.length() < 3 || s.length() < 8) { toast("Nome com 3 ou mais letras e senha com 8 ou mais"); return; }
                    cloud(route, n, s);
                }
            });
        }
    }

    private void cloud(final String route, final String name, final String password) {
        final String server = getString(R.string.servidor), token = conta.token();
        if (name != null) toast("Conectando...");
        new Thread() {
            @Override public void run() {
                JSONObject answer = null;
                String error = null;
                try {
                    JSONObject body = new JSONObject();
                    if (name != null) body.put("nome", name).put("chave", Nuvem.chave(name, password));
                    else body.put("token", token);
                    answer = Nuvem.pedir(server, route, body);
                } catch (java.net.UnknownHostException e) { error = "Sem internet ou servidor fora do ar";
                } catch (Exception e) { error = e.getMessage(); }
                final JSONObject ok = answer;
                final String problem = error;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (route.equals("/sair")) return;
                        if (ok == null) { toast(problem != null ? problem : "Não foi possível conectar"); return; }
                        if (route.equals("/apagar")) { toast("Conta apagada"); leave(); return; }
                        conta.entrouNaNuvem(ok.optString("nome"), ok.optString("token"));
                        paintBrand();
                        if (page.equals("Conta")) renderPanel();
                    }
                });
            }
        }.start();
    }

    /** Modo disco: o fundo troca de cor por alguns segundos. */
    private void disco() {
        toast("🪩 Modo disco!");
        final long fim = System.currentTimeMillis() + 6000;
        final float[] hsv = {0, 0.45f, 0.28f};
        handler.post(new Runnable() {
            @Override public void run() {
                if (System.currentTimeMillis() > fim) { screen.setBackgroundColor(BG); return; }
                hsv[0] = (hsv[0] + 18) % 360;
                screen.setBackgroundColor(Color.HSVToColor(hsv));
                handler.postDelayed(this, 90);
            }
        });
    }

    private void toggleRow(final String label, final String desc, final String key, boolean padrao) {
        final boolean on = prefs.getBoolean(key, padrao);
        LinearLayout row = column();
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(round(PANEL, 14));
        row.addView(text(label + "   " + (on ? "● ligado" : "○ desligado"), 15, on ? PURPLE : WHITE, true));
        row.addView(text(desc, 12, MUTED, false));
        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { prefs.edit().putBoolean(key, !on).apply(); renderPanel(); }
        });
        panelBox.addView(row, margins(-1, 0, 4, 0, 8));
    }

    private void renderSettings() {
        panelBox.addView(text("Ajustes", 30, WHITE, true));
        paragraph(panelBox, "Cor do app", 13, MUTED, true);
        LinearLayout cores = new LinearLayout(this);
        for (int i = 0; i < Tema.ACENTOS.length; i++) {
            final int idx = i;
            TextView b = text(Tema.NOMES[i], 13, Tema.sobre(Tema.ACENTOS[i]), true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(4), dp(11), dp(4), dp(11));
            b.setBackground(round(Tema.ACENTOS[i], 12));
            if (prefs.getInt("tema", 0) == i) b.setText("✓ " + Tema.NOMES[i]);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { prefs.edit().putInt("tema", idx).apply(); recreate(); }
            });
            cores.addView(b, margins2(0, 0, 4, 0));
        }
        panelBox.addView(cores, margins(-1, 0, 4, 0, 12));
        toggleRow("Continuar tocando em segundo plano", "A música segue com a tela apagada ou em outro app.", "bg", true);
        toggleRow("Pausar ao desconectar o fone", "Evita o som sair no alto-falante de repente.", "fone", true);
        panelButton("Temporizador para dormir", new View.OnClickListener() { @Override public void onClick(View v) { sleepTimer(); } });
        if (Build.VERSION.SDK_INT >= 23) panelButton("Não deixar o Android parar a música", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                catch (Exception e) { toast("Abra as configurações de bateria do app"); }
            }
        });
        panelButton("Vídeos curtos (TikTok)", new View.OnClickListener() {
            @Override public void onClick(View v) { pause(); startActivity(new Intent(MainActivity.this, VideosActivity.class)); }
        });
        panelButton("Esquecer meu gosto musical", new View.OnClickListener() {
            @Override public void onClick(View v) {
                SharedPreferences.Editor ed = prefs.edit();
                for (String k : new ArrayList<>(prefs.getAll().keySet())) if (k.startsWith("gosto:") || k.startsWith("genero:")) ed.remove(k);
                ed.apply();
                toast("Pronto, comecei do zero");
            }
        });
        panelButton("Limpar músicas recentes", new View.OnClickListener() {
            @Override public void onClick(View v) { recent.clear(); save(); toast("Recentes limpas"); }
        });
        panelBox.addView(versionLabel());
        paragraph(panelBox, "Dica: toque 3 vezes na versão. Toque 5 vezes em SOMORA. Digite o nome de um doce na busca.", 12, MUTED, false);
    }

    private LinearLayout.LayoutParams margins2(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    @Override protected void onStop() {
        super.onStop();
        if (prefs != null && !prefs.getBoolean("bg", true) && isPlaying()) { resumeAfterFocus = false; pause(); }
    }

    // Temporizador para dormir
    private final Runnable sleep = new Runnable() {
        @Override public void run() { resumeAfterFocus = false; pause(); toast("Temporizador: música pausada"); }
    };

    private void sleepTimer() {
        final int[] minutes = {0, 15, 30, 60};
        new AlertDialog.Builder(this).setTitle("Parar a música em")
                .setItems(new String[]{"Desligar temporizador", "15 minutos", "30 minutos", "1 hora"}, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        handler.removeCallbacks(sleep);
                        if (minutes[i] > 0) handler.postDelayed(sleep, minutes[i] * 60000L);
                        toast(minutes[i] > 0 ? "Temporizador ligado" : "Temporizador desligado");
                    }
                }).show();
    }

    private final Malha mesh = new Malha();
    private volatile javax.crypto.spec.SecretKeySpec groupKey;
    private Azul blue;
    private final Runnable relay = new Runnable() {
        @Override public void run() {
            if (rede.ativa()) rede.repassar(mesh.paraRepassar());
            handler.postDelayed(this, 5000);
        }
    };

    /** Chamado pelas threads de Wi-Fi e Bluetooth. */
    private void arrived(final Malha.Msg m) {
        if (mesh.receber(m)) runOnUiThread(new Runnable() {
            @Override public void run() { addMessage(m.autor, Malha.abrir(m.corpo, groupKey)); }
        });
    }

    private void addMessage(String who, String what) {
        if (what == null) return; // é de outro grupo: só repassamos
        messages.add(who + ": " + what);
        while (messages.size() > 100) messages.remove(0);
        if (page.equals("Chat")) renderPanel();
    }

    private boolean bluetoothAllowed() {
        return Build.VERSION.SDK_INT < 31 || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
    }

    private void startBluetooth() {
        if (!bluetoothAllowed()) { requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 12); return; }
        if (blue == null) blue = new Azul(mesh, new Azul.Chegada() {
            @Override public void chegou(Malha.Msg m) { arrived(m); }
        });
        toast(blue.ligar() ? "Bluetooth na malha" : "Ligue o Bluetooth para usar a malha");
    }

    private void stopNetwork() {
        rede.desligar();
        if (blue != null) { blue.desligar(); blue = null; }
        updateService();
    }

    private void updateService() {
        boolean needed = isPlaying() || rede.ativa() || blue != null || (current != null && player != null);
        Servico.atualizar(this, needed, current == null ? "Malha ligada" : current.name);
    }

    void comando(String action) {
        if (action.equals("tocar")) togglePlay();
        else if (action.equals("proxima")) next(false);
        else previous();
    }

    private void renderChat() {
        if (!conta.logado()) {
            paragraph(panelBox, "Entre na sua conta para conversar.", 14, MUTED, false);
            panelButton("Ir para Conta", new View.OnClickListener() {
                @Override public void onClick(View v) { open("Conta"); }
            });
            return;
        }
        paragraph(panelBox, "Malha por perto: as mensagens pulam entre celulares pareados por Bluetooth ou no mesmo Wi-Fi, por até " + Malha.PULOS + " pulos.", 13, MUTED, false);
        panelButton(rede.ativa() || blue != null ? "Desligar a malha" : "Ligar a malha", new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (rede.ativa() || blue != null) stopNetwork();
                else {
                    try { offeredList(); rede.ligar(source()); } catch (Exception e) { toast("Wi-Fi indisponível"); }
                    startBluetooth();
                    updateService();
                }
                renderPanel();
            }
        });
        if (rede.ativa() && blue == null) panelButton("Ativar Bluetooth na malha", new View.OnClickListener() {
            @Override public void onClick(View v) { startBluetooth(); updateService(); renderPanel(); }
        });
        panelButton(groupKey == null ? "Definir senha do grupo" : "Trocar senha do grupo", new View.OnClickListener() {
            @Override public void onClick(View v) {
                final EditText pass = field("Mesma senha para todo o grupo", true);
                new AlertDialog.Builder(MainActivity.this).setTitle("Senha do grupo").setView(pass)
                        .setPositiveButton("Usar", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                try {
                                    String s = pass.getText().toString();
                                    groupKey = s.isEmpty() ? null : Malha.chave(s);
                                } catch (Exception e) { toast("Não foi possível usar a senha"); }
                                renderPanel();
                            }
                        }).show();
            }
        });
        paragraph(panelBox, groupKey == null ? "Sem senha: qualquer pessoa na malha pode ler." : "🔒 Com senha: quem só repassa não lê.", 13, WHITE, false);
        for (String m : messages) paragraph(panelBox, m, 15, WHITE, false);
        final EditText input = field("Mensagem", false);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(Malha.LETRAS)});
        input.setText(draft);
        final TextView counter = text(draft.length() + "/" + Malha.LETRAS, 12, MUTED, false);
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                draft = s.toString();
                counter.setText(draft.length() + "/" + Malha.LETRAS);
            }
            public void afterTextChanged(Editable s) {}
        });
        panelBox.addView(input);
        panelBox.addView(counter);
        panelButton("Enviar", new View.OnClickListener() {
            @Override public void onClick(View v) {
                String text = draft.trim();
                if (text.isEmpty()) return;
                if (!rede.ativa() && blue == null) { toast("Ligue a malha primeiro"); return; }
                try {
                    mesh.criar(conta.nome(), Malha.empacotar(text, groupKey));
                    draft = "";
                    addMessage(conta.nome(), text);
                } catch (Exception e) { toast("Não foi possível enviar"); }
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
        bigArtist.setText(t.artist);
        paintNowPlaying();
        miniProgress.setProgress(0);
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
                    learn(t, 1);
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
        setPlayIcon("⏸︎");
        updateService();
    }

    private boolean isPlaying() { return player != null && prepared && player.isPlaying(); }

    private void pause() {
        if (isPlaying()) player.pause();
        setPlayIcon("▶︎");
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
        setPlayIcon("▶︎");
    }

    // O botão voltar não interrompe a música.
    @Override public void onBackPressed() {
        if (fullPlayer.getVisibility() == View.VISIBLE) fullPlayer.setVisibility(View.GONE);
        else if (!page.equals(PAGES[0])) { page = PAGES[0]; refresh(); }
        else if (isPlaying() || rede.ativa() || blue != null) moveTaskToBack(true);
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (rede == null) { super.onDestroy(); return; } // fechou antes de montar (sem conta)
        handler.removeCallbacks(tick);
        handler.removeCallbacks(sleep);
        handler.removeCallbacks(relay);
        if (blue != null) blue.desligar();
        Servico.app = null;
        Servico.atualizar(this, false, "");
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

    /** Ícone desenhado, na cor e no tamanho pedidos. */
    private void icon(TextView v, String name, int color, int size, boolean top) {
        android.graphics.drawable.Drawable d = getDrawable(getResources().getIdentifier("ic_" + name, "drawable", getPackageName())).mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(size), dp(size));
        v.setCompoundDrawables(null, d, null, null);
        v.setGravity(Gravity.CENTER);
    }

    /** Resposta visual ao toque. */
    private void ripple(View v) {
        android.util.TypedValue out = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true);
        v.setBackgroundResource(out.resourceId);
    }

    private void welcome() {
        if (prefs.getBoolean("boas_vindas", false)) return;
        prefs.edit().putBoolean("boas_vindas", true).apply();
        new AlertDialog.Builder(this).setTitle("Bem-vindo ao Somora")
                .setMessage("Músicas: as do seu celular.\nOnline: artistas do Audius.\nVídeos: os links do TikTok que você guardar.\n\nSegure o dedo em uma música para ver mais opções.")
                .setPositiveButton("Começar", null).show();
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
        String name = symbol.startsWith("⏮") ? "anterior" : symbol.startsWith("⏭") ? "proxima" : symbol.startsWith("▶") ? "tocar" : null;
        if (name != null) { t.setText(""); t.setTextSize(1); icon(t, name, WHITE, name.equals("tocar") ? 40 : 30, true); }
        else if (label.equals("Ordem aleatória") || label.equals("Repetir")) { t.setText(""); t.setTextSize(1); }
        ripple(t);
        bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }
}
