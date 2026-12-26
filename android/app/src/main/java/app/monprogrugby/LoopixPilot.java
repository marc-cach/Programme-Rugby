package app.monprogrugby;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Suite de gestes dans Loopix TV : loupe, saisie du nom, choix de la chaîne française.
 * Aucune dépendance Android : LoopixService lui décrit l'écran et exécute les gestes.
 */
class LoopixPilot {

    /** Élément visible à l'écran. */
    static class Node {
        String text = "";
        boolean editable, clickable;
        int l, t, r, b;
        Object ref;

        int cx() { return (l + r) / 2; }
        int cy() { return (t + b) / 2; }
    }

    interface Gestures {
        boolean click(Node node);
        boolean tap(int x, int y);
        boolean type(Node field, String text);
    }

    enum State { RUNNING, PLAYED, NOT_FOUND, FAILED }

    private static final long TIMEOUT = 45000, HOME_SETTLE = 800, SEARCH_RETRY = 2500;
    private static final long RESULTS_MIN = 1200, RESULTS_MAX = 3500;

    private final String wanted;
    private final List<String> queries;
    private final Gestures gestures;

    private long start = -1, homeSince = -1, searchTriedAt = -1, typedAt = -1;
    private int searchTries = 0, query = 0, typeFails = 0, bestQuery = -1, bestCount = 0, stable = 0;
    private String lastSignature = "";

    LoopixPilot(String channel, Gestures gestures) {
        this.wanted = key(channel);
        this.queries = queries(channel);
        this.gestures = gestures;
    }

    /** À appeler régulièrement tant que le résultat est RUNNING. */
    State step(long now, List<Node> nodes, int width, int height) {
        if (start < 0) start = now;
        if (now - start > TIMEOUT) return State.FAILED;
        Node field = null;
        for (Node n : nodes) if (n.editable) { field = n; break; }
        if (field == null) {
            if (typedAt < 0) openSearch(now, nodes, width, height);
            return State.RUNNING;
        }
        if (typedAt < 0) return type(now, field);
        return readResults(now, nodes, field, width);
    }

    // ---- accueil : trouver la loupe

    private void openSearch(long now, List<Node> nodes, int width, int height) {
        if (searchTriedAt >= 0 && now - searchTriedAt < SEARCH_RETRY) return;
        boolean home = false;
        for (Node n : nodes) if (plain(n.text).contains("TV EN DIRECT")) home = true;
        if (!home) { homeSince = -1; return; }
        if (homeSince < 0) homeSince = now;
        if (now - homeSince < HOME_SETTLE) return;

        List<int[]> spots = new ArrayList<>();
        List<Node> targets = new ArrayList<>();
        for (Node n : nodes) {
            String p = plain(n.text).trim();
            if (p.startsWith("RECHERCHE") || p.startsWith("SEARCH")) { targets.add(n); spots.add(null); break; }
        }
        Node icon = searchIcon(nodes, width, height);
        if (icon != null) { targets.add(icon); spots.add(null); targets.add(null); spots.add(new int[] { icon.cx(), icon.cy() }); }
        // Position relevée sur l'écran déplié (presque carré), en dernier recours
        float ratio = (float) width / Math.max(1, height);
        if (ratio > 0.8f && ratio < 1.25f) { targets.add(null); spots.add(new int[] { Math.round(width * 0.665f), Math.round(height * 0.125f) }); }
        if (targets.isEmpty()) return;

        int i = searchTries++ % targets.size();
        searchTriedAt = now;
        if (targets.get(i) != null) gestures.click(targets.get(i));
        else gestures.tap(spots.get(i)[0], spots.get(i)[1]);
    }

    /** Rangée d'icônes de l'accueil : loupe, QR code, échange, partage, réglages, actualiser. */
    private static Node searchIcon(List<Node> nodes, int width, int height) {
        List<Node> best = new ArrayList<>();
        for (Node ref : nodes) {
            if (!isIcon(ref, width, height)) continue;
            List<Node> row = new ArrayList<>();
            for (Node n : nodes) {
                if (!isIcon(n, width, height) || Math.abs(n.cy() - ref.cy()) > height * 0.015f) continue;
                boolean dup = false;
                for (Node o : row) if (Math.abs(o.cx() - n.cx()) < width * 0.02f) dup = true;
                if (!dup) row.add(n);
            }
            if (row.size() > best.size()) best = row;
        }
        if (best.size() < 6 || best.size() > 7) return null;
        Collections.sort(best, (a, b) -> a.cx() - b.cx());
        return best.get(best.size() - 6);
    }

    private static boolean isIcon(Node n, int width, int height) {
        return n.clickable && !n.editable && n.r - n.l < width * 0.16f && n.cy() < height * 0.3f;
    }

    // ---- recherche

    private State type(long now, Node field) {
        if (gestures.type(field, queries.get(query))) {
            typedAt = now; stable = 0; lastSignature = "";
        } else if (++typeFails > 8) return State.FAILED;
        return State.RUNNING;
    }

