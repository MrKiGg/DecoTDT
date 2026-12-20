package local.decotdt;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.media.tv.TvContentRating;
import android.media.tv.TvContract;
import android.media.tv.TvInputManager;
import android.media.tv.TvTrackInfo;
import android.media.tv.TvView;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Reproductor minimo de TDT para el Deco 4K V2 de Euskaltel.
 * Sintoniza la entrada de TV del sistema (DtvInputService de Technicolor)
 * con TvView, igual que hace la app de pruebas de Technicolor.
 *
 * Los canales se leen de assets/canales.txt (una linea por canal: nombre,id).
 */
public class MainActivity extends Activity {

    private static final String TAG = "DecoTDT";
    private static final String INPUT_ID = "com.technicolor.android.dtvinput/.DtvInputService";
    private static final String PREFS = "decotdt";
    private static final String KEY_LAST = "last";       // indice, formato antiguo
    private static final String KEY_LAST_ID = "last_id"; // id de canal, formato actual
    private static final String KEY_FAVS = "favs";
    private static final String KEY_AUDIO_LANG = "audio_lang";
    private static final String KEY_SUB_LANG = "sub_lang";
    private static final String KEY_SUBS_ON = "subs_on";

    private final List<String> names = new ArrayList<>();
    private final List<Long> ids = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TvView tvView;
    private TextView overlay;
    private int current = 0;
    private int previous = -1;
    private boolean videoAvailable = false;
    private final Set<Long> favorites = new HashSet<>();
    private boolean onlyFavorites = false;
    private List<TvTrackInfo> tracks = new ArrayList<>();
    private String selectedAudioId = null;
    private String selectedSubtitleId = null;
    private int lastReason = TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN;
    private String digits = "";

    private final Runnable hideOverlay = new Runnable() {
        @Override
        public void run() {
            overlay.setVisibility(View.GONE);
        }
    };

    // Solo se avisa en pantalla si pasados unos segundos sigue sin haber
    // video: TUNING/BUFFERING al cambiar de canal son normales, no errores.
    private final Runnable showVideoError = new Runnable() {
        @Override
        public void run() {
            if (!videoAvailable && !names.isEmpty()) {
                if (lastReason == TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL) {
                    show("Senal debil o sin senal en " + names.get(current));
                } else if (lastReason == TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY) {
                    show("Solo audio en " + names.get(current));
                } else {
                    show("Sin video en " + names.get(current)
                            + " (" + reasonName(lastReason) + " " + lastReason + ")");
                }
            }
        }
    };

