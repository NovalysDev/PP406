package com.cockpit406.diagnostic;

/**
 * Conseils moteur froid, d'après la température d'eau, le régime et l'angle papillon (essence) ou la position de la
 * pédale (diesel HDi) lus en direct.
 * Seuils demandés par le propriétaire : alerte au-dessus de 2 000 tr/min sous 40 °C, au-dessus de 2 800 tr/min de 40 à 80 °C.
 * HDi (demande du 06/12/2026 : « plus bas pour le moteur qui tourne moins vite ») : mêmes seuils rapportés au début de la
 * zone rouge (5 000 tr/min au lieu de 6 400), soit 1 600 et 2 200 tr/min.
 * Lecture seule : aucune commande n'est envoyée au calculateur.
 */
public final class ColdEngineAdvice {
    public enum State { HIDDEN, COLD, WARNING, WARM_MESSAGE }
    public enum Cause { NONE, THROTTLE, PEDAL, RPM }

    /** Eau à partir de laquelle le moteur est considéré chaud. */
    public static final double WARM_C = 80;
    /** Sous cette eau, un moteur déjà déclaré chaud redevient froid (évite le clignotement autour de 80 °C). */
    public static final double COLD_AGAIN_C = 75;
    /**
     * Angle papillon considéré comme un appui fort tant que le moteur est froid, même sous la limite de régime
     * (demande du propriétaire du 06/12/2026 : « pédale appuyée fort pour partir fort », même message).
     * Relevés de la 406 moteur froid (05/12/2026) : départs normaux 20 à 29,6°, accélérations franches 30 à 49°, plein gaz 80°.
     */
    public static final double HARD_THROTTLE_DEG = 30;
    /**
     * HDi (pas de papillon, pédale en %) : même part de la course que 30° sur 80° de papillon du V6, sur la course réelle de
     * la pédale donnée par PP2000 pour l'EDC15C2 (« pied levé : 6.25% - pied à fond 87.5% ») :
     * 6,25 + 30/80 × (87,5 − 6,25) = 36,7 → 37 %. Jamais vérifié sur un HDi.
     */
    public static final double HARD_PEDAL_PCT = 37;
    /** Régimes conseillés moteur froid pour l'essence (règle du propriétaire) et pour le HDi (même règle × 5 000 / 6 400). */
    public static final int PETROL_COLD_RPM = 2000, PETROL_WARMING_RPM = 2800, DIESEL_COLD_RPM = 1600, DIESEL_WARMING_RPM = 2200;
    public static final long WARNING_HOLD_MS = 4000, OK_MESSAGE_MS = 8000, VOICE_PAUSE_MS = 30000;

    private boolean warm, seenCold, diesel;
    private long warningUntil = Long.MIN_VALUE, okUntil = Long.MIN_VALUE, lastWarningVoice = Long.MIN_VALUE;
    private State state = State.HIDDEN;
    private Cause cause = Cause.NONE;
    private double coolant = Double.NaN;
    private boolean speakWarning, speakOk;

    /** Régime maximal conseillé pour cette température d'eau sur un moteur essence ; Integer.MAX_VALUE quand il est chaud. */
    public static int rpmLimit(double coolantC) {
        return rpmLimit(coolantC, false);
    }

    /** Régime maximal conseillé ; diesel = HDi (régimes plus bas). Integer.MAX_VALUE quand le moteur est chaud. */
    public static int rpmLimit(double coolantC, boolean diesel) {
        // Règle redonnée par le propriétaire le 06/12/2026 : au-dessus de 2 000 tr/min sous 40 °C,
        // au-dessus de 2 800 tr/min de 40 à 80 °C (l'ancienne montée progressive entre 30 et 40 °C est retirée).
        if (coolantC >= WARM_C) return Integer.MAX_VALUE;
        if (coolantC < 40) return diesel ? DIESEL_COLD_RPM : PETROL_COLD_RPM;
        return diesel ? DIESEL_WARMING_RPM : PETROL_WARMING_RPM;
    }

    /** V6 MP7.0 et autres essence : papillon en degrés. */
    public State update(Double coolantC, Double rpm, Double throttleDeg, boolean fresh, long now) {
        return update(coolantC, rpm, throttleDeg, null, false, fresh, now);
    }

    /**
     * Met à jour l'état avec les dernières valeurs. fresh = valeurs moteur reçues en direct dans cette session.
     * pedalPct : position de la pédale en % (HDi), null si absente. diesel : seuils HDi.
     * Retourne l'état à afficher.
     */
    public State update(Double coolantC, Double rpm, Double throttleDeg, Double pedalPct, boolean diesel, boolean fresh, long now) {
        speakWarning = false;
        speakOk = false;
        State previous = state;
        if (!fresh || coolantC == null) {
            state = State.HIDDEN;
            cause = Cause.NONE;
            warningUntil = Long.MIN_VALUE;
            okUntil = Long.MIN_VALUE;
            return state;
        }
        if (diesel != this.diesel) {
            // Autre moteur lu en direct : on repart de zéro (pas de « Température OK » hérité de l'autre voiture).
            this.diesel = diesel;
            warm = false;
            seenCold = false;
        }
        coolant = coolantC;
        if (warm && coolantC < COLD_AGAIN_C) warm = false;
        if (!warm && coolantC >= WARM_C) {
            warm = true;
            warningUntil = Long.MIN_VALUE;
            cause = Cause.NONE;
            // Le message « température OK » n'apparaît que si le moteur a été vu froid pendant cette lecture.
            if (seenCold) okUntil = now + OK_MESSAGE_MS;
            seenCold = false;
        }
        if (warm) {
            state = now < okUntil ? State.WARM_MESSAGE : State.HIDDEN;
            speakOk = state == State.WARM_MESSAGE && previous != State.WARM_MESSAGE;
            return state;
        }
        seenCold = true;
        okUntil = Long.MIN_VALUE;
        Cause detected = Cause.NONE;
        if (rpm != null && rpm > rpmLimit(coolantC, diesel)) detected = Cause.RPM;
        else if (throttleDeg != null && throttleDeg >= HARD_THROTTLE_DEG) detected = Cause.THROTTLE;
        else if (pedalPct != null && pedalPct >= HARD_PEDAL_PCT) detected = Cause.PEDAL;
        if (detected != Cause.NONE) {
            cause = detected;
            warningUntil = now + WARNING_HOLD_MS;
        }
        state = now < warningUntil ? State.WARNING : State.COLD;
        if (state == State.WARNING && previous != State.WARNING
                && (lastWarningVoice == Long.MIN_VALUE || now - lastWarningVoice >= VOICE_PAUSE_MS)) {
            speakWarning = true;
            lastWarningVoice = now;
        }
        return state;
    }

    public State state() { return state; }
    public Cause cause() { return cause; }
    public double coolant() { return coolant; }
    /** Vrai quand les seuils HDi sont appliqués. */
    public boolean diesel() { return diesel; }
    /** Régime conseillé pour la dernière température lue et le moteur suivi. */
    public int rpmLimit() { return rpmLimit(coolant, diesel); }
    /** Vrai une seule fois, au moment où l'alerte moteur froid apparaît (au plus toutes les 30 s). */
    public boolean speakWarning() { return speakWarning; }
    /** Vrai une seule fois, au moment où le message « température OK » apparaît. */
    public boolean speakOk() { return speakOk; }
}
