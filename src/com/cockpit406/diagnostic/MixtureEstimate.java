package com.cockpit406.diagnostic;

import java.util.ArrayDeque;

/**
 * Mélange simplifié pour l'utilisateur, d'après la sonde à oxygène à bande étroite (0 à 1 000 mV).
 * Une telle sonde dit seulement de quel côté du mélange idéal on se trouve : pas de valeur de richesse chiffrée.
 * Sur les 5 dernières secondes : si la tension bascule autour de 450 mV, le calculateur règle le mélange (équilibré) ;
 * sinon la moyenne dit pauvre (sous 200 mV) ou riche (au-dessus de 700 mV).
 */
public final class MixtureEstimate {
    public enum Kind { NONE, WARMING, WAITING, BALANCED, LEAN, LEAN_DECEL, RICH, RICH_LOAD }

    public static final double SWITCH_MV = 450, LEAN_MV = 200, RICH_MV = 700, FULL_SCALE_MV = 900;
    public static final long WINDOW_MS = 5000;
    /** Papillon au-delà duquel un mélange riche est attendu (accélération) ; ancien seuil de l'alerte moteur froid, gardé ici. */
    public static final double LOAD_THROTTLE_DEG = 35;
    private static final int MIN_SAMPLES = 4;

    private final ArrayDeque<long[]> samples = new ArrayDeque<>();
    private long lastStamp = Long.MIN_VALUE;
    private Kind kind = Kind.NONE;
    private double average = Double.NaN;

    /** Ajoute une mesure ; stamp = instant de la mesure. Une même mesure n'est comptée qu'une fois. */
    public void add(long stamp, double oxygenMv) {
        if (stamp == lastStamp) return;
        lastStamp = stamp;
        samples.addLast(new long[]{stamp, Math.round(oxygenMv)});
    }

    /** Évalue le mélange à l'instant now. fresh = sonde lue en direct dans cette session. */
    public Kind evaluate(long now, Double coolantC, Double rpm, Double throttleDeg, boolean fresh) {
        while (!samples.isEmpty() && (samples.peekFirst()[0] < now - WINDOW_MS || samples.peekFirst()[0] > now)) samples.removeFirst();
        if (!fresh || samples.size() < MIN_SAMPLES) {
            kind = Kind.NONE;
            average = Double.NaN;
            return kind;
        }
        long sum = 0;
        int crossings = 0;
        long[] previous = null;
        for (long[] sample : samples) {
            sum += sample[1];
            if (previous != null && (previous[1] > SWITCH_MV) != (sample[1] > SWITCH_MV)) crossings++;
            previous = sample;
        }
        average = sum / (double) samples.size();
        boolean decel = throttleDeg != null && throttleDeg < 1 && rpm != null && rpm > 1300;
        boolean load = throttleDeg != null && throttleDeg >= LOAD_THROTTLE_DEG;
        if (crossings > 0) kind = Kind.BALANCED;
        else if (average < LEAN_MV) kind = decel ? Kind.LEAN_DECEL : Kind.LEAN;
        else if (average > RICH_MV) kind = load ? Kind.RICH_LOAD : Kind.RICH;
        else kind = coolantC != null && coolantC < 70 ? Kind.WARMING : Kind.WAITING;
        return kind;
    }

    public Kind kind() { return kind; }

    /** Position du repère sur la jauge, de 0 (pauvre) à 1 (riche) ; NaN sans mesure. */
    public double position() {
        if (Double.isNaN(average)) return Double.NaN;
        return Math.max(0, Math.min(1, average / FULL_SCALE_MV));
    }

    public static String title(Kind kind) {
        switch (kind) {
            case BALANCED: return "Équilibré";
            case LEAN: return "Pauvre";
            case LEAN_DECEL: return "Pauvre · pied levé";
            case RICH: return "Riche";
            case RICH_LOAD: return "Riche · accélération";
            case WARMING: return "Sonde en chauffe";
            case WAITING: return "En attente";
            default: return "—";
        }
    }

    public static String detail(Kind kind) {
        switch (kind) {
            case BALANCED: return "Le calculateur règle le mélange : normal";
            case LEAN: return "Moins d’essence que l’idéal";
            case LEAN_DECEL: return "Normal quand on lâche l’accélérateur";
            case RICH: return "Plus d’essence que l’idéal";
            case RICH_LOAD: return "Normal quand on accélère fort";
            case WARMING: return "Moteur froid : la sonde n’est pas encore active";
            case WAITING: return "Pas encore de réglage visible";
            default: return "Aucune mesure en direct";
        }
    }
}