    private final Runnable commitDigits = new Runnable() {
        @Override
        public void run() {
            try {
                int n = Integer.parseInt(digits);
                if (n >= 1 && n <= ids.size()) {
                    tune(n - 1);
                } else {
                    show("No existe el canal " + n);
                }
            } catch (NumberFormatException e) {
                // nada
            }
            digits = "";
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        tvView = new TvView(this);
        root.addView(tvView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        overlay = new TextView(this);
        overlay.setTextColor(Color.WHITE);
        overlay.setTextSize(28f);
        overlay.setBackgroundColor(0xAA000000);
        overlay.setPadding(32, 16, 32, 16);
        overlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.setMargins(48, 48, 0, 0);
        root.addView(overlay, lp);

        setContentView(root);

        // Diagnostico de la primera prueba en el deco: cada callback deja
        // rastro en logcat (tag DecoTDT) y los relevantes tambien en pantalla.
        // No cambia la sintonia: INPUT_ID, URI y tune() son los originales.
        tvView.setCallback(new TvView.TvInputCallback() {
            @Override
            public void onConnectionFailed(String inputId) {
                Log.e(TAG, "onConnectionFailed inputId=" + inputId);
                show("No se pudo conectar con la entrada de TV");
            }

            @Override
            public void onDisconnected(String inputId) {
                Log.w(TAG, "onDisconnected inputId=" + inputId);
                show("Entrada de TV desconectada");
            }

            @Override
            public void onChannelRetuned(String inputId, Uri channelUri) {
                Log.i(TAG, "onChannelRetuned inputId=" + inputId + " uri=" + channelUri);
            }

            @Override
            public void onTracksChanged(String inputId, List<TvTrackInfo> newTracks) {
                Log.i(TAG, "onTracksChanged inputId=" + inputId
                        + " tracks=" + (newTracks == null ? 0 : newTracks.size()));
                tracks = newTracks == null ? new ArrayList<TvTrackInfo>() : newTracks;
                for (TvTrackInfo track : tracks) {
                    Log.i(TAG, "  track type=" + track.getType() + " id=" + track.getId()
                            + " lang=" + track.getLanguage());
                }
                applyTrackPreferences();
            }

            @Override
            public void onTrackSelected(String inputId, int type, String trackId) {
                Log.i(TAG, "onTrackSelected inputId=" + inputId
                        + " type=" + type + " trackId=" + trackId);
                if (type == TvTrackInfo.TYPE_AUDIO) {
                    selectedAudioId = trackId;
                } else if (type == TvTrackInfo.TYPE_SUBTITLE) {
                    selectedSubtitleId = trackId;
                }
            }

            @Override
            public void onVideoSizeChanged(String inputId, int width, int height) {
                Log.i(TAG, "onVideoSizeChanged inputId=" + inputId
                        + " " + width + "x" + height);
            }

            @Override
            public void onVideoAvailable(String inputId) {
                Log.i(TAG, "onVideoAvailable inputId=" + inputId);
                videoAvailable = true;
                handler.removeCallbacks(showVideoError);
                // Sin overlay: el nombre del canal ya se mostro al sintonizar.
            }

            @Override
            public void onVideoUnavailable(String inputId, int reason) {
                Log.w(TAG, "onVideoUnavailable inputId=" + inputId
                        + " reason=" + reason + " (" + reasonName(reason) + ")");
                videoAvailable = false;
                lastReason = reason;
                if (reason != TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING
                        && reason != TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING) {
                    handler.removeCallbacks(showVideoError);
                    handler.postDelayed(showVideoError, 4000);
                }
            }

            @Override
            public void onContentAllowed(String inputId) {
                Log.i(TAG, "onContentAllowed inputId=" + inputId);
            }

            @Override
            public void onContentBlocked(String inputId, TvContentRating rating) {
                Log.w(TAG, "onContentBlocked inputId=" + inputId + " rating=" + rating);
                show("Contenido bloqueado por control parental");
            }
        });

        loadChannels();
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        for (String fav : prefs.getStringSet(KEY_FAVS, new HashSet<String>())) {
            try {
                favorites.add(Long.parseLong(fav));
            } catch (NumberFormatException e) {
                // favorito corrupto: se ignora
            }
        }
        long lastId = prefs.getLong(KEY_LAST_ID, -1);
        int byId = ids.indexOf(lastId);
        if (byId >= 0) {
            current = byId;
        } else {
            // Migracion: versiones anteriores guardaban la posicion.
            int byIndex = prefs.getInt(KEY_LAST, 0);
            current = (byIndex >= 0 && byIndex < ids.size()) ? byIndex : 0;
        }
        Log.i(TAG, "onCreate canales=" + ids.size() + " ultimo=" + current
                + " inputId=" + INPUT_ID);
    }

    @Override
    protected void onStart() {
        super.onStart();
        Log.i(TAG, "onStart canales=" + ids.size() + " current=" + current);
        if (ids.isEmpty()) {
            show("Sin canales: edita assets/canales.txt y recompila");
        } else {
            tune(current);
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(showVideoError);
        Log.i(TAG, "onStop: tvView.reset()");
        // Libera el sintonizador al salir de la app.
        tvView.reset();
    }

    private void loadChannels() {
        names.clear();
        ids.clear();
        try {
            InputStream in = getAssets().open("canales.txt");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                int comma = line.lastIndexOf(',');
                if (comma < 0) {
                    continue;
                }
                String name = line.substring(0, comma).trim();
                String idText = line.substring(comma + 1).trim();
                int slash = idText.lastIndexOf('/');
                if (slash >= 0) {
                    idText = idText.substring(slash + 1);
                }
                try {
                    long id = Long.parseLong(idText);
                    ids.add(id);
                    names.add(name);
                    Log.i(TAG, "canal " + ids.size() + ": " + name + " id=" + id);
                } catch (NumberFormatException e) {
                    // linea invalida: se ignora
                    Log.w(TAG, "linea invalida en canales.txt: " + line);
                }
            }
            r.close();
        } catch (IOException e) {
            Log.e(TAG, "No se pudo leer canales.txt", e);
            show("No se pudo leer canales.txt");
        }
    }

    private void tune(int index) {
        if (ids.isEmpty()) {
            return;
        }
        // Un numero tecleado a medias no debe saltar despues de cambiar
        // de canal por otra via.
        digits = "";
        // Las pistas y el motivo son del canal anterior hasta que lleguen
        // los callbacks del nuevo: no reutilizarlos.
        tracks = new ArrayList<>();
        selectedAudioId = null;
        selectedSubtitleId = null;
        lastReason = TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN;
        handler.removeCallbacks(commitDigits);
        int target = ((index % ids.size()) + ids.size()) % ids.size();
        if (target != current) {
            previous = current;
        }
        current = target;
        videoAvailable = false;
        handler.removeCallbacks(showVideoError);
        handler.postDelayed(showVideoError, 8000);
        Uri uri = TvContract.buildChannelUri(ids.get(current));
        Log.i(TAG, "tune index=" + current + " nombre=" + names.get(current)
                + " id=" + ids.get(current) + " uri=" + uri + " inputId=" + INPUT_ID);
        try {
            tvView.tune(INPUT_ID, uri);
        } catch (RuntimeException e) {
            // P. ej. SecurityException si el sistema rechaza a esta app:
            // queda en logcat con la traza y resumido en pantalla.
            handler.removeCallbacks(showVideoError);
            Log.e(TAG, "tune() lanzo " + e.getClass().getName(), e);
            show("Error al sintonizar: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            return;
        }
        SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        e.putLong(KEY_LAST_ID, ids.get(current));
        e.apply();
        show((current + 1) + ". " + names.get(current));
    }

    private static String reasonName(int reason) {
        switch (reason) {
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN:
                return "UNKNOWN";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING:
                return "TUNING";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL:
                return "WEAK_SIGNAL";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING:
                return "BUFFERING";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY:
                return "AUDIO_ONLY";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_NOT_CONNECTED:
                return "NOT_CONNECTED";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_INSUFFICIENT_RESOURCE:
                return "INSUFFICIENT_RESOURCE";
            case TvInputManager.VIDEO_UNAVAILABLE_REASON_CAS_UNKNOWN:
                return "CAS_UNKNOWN";
            default:
                return "DESCONOCIDO";
        }
    }

    private void show(String text) {
        overlay.setText(text);
        overlay.setVisibility(View.VISIBLE);
        handler.removeCallbacks(hideOverlay);
        handler.postDelayed(hideOverlay, 3000);
    }

    private boolean isFavorite(int index) {
        return index >= 0 && index < ids.size() && favorites.contains(ids.get(index));
    }

    private void toggleFavorite() {
        if (ids.isEmpty()) {
            return;
        }
        long id = ids.get(current);
        if (favorites.contains(id)) {
            favorites.remove(id);
            show(names.get(current) + " fuera de favoritos");
        } else {
            favorites.add(id);
            show(names.get(current) + " en favoritos");
        }
        Set<String> stored = new HashSet<>();
        for (Long fav : favorites) {
            stored.add(String.valueOf(fav));
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putStringSet(KEY_FAVS, stored).apply();
    }

    // Siguiente canal en una direccion, respetando el modo solo favoritos.
    private int stepChannel(int direction) {
        if (ids.isEmpty()) {
            return current;
        }
        for (int i = 1; i <= ids.size(); i++) {
            int candidate = ((current + direction * i) % ids.size() + ids.size()) % ids.size();
            if (!onlyFavorites || isFavorite(candidate)) {
                return candidate;
            }
        }
        return current;
    }

    private List<TvTrackInfo> tracksOfType(int type) {
        List<TvTrackInfo> out = new ArrayList<>();
        for (TvTrackInfo track : tracks) {
            if (track.getType() == type) {
                out.add(track);
            }
        }
        return out;
    }

    private String trackLabel(TvTrackInfo track) {
        // TvTrackInfo no expone etiqueta en la API publica: idioma o id.
        String lang = track.getLanguage();
        return lang == null ? track.getId() : lang;
    }

    private void applyTrackPreferences() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String audioLang = prefs.getString(KEY_AUDIO_LANG, null);
        if (audioLang != null) {
            for (TvTrackInfo track : tracksOfType(TvTrackInfo.TYPE_AUDIO)) {
                if (audioLang.equals(track.getLanguage())) {
                    tvView.selectTrack(TvTrackInfo.TYPE_AUDIO, track.getId());
                    break;
                }
            }
        }
        if (prefs.getBoolean(KEY_SUBS_ON, false)) {
            String subLang = prefs.getString(KEY_SUB_LANG, null);
            List<TvTrackInfo> subs = tracksOfType(TvTrackInfo.TYPE_SUBTITLE);
            TvTrackInfo chosen = null;
            for (TvTrackInfo track : subs) {
                if (subLang != null && subLang.equals(track.getLanguage())) {
                    chosen = track;
                    break;
                }
            }
            if (chosen == null && !subs.isEmpty()) {
                chosen = subs.get(0);
            }
            if (chosen != null) {
                tvView.selectTrack(TvTrackInfo.TYPE_SUBTITLE, chosen.getId());
            }
        }
    }

    private void cycleAudio() {
        List<TvTrackInfo> audios = tracksOfType(TvTrackInfo.TYPE_AUDIO);
        if (audios.isEmpty()) {
            show("Sin pistas de audio todavia");
            return;
        }
        int pos = -1;
        for (int i = 0; i < audios.size(); i++) {
            if (audios.get(i).getId().equals(selectedAudioId)) {
                pos = i;
                break;
            }
        }
        TvTrackInfo next = audios.get((pos + 1) % audios.size());
        tvView.selectTrack(TvTrackInfo.TYPE_AUDIO, next.getId());
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_AUDIO_LANG, next.getLanguage()).apply();
        show("Audio: " + trackLabel(next));
    }

    private void cycleSubtitles() {
        List<TvTrackInfo> subs = tracksOfType(TvTrackInfo.TYPE_SUBTITLE);
        if (subs.isEmpty()) {
            show("Este canal no trae subtitulos");
            return;
        }
        int pos = -1;
        for (int i = 0; i < subs.size(); i++) {
            if (subs.get(i).getId().equals(selectedSubtitleId)) {
                pos = i;
                break;
            }
        }
        // Ciclo: apagados -> pista 1 -> pista 2 -> ... -> apagados
        int nextPos = pos + 1;
        if (nextPos >= subs.size()) {
            tvView.selectTrack(TvTrackInfo.TYPE_SUBTITLE, null);
            selectedSubtitleId = null;
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(KEY_SUBS_ON, false).apply();
            show("Subtitulos apagados");
        } else {
            TvTrackInfo next = subs.get(nextPos);
            tvView.selectTrack(TvTrackInfo.TYPE_SUBTITLE, next.getId());
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(KEY_SUBS_ON, true)
                    .putString(KEY_SUB_LANG, next.getLanguage()).apply();
            show("Subtitulos: " + trackLabel(next));
        }
    }

    private void showList() {
        if (names.isEmpty()) {
            return;
        }
        final List<Integer> visible = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            if (!onlyFavorites || isFavorite(i)) {
                visible.add(i);
            }
        }
        if (visible.isEmpty()) {
            show("Sin favoritos: marca el canal actual con la tecla amarilla o menu");
            onlyFavorites = false;
            return;
        }
        String[] items = new String[visible.size()];
        int checked = -1;
        for (int i = 0; i < visible.size(); i++) {
            int index = visible.get(i);
            items[i] = (index + 1) + ". " + names.get(index)
                    + (isFavorite(index) ? "  \u2605" : "");
            if (index == current) {
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(onlyFavorites ? "Favoritos" : "Canales")
                .setSingleChoiceItems(items, checked,
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                dialog.dismiss();
                                tune(visible.get(which));
                            }
                        })
                .setNeutralButton(onlyFavorites ? "Ver todos" : "Solo favoritos",
                        new android.content.DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(android.content.DialogInterface dialog, int which) {
                                onlyFavorites = !onlyFavorites;
                                dialog.dismiss();
                                showList();
                            }
                        })
                .show();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            digits += String.valueOf(keyCode - KeyEvent.KEYCODE_0);
            show(digits);
            handler.removeCallbacks(commitDigits);
            handler.postDelayed(commitDigits, 1500);
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                tune(stepChannel(1));
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                tune(stepChannel(-1));
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_PROG_YELLOW:
                toggleFavorite();
                return true;
            case KeyEvent.KEYCODE_PROG_BLUE:
                if (!onlyFavorites && favorites.isEmpty()) {
                    show("Sin favoritos: marca el canal actual con la tecla amarilla o menu");
                } else {
                    onlyFavorites = !onlyFavorites;
                    show(onlyFavorites ? "Modo solo favoritos" : "Todos los canales");
                }
                return true;
            case KeyEvent.KEYCODE_CAPTIONS:
            case KeyEvent.KEYCODE_PROG_GREEN:
                cycleSubtitles();
                return true;
            case KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK:
            case KeyEvent.KEYCODE_PROG_RED:
                cycleAudio();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                digits = "";
                handler.removeCallbacks(commitDigits);
                showList();
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_LAST_CHANNEL:
                if (previous >= 0) {
                    tune(previous);
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (!digits.isEmpty()) {
                    digits = "";
                    handler.removeCallbacks(commitDigits);
                    overlay.setVisibility(View.GONE);
                    return true;
                }
                return super.onKeyDown(keyCode, event);
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
