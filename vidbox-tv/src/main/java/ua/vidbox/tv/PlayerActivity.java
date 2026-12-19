package ua.vidbox.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.CaptionStyleCompat;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.SubtitleView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Плеєр під пульт. Спершу грає сам файл (ExoPlayer: MKV, MP4, HEVC, AV1 — якщо телевізор уміє);
 * що телевізор не тягне — просить у Хати MP4-копію або потік, перекодований на льоту.
 * Позиція йде на VidBox кожні 10 с, тож «продовжити» працює й на телефоні, й на сайті.
 */
public class PlayerActivity extends Activity {

    private ExoPlayer player;
    private PlayerView view;
    private final Prefs prefs = App.app.prefs;
    private final Api api = App.app.api;

    // черга
    private List<String> ids = new ArrayList<>();
    private Video v;

    // джерело: raw — оригінал, copy — MP4-копія з Хати, live — перекодування на льоту
    private String source = "raw";
    private int liveH;
    private long offset;           // з якої мілісекунди файлу почався потік live
    private List<ExtSub> extSubs = new ArrayList<>();
    private boolean preparing;     // Хата робить MP4-копію
    private String quality;
    private int resize = AspectRatioFrameLayout.RESIZE_MODE_FIT;
    private boolean subsChosenByUser;

    // облік перегляду (як на сайті)
    private String sid;
    private Double watchStart;
    private double watched;
    private Double watchLast;
    private long lastPing;
    private boolean ended;

    // інтерфейс
    private FrameLayout root;
    private View top, bottom;
    private TextView title, sub, timeL, timeR, hints, center, bubble, notice, nextBox, errorText;
    private LinearLayout errorBox;
    private Bar bar;
    private ProgressBar spinner;
    private boolean controls = true;
    private long touched;

    // перемотка утриманням
    private boolean scrubbing;
    private long scrubTarget;
    private int bubbleSec;
    private long bubbleAt;

