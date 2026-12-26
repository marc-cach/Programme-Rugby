package app.monprogrugby;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/** Copie le nom d'une chaîne, ouvre Loopix TV et prévient MacroDroid, qui peut lancer la recherche. */
@CapacitorPlugin(name = "Loopix")
public class LoopixPlugin extends Plugin {

    private static final String LOOPIX_PACKAGE = "com.looman.iptv";
    // À reprendre tel quel dans le déclencheur « Intent Received » de MacroDroid
    private static final String MACRO_PACKAGE = "com.arlosoft.macrodroid";
    private static final String MACRO_ACTION = "app.monprog.OUVRIR_CHAINE";
    private static final String MACRO_EXTRA = "chaine";
    // « oui » : lancer le premier résultat ; « non » : s'arrêter sur la liste, plusieurs chaînes possibles
    private static final String MACRO_PLAY = "lancer";
    // « ouvert » (grand écran d'un téléphone pliant) ou « ferme » : les positions des boutons diffèrent
    private static final String MACRO_SCREEN = "ecran";
    private static final int LARGE_SCREEN_DP = 600;

    /** open({ channel, list }) -> { copied, opened } ; opened = false si Loopix n'est pas installé. */
    @PluginMethod
    public void open(PluginCall call) {
        String channel = call.getString("channel", "");
        getActivity().runOnUiThread(() -> {
            JSObject result = new JSObject();
            result.put("copied", copy(channel));
            boolean opened = launch();
            result.put("opened", opened);
            if (opened) notifyMacro(channel, Boolean.TRUE.equals(call.getBoolean("list", false)));
            call.resolve(result);
        });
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

    /** Sans effet si MacroDroid n'est pas installé ou n'a pas de macro pour cette action. */
    private void notifyMacro(String channel, boolean list) {
        if (channel == null || channel.isEmpty()) return;
        try {
            Intent intent = new Intent(MACRO_ACTION);
            intent.setPackage(MACRO_PACKAGE);
            intent.putExtra(MACRO_EXTRA, channel);
            intent.putExtra(MACRO_PLAY, list ? "non" : "oui");
            boolean large = getActivity().getResources().getConfiguration().smallestScreenWidthDp >= LARGE_SCREEN_DP;
            intent.putExtra(MACRO_SCREEN, large ? "ouvert" : "ferme");
            getContext().sendBroadcast(intent);
        } catch (RuntimeException e) {
            // L'ouverture de Loopix ne doit pas échouer à cause de la macro
        }
    }

    private boolean launch() {
        PackageManager pm = getContext().getPackageManager();
        Intent intent = pm.getLaunchIntentForPackage(LOOPIX_PACKAGE);
        // Certaines applis IPTV ne déclarent qu'un lanceur Android TV
        if (intent == null) intent = pm.getLeanbackLaunchIntentForPackage(LOOPIX_PACKAGE);
        if (intent == null) return false;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // La macro part de l'accueil de Loopix, même si une chaîne était en lecture
        if (pm.getLaunchIntentForPackage(MACRO_PACKAGE) != null) intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            getContext().startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
