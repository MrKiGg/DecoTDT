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
import java.util.List;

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
    private static final String KEY_LAST = "last";

    private final List<String> names = new ArrayList<>();
    private final List<Long> ids = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TvView tvView;
    private TextView overlay;
    private int current = 0;
    private String digits = "";

    private final Runnable hideOverlay = new Runnable() {
        @Override
        public void run() {
            overlay.setVisibility(View.GONE);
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
            public void onTuned(String inputId) {
                Log.i(TAG, "onTuned inputId=" + inputId);
            }

            @Override
            public void onTracksChanged(String inputId, List<TvTrackInfo> tracks) {
                Log.i(TAG, "onTracksChanged inputId=" + inputId
                        + " tracks=" + (tracks == null ? 0 : tracks.size()));
                if (tracks != null) {
                    for (TvTrackInfo track : tracks) {
                        Log.i(TAG, "  track type=" + track.getType() + " id=" + track.getId());
                    }
                }
            }

            @Override
            public void onTrackSelected(String inputId, int type, String trackId) {
                Log.i(TAG, "onTrackSelected inputId=" + inputId
                        + " type=" + type + " trackId=" + trackId);
            }

            @Override
            public void onVideoSizeChanged(String inputId, int width, int height) {
                Log.i(TAG, "onVideoSizeChanged inputId=" + inputId
                        + " " + width + "x" + height);
            }

            @Override
            public void onVideoAvailable(String inputId) {
                Log.i(TAG, "onVideoAvailable inputId=" + inputId);
                if (!names.isEmpty()) {
                    show("Video OK: " + (current + 1) + ". " + names.get(current));
                } else {
                    show("Video OK");
                }
            }

            @Override
            public void onVideoUnavailable(String inputId, int reason) {
                Log.w(TAG, "onVideoUnavailable inputId=" + inputId
                        + " reason=" + reason + " (" + reasonName(reason) + ")");
                if (reason == TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL) {
                    show("Senal debil o sin senal (" + reason + ")");
                } else {
                    show("Video no disponible: " + reasonName(reason) + " (" + reason + ")");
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
        current = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_LAST, 0);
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
        current = ((index % ids.size()) + ids.size()) % ids.size();
        Uri uri = TvContract.buildChannelUri(ids.get(current));
        Log.i(TAG, "tune index=" + current + " nombre=" + names.get(current)
                + " id=" + ids.get(current) + " uri=" + uri + " inputId=" + INPUT_ID);
        try {
            tvView.tune(INPUT_ID, uri);
        } catch (RuntimeException e) {
            // P. ej. SecurityException si el sistema rechaza a esta app:
            // queda en logcat con la traza y resumido en pantalla.
            Log.e(TAG, "tune() lanzo " + e.getClass().getName(), e);
            show("Error al sintonizar: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            return;
        }
        SharedPreferences.Editor e = getSharedPreferences(PREFS, MODE_PRIVATE).edit();
        e.putInt(KEY_LAST, current);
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

    private void showList() {
        if (names.isEmpty()) {
            return;
        }
        String[] items = new String[names.size()];
        for (int i = 0; i < items.length; i++) {
            items[i] = (i + 1) + ". " + names.get(i);
        }
        new AlertDialog.Builder(this)
                .setTitle("Canales")
                .setItems(items, new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface dialog, int which) {
                        tune(which);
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
                tune(current + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                tune(current - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                showList();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }
}