    // наступне
    private int countdown = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        quality = prefs.quality();
        ArrayList<String> got = getIntent().getStringArrayListExtra("ids");
        if (got != null) ids = got;
        Video first = App.app.video(getIntent().getStringExtra("id"));
        buildUi();
        buildPlayer();
        if (first == null) {
            finish();
            return;
        }
        startVideo(first, getIntent().getBooleanExtra("fromStart", false), null);
        tick.run();
    }

    // ── каркас ──
    private void buildUi() {
        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new PlayerView(this);
        view.setUseController(false);
        view.setKeepContentOnPlayerReset(true);
        view.setShutterBackgroundColor(Color.BLACK);
        view.setFocusable(false);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        styleSubs();

        // верх: назва
        LinearLayout t = Ui.vbox(this);
        t.setPadding(Ui.u(48), Ui.u(26), Ui.u(48), Ui.u(50));
        t.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xCC000000, 0x00000000}));
        title = Ui.title(this, "", 24);
        title.setTextColor(Color.WHITE);
        Ui.oneLine(title);
        t.addView(title);
        sub = Ui.monoText(this, "", 13, 0xFFB8C2D3);
        Ui.oneLine(sub);
        t.addView(sub, Ui.lin(-1, -2, 0, Ui.u(8), 0, 0));
        top = t;
        root.addView(t, Ui.frame(-1, -2, Gravity.TOP));

        // низ: смуга і час
        LinearLayout bt = Ui.vbox(this);
        bt.setPadding(Ui.u(48), Ui.u(60), Ui.u(48), Ui.u(22));
        bt.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE0000000, 0x00000000}));
        bar = new Bar(this);
        bt.addView(bar, Ui.lin(-1, Ui.u(22)));
        LinearLayout times = Ui.hbox(this);
        timeL = Ui.monoText(this, "", 15, Color.WHITE);
        times.addView(timeL, new LinearLayout.LayoutParams(0, -2, 1));
        timeR = Ui.monoText(this, "", 15, 0xFFB8C2D3);
        times.addView(timeR);
        bt.addView(times, Ui.lin(-1, -2, 0, Ui.u(6), 0, 0));
        hints = Ui.text(this, "OK — пауза   ◀ ▶ — перемотка (утримуйте)   ▼ — субтитри, звук, якість   Back — вийти", 12, 0xFF8E99AD);
        Ui.oneLine(hints);
        bt.addView(hints, Ui.lin(-1, -2, 0, Ui.u(10), 0, 0));
        bottom = bt;
        root.addView(bt, Ui.frame(-1, -2, Gravity.BOTTOM));

        center = Ui.text(this, "❚❚", 54, Color.WHITE);
        center.setGravity(Gravity.CENTER);
        center.setBackground(Ui.round(0x88000000, 60));
        center.setVisibility(View.GONE);
        root.addView(center, Ui.frame(Ui.u(120), Ui.u(120), Gravity.CENTER));

        bubble = Ui.monoText(this, "", 22, Color.WHITE);
        bubble.setBackground(Ui.round(0x99000000, 14));
        bubble.setPadding(Ui.u(18), Ui.u(10), Ui.u(18), Ui.u(10));
        bubble.setVisibility(View.GONE);
        root.addView(bubble, Ui.frame(-2, -2, Gravity.CENTER));

        spinner = new ProgressBar(this);
        spinner.setIndeterminate(true);
        root.addView(spinner, Ui.frame(Ui.u(56), Ui.u(56), Gravity.CENTER));

        notice = Ui.text(this, "", 15, Color.WHITE);
        notice.setBackground(Ui.round(0xCC141922, 12));
        notice.setPadding(Ui.u(18), Ui.u(12), Ui.u(18), Ui.u(12));
        notice.setVisibility(View.GONE);
        FrameLayout.LayoutParams np = Ui.frame(-2, -2, Gravity.TOP | Gravity.END);
        np.setMargins(0, Ui.u(30), Ui.u(40), 0);
        root.addView(notice, np);

        nextBox = Ui.text(this, "", 16, Color.WHITE);
        nextBox.setBackground(Ui.outline(0xE6141922, Ui.pal.acc, 2, 14));
        nextBox.setPadding(Ui.u(20), Ui.u(14), Ui.u(20), Ui.u(14));
        nextBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams xp = Ui.frame(Ui.u(380), -2, Gravity.BOTTOM | Gravity.END);
        xp.setMargins(0, 0, Ui.u(48), Ui.u(130));
        root.addView(nextBox, xp);

        errorBox = Ui.vbox(this);
        errorBox.setGravity(Gravity.CENTER_HORIZONTAL);
        errorBox.setBackground(Ui.round(0xEE141922, 16));
        errorBox.setPadding(Ui.u(30), Ui.u(24), Ui.u(30), Ui.u(24));
        errorText = Ui.text(this, "", 16, Color.WHITE);
        errorText.setGravity(Gravity.CENTER);
        errorBox.addView(errorText, Ui.lin(Ui.u(520), -2));
        LinearLayout eb = Ui.hbox(this);
        eb.setGravity(Gravity.CENTER);
        eb.addView(Ui.button(this, "Спробувати ще", x -> retry()), Ui.lin(-2, -2, 0, Ui.u(18), Ui.u(12), 0));
        eb.addView(Ui.button(this, "Через Хату 720p", x -> {
            hideError();
            playLive(fitH(720), absPos());
        }), Ui.lin(-2, -2, 0, Ui.u(18), Ui.u(12), 0));
        eb.addView(Ui.button(this, "Вийти", x -> finish()), Ui.lin(-2, -2, 0, Ui.u(18), 0, 0));
        errorBox.addView(eb);
        errorBox.setVisibility(View.GONE);
        root.addView(errorBox, Ui.frame(-2, -2, Gravity.CENTER));

        setContentView(root);
    }

    /** Субтитри: великі, білі з чорним контуром — читаються з дивана. */
    private void styleSubs() {
        SubtitleView s = view.getSubtitleView();
        if (s == null) return;
        s.setStyle(new CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT,
                CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null));
        float[] k = {1.0f, 1.25f, 1.5f};
        s.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * k[Math.max(0, Math.min(2, prefs.subsSize()))]);
        s.setApplyEmbeddedFontSizes(false);
        s.setApplyEmbeddedStyles(false);
        s.setBottomPaddingFraction(0.06f);
    }

    private void buildPlayer() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(30000)
                .setAllowCrossProtocolRedirects(true)
                .setUserAgent("VidBox-TV");
        String cookie = api.cookie();
        if (cookie != null) {
            Map<String, String> h = new HashMap<>();
            h.put("Cookie", cookie);
            http.setDefaultRequestProperties(h);
        }
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this).setEnableDecoderFallback(true);
        // пам'яті в телевізора мало: буфер обмежений і за часом, і за обсягом
        DefaultLoadControl load = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 40_000, 1_500, 3_000)
                .setTargetBufferBytes(48 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build();
        player = new ExoPlayer.Builder(this, renderers)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http)))
                .setLoadControl(load)
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build();
        TrackSelectionParameters.Builder tp = player.getTrackSelectionParameters().buildUpon()
                .setPreferredTextLanguages("uk", "ukr", "en", "eng")
                .setSelectUndeterminedTextLanguage(true)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, prefs.subsOff());
        player.setTrackSelectionParameters(tp.build());
        player.addListener(listener);
        view.setPlayer(player);
    }

    // ── відео ──
    private Video next() {
        int i = ids.indexOf(v.id);
        if (i < 0 || i + 1 >= ids.size()) return null;
        return App.app.video(ids.get(i + 1));
    }

    private int indexInQueue() {
        return ids.indexOf(v.id);
    }

    private void startVideo(Video nv, boolean fromStart, Double at) {
        v = nv;
        sid = UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        watchStart = null;
        watched = 0;
        watchLast = null;
        lastPing = 0;
        ended = false;
        countdown = -1;
        preparing = false;
        nextBox.setVisibility(View.GONE);
        hideError();
        extSubs = new ArrayList<>();
        source = "raw";
        offset = 0;

        title.setText(v.ep > 0 ? "Серія " + v.ep + (v.epTitle.isEmpty() ? "" : " · " + v.epTitle) : v.title);
        updateSub();
        poke();

        Library lib = App.app.lib;
        boolean resume = lib == null || lib.resume;
        double startAt = at != null ? at : !fromStart && v.resumable(resume) ? v.pos : 0;
        if (startAt > 0 && at == null) {
            showNotice("Продовжую з " + Ui.dur(startAt) + "   ·   0 — з початку");
        }
        final long ms = (long) (startAt * 1000);
        final String id = v.id;
        spinner.setVisibility(View.VISIBLE);
        // спершу дізнаємось про субтитри-файли (ШІ тощо), щоб не перезапускати відео заради них
        App.bg(this, () -> api.extSubs(id), list -> {
            if (!id.equals(v.id)) return;
            extSubs = list;
            open(ms);
        }, e -> {
            if (!id.equals(v.id)) return;
            open(ms);
        });
    }

    private void updateSub() {
        StringBuilder s = new StringBuilder();
        if (v.ep > 0) s.append(v.series());
        else s.append(v.shortFolder());
        int qi = indexInQueue();
        if (ids.size() > 1 && qi >= 0) s.append("   ·   ").append(qi + 1).append(" з ").append(ids.size());
        String r = v.res();
        switch (source) {
            case "live":
                s.append("   ·   ").append(liveH).append("p, Хата перекодовує");
                break;
            case "copy":
                s.append("   ·   MP4-копія");
                break;
            default:
                if (!r.isEmpty()) s.append("   ·   ").append(r);
                if (!v.vc.isEmpty()) s.append(" ").append(v.vc.toUpperCase(Locale.ROOT));
        }
        sub.setText(s.toString());
    }

    private boolean ffmpeg() {
        Library l = App.app.lib;
        return l == null || l.ffmpeg;
    }

    /** Що грати: оригінал чи потік з Хати — за вибором якості й можливостями телевізора. */
    private void open(long atMs) {
        int src = v.resKey();
        int pick;
        switch (quality) {
            case "orig":
                pick = 0;
                break;
            case "1080":
            case "720":
            case "480": {
                int q = Integer.parseInt(quality);
                pick = ffmpeg() && (src == 0 || src > q) ? q : 0;
                break;
            }
            default:     // авто
                if (!ffmpeg()) pick = 0;
                else if (!hwDecode(v.vc)) pick = 1080;
                else if (src > 1080) pick = 1080;
                else pick = 0;
        }
        if (pick > 0) playLive(fitH(pick), atMs);
        else playRaw(atMs);
    }

    private void load(String url, long startMs) {
        List<MediaItem.SubtitleConfiguration> subs = new ArrayList<>();
        double shift = "live".equals(source) && offset > 0 ? offset / 1000.0 : 0;
        for (ExtSub s : extSubs) {
            String lang = s.lang.isEmpty() ? (s.ai ? "uk" : null) : s.lang;
            subs.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(api.subUrl(v, s.n, shift)))
                    .setMimeType(MimeTypes.TEXT_VTT)
                    .setId("ext" + s.n)
                    .setLanguage(lang)
                    .setLabel(s.ai ? "Українські (ШІ)" : s.label.isEmpty() ? null : s.label)
                    .setSelectionFlags(s.ai ? C.SELECTION_FLAG_DEFAULT : 0)
                    .build());
        }
        MediaItem item = new MediaItem.Builder().setUri(url).setMediaId(v.id)
                .setSubtitleConfigurations(subs)
                .setMediaMetadata(new MediaMetadata.Builder().setTitle(v.title).build())
                .build();
        player.setMediaItem(item, Math.max(0, startMs));
        player.prepare();
        player.setPlayWhenReady(true);
        updateSub();
    }

    private void playRaw(long atMs) {
        source = "raw";
        load(api.streamUrl(v, true), atMs);
    }

    private void playCopy(long atMs) {
        source = "copy";
        load(api.streamUrl(v, false), atMs);
    }

    /** Потік потрібної висоти з Хати; перемотка — новий потік з іншого місця. */
    private void playLive(int h, long atMs) {
        source = "live";
        liveH = h;
        long max = Math.max(0, (long) (v.dur * 1000) - 1000);
        offset = Math.max(0, Math.min(atMs, max));
        load(api.liveUrl(v, h, offset / 1000.0), 0);
    }

    private int fitH(int want) {
        int src = v.resKey();
        if (src <= 0) return want;
        for (int h : new int[]{1080, 720, 480}) {
            if (h <= want && h <= Math.max(src, 480)) return h;
        }
        return 480;
    }

    /** Телевізор не тягне файл → MP4-копія, якщо вже є, інакше потік на льоту, а в крайньому разі — готуємо копію. */
    private void fallback(String reason) {
        long at = absPos();
        if ("raw".equals(source) && (v.ready || ffmpeg())) {
            player.stop();
            if (v.ready) playCopy(at);
            else playLive(fitH(1080), at);
            showNotice("Телевізор не тягне цей файл (" + reason + ") — граю через Хату");
            return;
        }
        if ("live".equals(source) && liveH > 720) {
            player.stop();
            playLive(720, at);
            showNotice("Пробую 720p");
            return;
        }
        if ("copy".equals(source) || preparing || !ffmpeg()) {
            showError("Не вдалося відтворити відео (" + reason + ").");
            return;
        }
        player.stop();
        preparing = true;
        spinner.setVisibility(View.VISIBLE);
        showNotice("Хата готує MP4-копію…");
        final String id = v.id;
        App.bg(this, () -> api.prepare(id, !v.prep), st -> pollPrepare(id, st, at), e -> {
            preparing = false;
            showError("Не вдалося підготувати відео: " + e.getMessage());
        });
    }

    private void pollPrepare(String id, JSONObject st, long at) {
        if (!id.equals(v.id)) return;
        String state = st.optString("state", "none");
        if ("ready".equals(state)) {
            preparing = false;
            v.ready = true;
            playCopy(at);
            return;
        }
        if ("error".equals(state)) {
            preparing = false;
            String err = st.optString("error");
            showError(err.isEmpty() ? "ffmpeg не зміг перекодувати файл" : err);
            return;
        }
        double p = st.optDouble("progress", 0);
        showNotice("Хата готує MP4-копію… " + Math.round(p * 100) + " %");
        root.postDelayed(() -> App.bg(this, () -> api.prepareStatus(id), s -> pollPrepare(id, s, at),
                e -> showError("Зв'язок з Хатою обірвався")), 1500);
    }

    private void retry() {
        hideError();
        long at = absPos();
        player.stop();
        if ("live".equals(source)) playLive(liveH, at);
        else if ("copy".equals(source)) playCopy(at);
        else open(at);
    }

    /** Чи є апаратний декодер для кодека (програмний 1080p HEVC на телевізорі смикається). */
    private static final Map<String, Boolean> HW = new HashMap<>();

    static boolean hwDecode(String vc) {
        String m;
        switch (vc == null ? "" : vc.toLowerCase(Locale.ROOT)) {
            case "av1": m = "video/av01"; break;
            case "hevc":
            case "h265": m = "video/hevc"; break;
            case "vp9": m = "video/x-vnd.on2.vp9"; break;
            case "vp8": m = "video/x-vnd.on2.vp8"; break;
            case "h264": m = "video/avc"; break;
            case "mpeg4": m = "video/mp4v-es"; break;
            case "mpeg2video": m = "video/mpeg2"; break;
            default: return true;
        }
        synchronized (HW) {
            Boolean c = HW.get(m);
            if (c != null) return c;
            boolean ok = false;
            try {
                for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (ci.isEncoder() || ci.getName().startsWith("OMX.google.") || ci.getName().startsWith("c2.android.")) continue;
                    for (String t : ci.getSupportedTypes()) if (t.equalsIgnoreCase(m)) ok = true;
                }
            } catch (Throwable t) {
                ok = true;
            }
            HW.put(m, ok);
            return ok;
        }
    }

    // ── позиція ──
    private long absPos() {
        return ("live".equals(source) ? offset : 0) + Math.max(0, player.getCurrentPosition());
    }

    private long durMs() {
        if (!"live".equals(source) && player.getDuration() > 0) return player.getDuration();
        return (long) (v.dur * 1000);
    }

    private void seekAbs(long ms) {
        long target = Math.max(0, Math.min(ms, Math.max(0, durMs() - 500)));
        ended = false;
        countdown = -1;
        nextBox.setVisibility(View.GONE);
        if ("live".equals(source)) {
            player.stop();
            playLive(liveH, target);
        } else {
            player.seekTo(target);
            if (player.getPlaybackState() == Player.STATE_ENDED || player.getPlaybackState() == Player.STATE_IDLE) {
                player.prepare();
            }
            player.setPlayWhenReady(true);
        }
    }

    // ── облік перегляду ──
    private void ping(boolean isEnd) {
        if (watchStart == null) return;
        if (watched < 1 && !isEnd) return;
        double d = durMs() / 1000.0;
        double at = isEnd ? d : absPos() / 1000.0;
        JSONObject o = Api.json("sid", sid, "id", v.id, "pos", at, "dur", d,
                "watched", Math.round(watched * 10) / 10.0, "start", watchStart, "ended", isEnd);
        App.app.localPos(v.id, isEnd || (d > 0 && at >= d * 0.95) ? 0 : at);
        lastPing = System.currentTimeMillis();
        App.fire(() -> {
            try {
                api.ping(o);
            } catch (Exception ignored) {
            }
        });
    }

    // ── події плеєра ──
    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onIsPlayingChanged(boolean playing) {
            if (playing && watchStart == null) watchStart = absPos() / 1000.0;
            if (!playing) ping(false);
            center.setVisibility(!playing && player.getPlaybackState() == Player.STATE_READY && !player.getPlayWhenReady()
                    ? View.VISIBLE : View.GONE);
            if (!playing) poke();
        }

        @Override
        public void onPlaybackStateChanged(int state) {
            spinner.setVisibility(state == Player.STATE_BUFFERING || preparing ? View.VISIBLE : View.GONE);
            if (state == Player.STATE_ENDED && !ended) {
                ended = true;
                ping(true);
                onEnded();
            }
        }

        @Override
        public void onPlayerError(PlaybackException error) {
            int code = error.errorCode;
            boolean badStatus = code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS;
            boolean network = code >= 2000 && code < 3000 && !(badStatus && "live".equals(source));
            if (network) showError("Зв'язок з Хатою обірвався (" + error.getErrorCodeName() + ").");
            else fallback(error.getErrorCodeName().replace("ERROR_CODE_", "").toLowerCase(Locale.ROOT));
        }

        @Override
        public void onTracksChanged(Tracks tracks) {
            if (!"raw".equals(source) || tracks.getGroups().isEmpty()) return;
            boolean hasV = false, okV = false, hasA = false, okA = false;
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() == C.TRACK_TYPE_VIDEO) {
                    hasV = true;
                    okV |= g.isSupported();
                } else if (g.getType() == C.TRACK_TYPE_AUDIO) {
                    hasA = true;
                    okA |= g.isSupported();
                }
            }
            if (hasV && !okV) fallback("відео " + v.vc);
            else if (hasA && !okA) fallback("звук " + v.ac);
        }
    };

    private void onEnded() {
        Video nx = next();
        Library lib = App.app.lib;
        if (nx == null) {
            showNotice("Кінець");
            root.postDelayed(this::finish, 1500);
            return;
        }
        if (lib != null && !lib.autoplayNext) {
            nextBox.setText("Далі: " + label(nx) + "\nOK — дивитися   ·   Back — вийти");
            nextBox.setVisibility(View.VISIBLE);
            countdown = 0;
            return;
        }
        countdown = lib == null ? 8 : Math.max(1, lib.nextDelay);
        showCountdown(nx);
    }

    private String label(Video x) {
        return x.ep > 0 ? "серія " + x.ep + (x.epTitle.isEmpty() ? "" : " · " + x.epTitle) : x.title;
    }

    private void showCountdown(Video nx) {
        if (countdown < 0 || nx == null) return;
        nextBox.setText("Далі через " + countdown + " с:  " + label(nx) + "\nOK — зараз   ·   Back — скасувати");
        nextBox.setVisibility(View.VISIBLE);
        if (countdown == 0) {
            goNext();
            return;
        }
        root.postDelayed(() -> {
            if (countdown > 0) {
                countdown--;
                showCountdown(next());
            }
        }, 1000);
    }

    private void goNext() {
        Video nx = next();
        if (nx == null) return;
        if (!ended) ping(true);
        countdown = -1;
        player.stop();
        startVideo(nx, false, null);
    }

    // ── інтерфейс: показати, сховати, оновити ──
    private void poke() {
        controls = true;
        touched = System.currentTimeMillis();
        top.setVisibility(View.VISIBLE);
        bottom.setVisibility(View.VISIBLE);
    }

    private void hideControls() {
        controls = false;
        top.setVisibility(View.GONE);
        bottom.setVisibility(View.GONE);
    }

    private void showNotice(String s) {
        notice.setText(s);
        notice.setVisibility(View.VISIBLE);
        notice.removeCallbacks(hideNotice);
        notice.postDelayed(hideNotice, 6000);
    }

    private final Runnable hideNotice = () -> notice.setVisibility(View.GONE);

    private void showError(String s) {
        preparing = false;
        spinner.setVisibility(View.GONE);
        errorText.setText(s + "\nПеревірте, що Хата увімкнена й у мережі.");
        errorBox.setVisibility(View.VISIBLE);
        poke();
        errorBox.post(() -> {
            View f = ((LinearLayout) errorBox.getChildAt(1)).getChildAt(0);
            f.requestFocus();
        });
    }

    private void hideError() {
        errorBox.setVisibility(View.GONE);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (player == null || v == null) return;
            long cur = absPos();
            long dur = durMs();
            long shown = scrubbing ? scrubTarget : cur;
            long buffered = ("live".equals(source) ? offset : 0) + player.getBufferedPosition();
            bar.set(shown, buffered, dur, scrubbing);
            timeL.setText(clock(shown));
            timeR.setText(dur > 0 ? "−" + clock(Math.max(0, dur - shown)) + "  /  " + clock(dur) : "");
            double c = cur / 1000.0;
            if (player.isPlaying()) {
                if (watchLast != null) {
                    double dt = c - watchLast;
                    if (dt > 0 && dt < 3) watched += dt;
                }
                if (System.currentTimeMillis() - lastPing > 10_000) ping(false);
            }
            watchLast = c;
            if (controls && player.isPlaying() && !scrubbing && errorBox.getVisibility() != View.VISIBLE
                    && System.currentTimeMillis() - touched > 4000) {
                hideControls();
            }
            if (bubble.getVisibility() == View.VISIBLE && System.currentTimeMillis() - bubbleAt > 900 && !scrubbing) {
                bubble.setVisibility(View.GONE);
                bubbleSec = 0;
            }
            root.postDelayed(this, 250);
        }
    };

    private static String clock(long ms) {
        String d = Ui.dur(ms / 1000.0);
        return d.isEmpty() ? "0:00" : d;
    }

    // ── пульт ──
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN, up = e.getAction() == KeyEvent.ACTION_UP;

        // вікно помилки: кнопки в ньому ходять звичайним фокусом
        if (errorBox.getVisibility() == View.VISIBLE && code != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(e);

        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD: {
                int dir = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_MEDIA_REWIND ? -1 : 1;
                if (down) scrub(dir, e.getRepeatCount());
                else if (up && scrubbing) commitScrub();
                return true;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SPACE:
                if (up) {
                    if (countdown >= 0 && nextBox.getVisibility() == View.VISIBLE) goNext();
                    else togglePlay();
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
                if (up) {
                    player.play();
                    poke();
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (up) {
                    player.pause();
                    poke();
                }
                return true;
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                if (up && next() != null) goNext();
                return true;
            case KeyEvent.KEYCODE_MEDIA_STOP:
                if (up) finish();
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_INFO:
                if (up) {
                    if (controls) hideControls();
                    else poke();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_SETTINGS:
                if (up) menu();
                return true;
            case KeyEvent.KEYCODE_CAPTIONS:
                if (up) subsMenu();
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (up) back();
                return true;
            default:
                if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                    if (up) {
                        long d = durMs();
                        if (d > 0) {
                            seekAbs(d * (code - KeyEvent.KEYCODE_0) / 10);
                            poke();
                        }
                    }
                    return true;
                }
        }
        return super.dispatchKeyEvent(e);
    }

    private void back() {
        if (errorBox.getVisibility() == View.VISIBLE) {
            finish();
            return;
        }
        if (countdown > 0) {
            countdown = -1;
            nextBox.setVisibility(View.GONE);
            showNotice("Автоперехід скасовано. OK — переглянути ще раз, Back — вийти");
            return;
        }
        if (controls && player.isPlaying()) {
            hideControls();
            return;
        }
        finish();
    }

    private void togglePlay() {
        if (ended) {
            seekAbs(0);
            countdown = -1;
            nextBox.setVisibility(View.GONE);
            return;
        }
        if (player.getPlayWhenReady()) player.pause();
        else player.play();
        poke();
    }

    /** Утримання ◀ ▶ розганяє перемотку: 1×, далі 3×, 6×, 12× кроку. */
    private void scrub(int dir, int repeat) {
        if (!scrubbing) {
            scrubbing = true;
            scrubTarget = absPos();
        }
        int step = prefs.seekStep();
        int mul = repeat < 6 ? 1 : repeat < 16 ? 3 : repeat < 32 ? 6 : 12;
        long d = durMs();
        scrubTarget = Math.max(0, Math.min(scrubTarget + (long) dir * step * mul * 1000L, d > 0 ? d - 1000 : Long.MAX_VALUE));
        long now = System.currentTimeMillis();
        int deltaSec = (int) ((scrubTarget - absPos()) / 1000);
        bubbleSec = deltaSec;
        bubbleAt = now;
        bubble.setText((deltaSec >= 0 ? "+" : "−") + Ui.dur(Math.abs(deltaSec)).replaceFirst("^$", "0:00") + "   →   " + Ui.dur(scrubTarget / 1000.0));
        bubble.setVisibility(View.VISIBLE);
        poke();
        bar.set(scrubTarget, 0, d, true);
    }

    private void commitScrub() {
        scrubbing = false;
        bubbleAt = System.currentTimeMillis();
        seekAbs(scrubTarget);
        poke();
    }

    // ── меню ▼ ──
    private void menu() {
        poke();
        List<String> names = new ArrayList<>();
        List<Runnable> acts = new ArrayList<>();
        names.add("Субтитри:  " + currentSubName());
        acts.add(this::subsMenu);
        List<Pick> audio = tracksOf(C.TRACK_TYPE_AUDIO);
        if (audio.size() > 1) {
            String cur = "";
            for (Pick p : audio) if (p.selected) cur = p.name;
            names.add("Звук:  " + cur);
            acts.add(this::audioMenu);
        }
        names.add("Якість:  " + qualityName());
        acts.add(this::qualityMenu);
        String[] rz = {"вписати", "заповнити екран", "розтягнути"};
        int ri = resize == AspectRatioFrameLayout.RESIZE_MODE_FIT ? 0 : resize == AspectRatioFrameLayout.RESIZE_MODE_ZOOM ? 1 : 2;
        names.add("Кадр:  " + rz[ri]);
        acts.add(() -> {
            int[] modes = {AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL};
            resize = modes[(ri + 1) % 3];
            view.setResizeMode(resize);
            showNotice("Кадр: " + rz[(ri + 1) % 3]);
        });
        Video nx = next();
        if (nx != null) {
            names.add("Наступне:  " + label(nx));
            acts.add(this::goNext);
        }
        names.add("З початку");
        acts.add(() -> seekAbs(0));
        names.add(v.vote == 1 ? "👍  Подобається (прибрати)" : "👍  Подобається");
        acts.add(() -> {
            int nv = v.vote == 1 ? 0 : 1;
            App.fire(() -> {
                try {
                    api.vote(v.id, nv);
                } catch (Exception ignored) {
                }
            });
            v.vote = nv;
            showNotice(nv == 1 ? "Позначено: подобається" : "Оцінку прибрано");
        });
        dialog().setTitle(v.ep > 0 ? v.series() + " · серія " + v.ep : v.title)
                .setItems(names.toArray(new String[0]), (d, w) -> acts.get(w).run()).show();
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private static final class Pick {
        Tracks.Group group;
        int index;
        String name;
        boolean selected;
    }

    private List<Pick> tracksOf(int type) {
        List<Pick> out = new ArrayList<>();
        for (Tracks.Group g : player.getCurrentTracks().getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Pick p = new Pick();
                p.group = g;
                p.index = i;
                p.selected = g.isTrackSelected(i);
                p.name = trackName(g.getTrackFormat(i), out.size() + 1, type);
                out.add(p);
            }
        }
        return out;
    }

    private static String trackName(Format f, int n, int type) {
        StringBuilder s = new StringBuilder();
        if (f.label != null && !f.label.isEmpty()) s.append(f.label);
        String lang = langName(f.language);
        if (!lang.isEmpty() && (s.length() == 0 || !s.toString().toLowerCase(Locale.ROOT).contains(lang.toLowerCase(Locale.ROOT)))) {
            if (s.length() > 0) s.append(" · ");
            s.append(lang);
        }
        if (type == C.TRACK_TYPE_AUDIO && f.channelCount > 0) {
            s.append(s.length() > 0 ? " · " : "").append(f.channelCount == 6 ? "5.1" : f.channelCount == 8 ? "7.1" : f.channelCount + " кан.");
        }
        if (s.length() == 0) s.append(type == C.TRACK_TYPE_AUDIO ? "Доріжка " : "Субтитри ").append(n);
        return s.toString();
    }

    private static String langName(String code) {
        if (code == null || code.isEmpty() || "und".equals(code)) return "";
        switch (code.toLowerCase(Locale.ROOT)) {
            case "uk": case "ukr": return "українська";
            case "en": case "eng": return "англійська";
            case "ja": case "jpn": return "японська";
            case "ru": case "rus": return "російська";
            case "pl": case "pol": return "польська";
            case "de": case "ger": case "deu": return "німецька";
            case "fr": case "fre": case "fra": return "французька";
            case "es": case "spa": return "іспанська";
            case "it": case "ita": return "італійська";
            case "zh": case "chi": case "zho": return "китайська";
            case "ko": case "kor": return "корейська";
            default: return code;
        }
    }

    private String currentSubName() {
        if (prefs.subsOff() && !subsChosenByUser) return "вимкнені";
        for (Pick p : tracksOf(C.TRACK_TYPE_TEXT)) if (p.selected) return p.name;
        return tracksOf(C.TRACK_TYPE_TEXT).isEmpty() ? "немає" : "вимкнені";
    }

    private void subsMenu() {
        List<Pick> subs = tracksOf(C.TRACK_TYPE_TEXT);
        if (subs.isEmpty()) {
            showNotice("У цього відео немає субтитрів");
            return;
        }
        String[] names = new String[subs.size() + 1];
        names[0] = "Вимкнути";
        int checked = 0;
        for (int i = 0; i < subs.size(); i++) {
            names[i + 1] = subs.get(i).name;
            if (subs.get(i).selected) checked = i + 1;
        }
        dialog().setTitle("Субтитри").setSingleChoiceItems(names, checked, (d, w) -> {
            d.dismiss();
            TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT);
            if (w == 0) {
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true);
                prefs.subsOff(true);
            } else {
                Pick p = subs.get(w - 1);
                b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(new TrackSelectionOverride(p.group.getMediaTrackGroup(), p.index));
                prefs.subsOff(false);
            }
            subsChosenByUser = true;
            player.setTrackSelectionParameters(b.build());
        }).show();
    }

    private void audioMenu() {
        List<Pick> audio = tracksOf(C.TRACK_TYPE_AUDIO);
        String[] names = new String[audio.size()];
        int checked = 0;
        for (int i = 0; i < audio.size(); i++) {
            names[i] = audio.get(i).name;
            if (audio.get(i).selected) checked = i;
        }
        dialog().setTitle("Звукова доріжка").setSingleChoiceItems(names, checked, (d, w) -> {
            d.dismiss();
            Pick p = audio.get(w);
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setOverrideForType(new TrackSelectionOverride(p.group.getMediaTrackGroup(), p.index)).build());
        }).show();
    }

    private String qualityName() {
        String now = "live".equals(source) ? liveH + "p через Хату" : "copy".equals(source) ? "MP4-копія" : "оригінал";
        switch (quality) {
            case "orig": return "оригінал";
            case "1080": case "720": case "480": return quality + "p (" + now + ")";
            default: return "авто (" + now + ")";
        }
    }

    private void qualityMenu() {
        String[] keys = {"auto", "orig", "1080", "720", "480"};
        String[] names = {"Авто", "Оригінал (сам файл)", "1080p через Хату", "720p через Хату", "480p через Хату"};
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(quality)) checked = i;
        dialog().setTitle("Якість").setSingleChoiceItems(names, checked, (d, w) -> {
            d.dismiss();
            quality = keys[w];
            prefs.quality(quality);
            long at = absPos();
            player.stop();
            hideError();
            open(at);
            showNotice("Якість: " + qualityName());
        }).show();
    }

    // ── життєвий цикл ──
    @Override
    protected void onStop() {
        super.onStop();
        if (player != null && v != null) {
            if (!ended) ping(false);
            player.pause();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (player != null && v != null && player.getPlaybackState() == Player.STATE_READY && !ended) poke();
    }

    @Override
    protected void onDestroy() {
        root.removeCallbacks(tick);
        if (player != null) {
            player.removeListener(listener);
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    /** Смуга перегляду: переглянуто, завантажено, маркер. */
    private static final class Bar extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private long pos, buf, dur;
        private boolean scrub;

        Bar(Context c) {
            super(c);
        }

        void set(long pos, long buf, long dur, boolean scrub) {
            this.pos = pos;
            this.buf = buf;
            this.dur = dur;
            this.scrub = scrub;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float th = Ui.u(scrub ? 7 : 5), y = h / 2f, rad = th / 2f;
            p.setColor(0x40FFFFFF);
            r.set(0, y - th / 2, w, y + th / 2);
            c.drawRoundRect(r, rad, rad, p);
            if (dur <= 0) return;
            float bx = Math.min(1f, buf / (float) dur) * w;
            p.setColor(0x60FFFFFF);
            r.set(0, y - th / 2, bx, y + th / 2);
            c.drawRoundRect(r, rad, rad, p);
            float x = Math.min(1f, pos / (float) dur) * w;
            p.setColor(Ui.pal.acc);
            r.set(0, y - th / 2, x, y + th / 2);
            c.drawRoundRect(r, rad, rad, p);
            c.drawCircle(x, y, Ui.u(scrub ? 10 : 7), p);
        }
    }
}
