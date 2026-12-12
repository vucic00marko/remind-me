package com.vucic.remindme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The phone-side twin of integrations/places.py + tasks.location_due: a fix in,
 * the alerts it earns out. No Android, no JSON, no clock of its own -- the
 * service passes everything in, so every rule below is a JUnit test
 * (app/src/test/.../EngineTest.java) rather than a walk past a pharmacy.
 *
 * WHY A SECOND COPY OF THE RULES AT ALL. The server already turns fixes into
 * edges and sends Signal messages. But that path is phone -> Render -> PC ->
 * Signal, and every hop can be asleep or offline: Render's free plan sleeps
 * after 15 minutes, the PC may be off, the phone may have no data in a
 * basement shop. The one thing that is always there when he walks past the
 * pharmacy is the phone. So the phone carries the list (places + points +
 * errands, see Store) and decides by itself; the server copy stays the one
 * that sends Signal messages, and the two agree because they run the same
 * rules:
 *
 *   * distance to the NEAREST point of a place; inside when <= radius_m,
 *     outside when > radius_m + hysteresis_m, unchanged in the band between --
 *     without the band, a phone standing on the edge rings every 15 seconds;
 *   * no edge on first sight: the first fix after alerts are switched on only
 *     records which side of every place he is on (places.py "WHY NO EDGE ON
 *     FIRST SIGHT" -- turning alerts on next to a pharmacy is not "arriving");
 *   * enter speaks for errands `on: near`, leave for errands `on: leave`;
 *     a place with no matching errand is silent unless it carries `always`
 *     (enter only -- "always tell me when I pass Lilly" is about arriving; a
 *     second ring on the way out would be the noise this exists to avoid);
 *   * `alert: off` silences a place without deleting it;
 *   * phone-side cooldown: one alert per place+edge per 30 minutes, so the
 *     walk out of the shop and back in for the forgotten receipt is quiet;
 *   * an `@once` errand is alerted once per (place, text), and stays
 *     forgotten until the list stops carrying it (Store prunes the set when a
 *     new list arrives) -- that is tasks.py's "held back forever after its
 *     first delivery", with "forever" ending when he ticks the line off.
 */
final class Engine {

    /** Fixes worse than this say nothing about a 100 m circle (places.py MAX_ACCURACY_M). */
    static final double MAX_ACCURACY_M = 400;
    /** The default band past the radius before "left" (places.py HYSTERESIS_M). */
    static final double DEFAULT_HYSTERESIS_M = 75;
    /** One alert per place and edge inside this window. */
    static final long COOLDOWN_MS = 30L * 60 * 1000;

    private Engine() {}

    // -- the shapes ---------------------------------------------------------

    static final class Errand {
        final String text;
        final String on;      // "near" | "leave"
        final boolean once;

        Errand(String text, String on, boolean once) {
            this.text = text;
            this.on = on;
            this.once = once;
        }
    }

    static final class Place {
        String name = "";            // casefolded, the key everything matches on
        String kind = "point";       // point | category | chain
        String query = "";
        double radius = 100;
        String alert = "alarm";      // alarm | call | notify | off
        boolean always = false;
        final List<double[]> points = new ArrayList<>();   // {lat, lon}
        final List<String> labels = new ArrayList<>();     // same index as points
        final List<Errand> errands = new ArrayList<>();
        final List<String> filters = new ArrayList<>();    // Overpass tag filters
        boolean local = false;       // carries an edit not yet confirmed by the server

        void addPoint(double lat, double lon, String label) {
            points.add(new double[] {lat, lon});
            labels.add(label == null || label.isEmpty() ? name : label);
        }

        /** "pharmacy" -> "Pharmacy": the name as a heading, not as a key. */
        String title() {
            if (name.isEmpty()) return "Place";
            return Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }
    }

    /** What a place looks like from where he stands. */
    static final class Near {
        final double distance;
        final String label;
        final double lat;
        final double lon;

        Near(double distance, String label, double lat, double lon) {
            this.distance = distance;
            this.label = label;
            this.lat = lat;
            this.lon = lon;
        }
    }

    /** Everything the engine remembers between fixes. The caller persists it. */
    static final class State {
        final Map<String, Boolean> inside = new HashMap<>();
        final Map<String, Long> cooldown = new HashMap<>();   // "place|enter" -> ms
        final Set<String> once = new HashSet<>();             // "place\ttext"
        /** True right after alerts are switched on: the next fix only records sides. */
        boolean initPending = true;
        long updatedAt = 0;
    }

    /** One alert to raise. */
    static final class Hit {
        final Place place;
        final String edge;          // "enter" | "leave"
        final Near near;
        final List<String> errands;
        final String style;

        Hit(Place place, String edge, Near near, List<String> errands) {
            this.place = place;
            this.edge = edge;
            this.near = near;
            this.errands = errands;
            this.style = place.alert;
        }

        /** "Lilly, Bulevar 45 · 80 m" for a kind of place, "80 m" for a spot. */
        String detail() {
            String dist = Math.round(near.distance) + " m";
            if ("point".equals(place.kind)) return dist;
            return near.label + " · " + dist;
        }
    }

    // -- arithmetic ---------------------------------------------------------

    /** Great-circle distance in metres. Haversine, exact enough at city scale. */
    static double distance(double lat1, double lon1, double lat2, double lon2) {
        double r = 6_371_000.0;
        double p1 = Math.toRadians(lat1), p2 = Math.toRadians(lat2);
        double dp = p2 - p1, dl = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * r * Math.asin(Math.sqrt(Math.min(1.0, a)));
    }

    /** The closest of a place's points, or null when it has none yet. */
    static Near nearest(Place place, double lat, double lon) {
        Near best = null;
        for (int i = 0; i < place.points.size(); i++) {
            double[] p = place.points.get(i);
            double d = distance(lat, lon, p[0], p[1]);
            if (best == null || d < best.distance) {
                best = new Near(d, place.labels.get(i), p[0], p[1]);
            }
        }
        return best;
    }

    /** Distance to the closest point of ANY place. */
    static double closestAny(List<Place> places, double lat, double lon) {
        double best = Double.MAX_VALUE;
        for (Place p : places) {
            Near n = nearest(p, lat, lon);
            if (n != null && n.distance < best) best = n.distance;
        }
        return best;
    }

    /**
     * Could this place ring on its next edge? The same gates observe() applies,
     * asked ahead of time: not `off`; and `always`, or a `near` errand not yet
     * delivered (@once), or a `leave` errand not yet delivered while he is
     * inside (outside, a leave errand needs an enter first, and an enter there
     * is silent). Cooldowns are left out -- they end within half an hour.
     */
    static boolean canAlert(Place p, State state) {
        if ("off".equals(p.alert)) return false;
        if (p.always) return true;
        boolean inside = Boolean.TRUE.equals(state.inside.get(p.name));
        for (Errand e : p.errands) {
            if (e.once && state.once.contains(p.name + "\t" + e.text)) continue;
            if ("near".equals(e.on) || inside) return true;
        }
        return false;
    }

    /**
     * Distance to the closest point of a place that could ring -- drives the
     * fast/slow GPS mode. Not closestAny: with a `pharmacy` category listed,
     * 643 Belgrade pharmacies put 84% of the city within 1.5 km of one, so a
     * place with no open errand kept GPS on its 15 s cadence all day, for an
     * alert that could not happen (review finding N3, 2026-10-20).
     */
    static double closestAlerting(List<Place> places, double lat, double lon, State state) {
        double best = Double.MAX_VALUE;
        for (Place p : places) {
            if (!canAlert(p, state)) continue;
            Near n = nearest(p, lat, lon);
            if (n != null && n.distance < best) best = n.distance;
        }
        return best;
    }

    // -- the rules ----------------------------------------------------------

    /**
     * Feed one fix; return the alerts it earns. `state` is updated in place.
     *
     * A fix with accuracy worse than MAX_ACCURACY_M is ignored outright (not
     * even the first-fix initialisation uses it), because "somewhere within
     * 600 m" cannot tell which side of a 100 m circle he is on.
     */
    static List<Hit> observe(List<Place> places, double lat, double lon, double acc,
                             long nowMs, State state, double hysteresis) {
        List<Hit> out = new ArrayList<>();
        if (acc > MAX_ACCURACY_M || Double.isNaN(lat) || Double.isNaN(lon)) return out;
        boolean init = state.initPending;
        state.initPending = false;
        state.updatedAt = nowMs;
        for (Place place : places) {
            Near near = nearest(place, lat, lon);
            if (near == null) continue;     // a kind of place with no points yet
            boolean nowInside;
            if (near.distance <= place.radius) nowInside = true;
            else if (near.distance > place.radius + hysteresis) nowInside = false;
            else continue;                  // the band: no change, which is its point
            Boolean known = state.inside.put(place.name, nowInside);
            if (init || known == null || known == nowInside) continue;

            String edge = nowInside ? "enter" : "leave";
            if ("off".equals(place.alert)) continue;
            String wanted = nowInside ? "near" : "leave";
            List<String> texts = new ArrayList<>();
            List<String> onceKeys = new ArrayList<>();
            for (Errand e : place.errands) {
                if (!wanted.equals(e.on)) continue;
                String k = place.name + "\t" + e.text;
                if (e.once && state.once.contains(k)) continue;
                texts.add(e.text);
                if (e.once) onceKeys.add(k);
            }
            if (texts.isEmpty() && !(place.always && nowInside)) continue;

            String ck = place.name + "|" + edge;
            Long last = state.cooldown.get(ck);
            if (last != null && nowMs - last < COOLDOWN_MS) continue;
            state.cooldown.put(ck, nowMs);
            state.once.addAll(onceKeys);
            out.add(new Hit(place, edge, near, texts));
        }
        return out;
    }

    /**
     * Forget @once deliveries the list no longer carries. Called whenever a new
     * list arrives: when he ticks "buy aspirin @once" off, the line leaves the
     * list, and the next "buy aspirin @once" is a new errand that may ring.
     */
    static void pruneOnce(State state, List<Place> places) {
        Set<String> live = new HashSet<>();
        for (Place p : places) {
            for (Errand e : p.errands) {
                if (e.once) live.add(p.name + "\t" + e.text);
            }
        }
        state.once.retainAll(live);
    }

    /** Drop cooldowns that have run out, so the state file does not grow forever. */
    static void pruneCooldowns(State state, long nowMs) {
        // An explicit iterator, not removeIf: that is API 24 and minSdk is 22.
        java.util.Iterator<Long> it = state.cooldown.values().iterator();
        while (it.hasNext()) {
            Long t = it.next();
            if (t == null || nowMs - t >= COOLDOWN_MS) it.remove();
        }
    }
}
