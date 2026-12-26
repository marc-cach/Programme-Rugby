package app.monprogrugby;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

/**
 * Service d'accessibilité limité à Loopix TV. Il n'agit qu'après un appui sur une chaîne
 * dans l'appli, le temps de lancer la recherche, puis se remet en veille.
 */
public class LoopixService extends AccessibilityService implements LoopixPilot.Gestures {

    static final String LOOPIX_PACKAGE = "com.looman.iptv";
    private static final long TICK = 350, AWAY_MAX = 4000, OPEN_MAX = 20000;

    private static LoopixService instance;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::tick;
    private LoopixPilot pilot;
    private String channel;
    private long startedAt, lastSeen;

    static boolean isReady() { return instance != null; }

    /** À appeler juste avant d'ouvrir Loopix. */
    static boolean start(String channel) {
        if (instance == null || channel == null || channel.trim().isEmpty()) return false;
        instance.begin(channel);
        return true;
    }

    static void cancel() { if (instance != null) instance.stop(); }

    @Override
    protected void onServiceConnected() { instance = this; }

    @Override
    public void onDestroy() {
        stop();
        if (instance == this) instance = null;
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() { stop(); }

    private void begin(String name) {
        stop();
        channel = name;
        pilot = new LoopixPilot(name, this);
        startedAt = SystemClock.uptimeMillis();
        lastSeen = 0;
        handler.postDelayed(tick, TICK);
    }

    private void stop() {
        handler.removeCallbacks(tick);
        pilot = null;
    }

    private void tick() {
        if (pilot == null) return;
        long now = SystemClock.uptimeMillis();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !LOOPIX_PACKAGE.contentEquals(root.getPackageName())) {
            // Loopix pas encore affiché, ou quitté en cours de route : ne rien toucher ailleurs
            boolean gone = lastSeen > 0 ? now - lastSeen > AWAY_MAX : now - startedAt > OPEN_MAX;
            if (gone) stop(); else handler.postDelayed(tick, TICK);
            return;
        }
        lastSeen = now;
        Rect screen = new Rect();
        root.getBoundsInScreen(screen);
        List<LoopixPilot.Node> nodes = new ArrayList<>();
        collect(root, nodes, 0);
        LoopixPilot.State state = pilot.step(now, nodes, screen.right, screen.bottom);
        if (state == LoopixPilot.State.RUNNING) { handler.postDelayed(tick, TICK); return; }
        stop();
        if (state == LoopixPilot.State.NOT_FOUND) say("« " + channel + " » : pas de chaîne française trouvée, choisis dans la liste");
        if (state == LoopixPilot.State.FAILED) say("Recherche automatique impossible. Le nom est copié, colle-le dans la recherche");
    }

    private void say(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }

    private void collect(AccessibilityNodeInfo info, List<LoopixPilot.Node> out, int depth) {
        if (info == null || depth > 60 || out.size() > 1500) return;
        if (info.isVisibleToUser()) {
            LoopixPilot.Node n = new LoopixPilot.Node();
            CharSequence text = info.getText();
            if (text == null || text.length() == 0) text = info.getContentDescription();
            n.text = text == null ? "" : text.toString();
            n.editable = info.isEditable();
            n.clickable = info.isClickable();
            Rect r = new Rect();
            info.getBoundsInScreen(r);
            n.l = r.left; n.t = r.top; n.r = r.right; n.b = r.bottom;
            n.ref = info;
            out.add(n);
        }
        for (int i = 0; i < info.getChildCount(); i++) collect(info.getChild(i), out, depth + 1);
    }

    // ---- gestes

    @Override
    public boolean click(LoopixPilot.Node node) {
        AccessibilityNodeInfo info = (AccessibilityNodeInfo) node.ref;
        for (int i = 0; info != null && i < 6; i++, info = info.getParent()) {
            if (info.isClickable() && info.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
        }
        return tap(node.cx(), node.cy());
    }

    @Override
    public boolean tap(int x, int y) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false;
        Path path = new Path();
        path.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
            .addStroke(new GestureDescription.StrokeDescription(path, 0, 60)).build();
        return dispatchGesture(gesture, null, null);
    }

    @Override
    public boolean type(LoopixPilot.Node field, String text) {
        AccessibilityNodeInfo info = (AccessibilityNodeInfo) field.ref;
        if (!info.isFocused()) info.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return info.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }
}