    private State readResults(long now, List<Node> nodes, Node field, int width) {
        long waited = now - typedAt;
        if (waited < RESULTS_MIN) return State.RUNNING;
        List<Result> results = results(nodes, width);
        StringBuilder sig = new StringBuilder();
        for (Result r : results) sig.append(r.title).append('\n');
        stable = sig.toString().equals(lastSignature) ? stable + 1 : 0;
        lastSignature = sig.toString();
        if (stable < 1) return State.RUNNING;

        Result found = choose(results);
        if (found != null) return gestures.click(found.node) ? State.PLAYED : State.FAILED;
        if (waited < RESULTS_MAX) return State.RUNNING;

        if (results.size() > bestCount) { bestCount = results.size(); bestQuery = query; }
        if (query + 1 < queries.size()) {
            query++; typedAt = -1;
            return type(now, field);
        }
        // Rien de sûr : on laisse la recherche la plus fournie à l'écran, sans lancer de chaîne au hasard
        gestures.type(field, queries.get(Math.max(0, bestQuery)));
        return State.NOT_FOUND;
    }

    static class Result {
        String title, group = "";
        Node node;
    }

    static List<Result> results(List<Node> nodes, int width) {
        List<Result> out = new ArrayList<>();
        for (Node badge : nodes) {
            if (badge.editable || badge.text.isEmpty()) continue;
            String[] lines = badge.text.split("\n");
            if (lines.length > 1) { // ligne entière regroupée dans un seul élément
                for (int i = 1; i < lines.length; i++) if (isBadge(lines[i])) {
                    Result r = new Result();
                    r.title = lines[i - 1]; r.node = badge;
                    if (i + 1 < lines.length) r.group = lines[i + 1];
                    out.add(r); break;
                }
                continue;
            }
            if (!isBadge(badge.text)) continue;
            Node title = null, group = null;
            for (Node n : nodes) {
                if (n == badge || n.editable || n.text.trim().isEmpty() || n.text.contains("\n")) continue;
                if (n.cy() < badge.t + 2 && Math.abs(n.l - badge.l) < width * 0.05f && badge.t - n.b < (badge.b - badge.t) * 2
                    && (title == null || n.cy() > title.cy())) title = n;
                if (n.cy() > badge.t && n.cy() < badge.b && n.l >= badge.r && (group == null || n.l < group.l)) group = n;
            }
            if (title == null) continue;
            Result r = new Result();
            r.title = title.text; r.node = title;
            if (group != null) r.group = group.text;
            out.add(r);
        }
        return out;
    }

    private static boolean isBadge(String s) { return plain(s).trim().equals("CHAINE"); }

    /** Uniquement une chaîne française dont le nom correspond exactement ; la SD passe en dernier. */
    private Result choose(List<Result> results) {
        Result sd = null;
        for (Result r : results) {
            if (!isFrench(r) || !key(r.title).equals(wanted)) continue;
            if (!words(r.title).contains("SD")) return r;
            if (sd == null) sd = r;
        }
        return sd;
    }

    private static boolean isFrench(Result r) {
        List<String> g = words(r.group);
        return words(r.title).contains("FR") || g.contains("FR") || g.contains("FRANCE");
    }

    // ---- noms de chaînes

    private static final Set<String> IGNORED = new HashSet<>(Arrays.asList(
        "FR", "HD", "FHD", "UHD", "SD", "HEVC", "H265", "H264", "4K", "1080P", "1080", "720P", "50FPS", "60FPS", "RAW", "HQ", "LQ", "VIP", "BACKUP", "ADD"));

    static String plain(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toUpperCase(Locale.ROOT);
    }

    static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : plain(s).replace("+", " PLUS ").split("[^A-Z0-9]+")) if (!w.isEmpty()) out.add(w);
        return out;
    }

    /** « FR| BEIN SPORTS 01 HD », « beIN SPORTS 1 » et « Bein1 » donnent la même clé. */
    static String key(String s) {
        StringBuilder b = new StringBuilder();
        for (String w : words(s)) {
            if (IGNORED.contains(w)) continue;
            if (w.matches("0+[1-9][0-9]*")) w = w.replaceFirst("^0+", "");
            if (w.equals("SPORTS")) w = "SPORT";
            b.append(w);
        }
        return b.toString().replaceFirst("^BEINSPORT(?=.)", "BEIN");
    }

    /** Orthographes à essayer, la recherche de Loopix semblant se faire mot pour mot. */
    static List<String> queries(String channel) {
        String c = channel.trim().replaceFirst("(?i)^bein\\s*(\\d+)$", "beIN SPORTS $1");
        Set<String> q = new LinkedHashSet<>();
        q.add(c);
        String p = plain(c).replace('’', '\'');
        if (!p.equalsIgnoreCase(c)) q.add(p);
        if (p.startsWith("L'")) q.add(p.substring(2));
        if (p.contains("ADD. ")) q.add(p.replace("ADD. ", ""));
        if (p.contains("SPORTS")) q.add(p.replace("SPORTS", "SPORT"));
        if (p.matches(".* [1-9]")) q.add(p.replaceFirst(" ([1-9])$", " 0$1"));
        if (p.startsWith("BEIN SPORTS MAX")) q.add(p.replace("SPORTS ", ""));
        if (p.contains("+ ")) q.add(p.replace("+ ", "+"));
        if (p.contains("+")) { q.add(p.replace("+", " +")); q.add(p.replace("+", " PLUS")); }
        List<String> out = new ArrayList<>(q);
        return out.size() > 7 ? out.subList(0, 7) : out;
    }
}
