package app.monprogrugby;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Copie le nom d'une chaîne, ouvre Loopix TV et, si LoopixService est activé, y lance la chaîne. */
@CapacitorPlugin(name = "Loopix")
public class LoopixPlugin extends Plugin {

    /** open({ channel }) -> { copied, opened, auto } ; opened = false si Loopix n'est pas installé. */
    @PluginMethod
    public void open(PluginCall call) {
        getActivity().runOnUiThread(() -> open(call, 0));
    }

    private void open(PluginCall call, int waits) {
        // Juste après l'ouverture de l'appli, Android met un instant à reconnecter le service
        if (!LoopixService.isReady() && isEnabled() && waits < 10) {
            new Handler(Looper.getMainLooper()).postDelayed(() -> open(call, waits + 1), 200);
            return;
        }
        String channel = call.getString("channel", "");
        JSObject result = new JSObject();
        result.put("copied", copy(channel));
        boolean auto = LoopixService.start(channel);
        boolean opened = launch(auto);
        if (!opened) LoopixService.cancel();
        result.put("opened", opened);
        result.put("auto", auto && opened);
        call.resolve(result);
    }

    /** status() -> { enabled } : service d'accessibilité autorisé dans les paramètres Android. */
    @PluginMethod
    public void status(PluginCall call) {
        JSObject result = new JSObject();
        result.put("enabled", isEnabled());
        call.resolve(result);
    }

    @PluginMethod
    public void openAccessibility(PluginCall call) {
        openSettings(call, new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
    }

    /** Fiche de l'appli, où se trouve « Autoriser les paramètres restreints » (Android 13+). */
    @PluginMethod
    public void openAppInfo(PluginCall call) {
        openSettings(call, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getContext().getPackageName())));
    }

    private void openSettings(PluginCall call, Intent intent) {
        try {
            getContext().startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            call.resolve();
        } catch (ActivityNotFoundException | SecurityException e) {
            call.reject("Paramètres introuvables");
        }
    }

    private boolean isEnabled() {
        if (LoopixService.isReady()) return true;
        String enabled = Settings.Secure.getString(getContext().getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        ComponentName service = new ComponentName(getContext(), LoopixService.class);
        for (String name : enabled.split(":")) if (service.equals(ComponentName.unflattenFromString(name))) return true;
        return false;
    }

    private boolean copy(String text) {
        if (text == null || text.isEmpty()) return false;
        try {
            ClipboardManager clipboard = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) return false;
            clipboard.setPrimaryClip(ClipData.newPlainText("Chaîne", text));
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private boolean launch(boolean fromHome) {
        PackageManager pm = getContext().getPackageManager();
        Intent intent = pm.getLaunchIntentForPackage(LoopixService.LOOPIX_PACKAGE);
        // Certaines applis IPTV ne déclarent qu'un lanceur Android TV
        if (intent == null) intent = pm.getLeanbackLaunchIntentForPackage(LoopixService.LOOPIX_PACKAGE);
        if (intent == null) return false;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // En automatique, repartir de l'accueil même si une chaîne était en lecture
        if (fromHome) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            getContext().startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
