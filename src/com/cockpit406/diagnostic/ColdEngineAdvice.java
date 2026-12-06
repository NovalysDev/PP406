package com.cockpit406.diagnostic;

/**
 * Conseils moteur froid, d'après la température d'eau, le régime et l'angle papillon lus en direct.
 * Seuils demandés par le propriétaire : 2 000 tr/min sous 30 °C, 2 800 tr/min de 40 à 80 °C.
 * Entre 30 et 40 °C (non précisé), la limite monte progressivement de 2 000 à 2 800 tr/min.
 * Lecture seule : aucune commande n'est envoyée au calculateur.
 */
public final class ColdEngineAdvice {
    public enum State { HIDDEN, COLD, WARNING, WARM_MESSAGE }
    public enum Cause { NONE, THROTTLE, RPM }

    /** Eau à partir de laquelle le moteur est considéré chaud. */
    public static final double WARM_C = 80;
    /** Sous cette eau, un moteur déjà déclaré chaud redevient froid (évite le clignotement autour de 80 °C). */
    public static final double COLD_AGAIN_C = 75;
    /** Angle papillon considéré comme un appui fort tant que le moteur est froid. */
    public static final double HARD_THROTTLE_DEG = 35;
    public static final long WARNING_HOLD_MS = 4000, OK_MESSAGE_MS = 8000, VOICE_PAUSE_MS = 30000;

    private boolean warm, seenCold;
    private long warningUntil = Long.MIN_VALUE, okUntil = Long.MIN_VALUE, lastWarningVoice = Long.MIN_VALUE;
    private State state = State.HIDDEN;
    private Cause cause = Cause.NONE;
    private double coolant = Double.NaN;
    private boolean speakWarning, speakOk;

    /** Régime maximal conseillé pour cette température d'eau ; Integer.MAX_VALUE quand le moteur est chaud. */
    public static int rpmLimit(double coolantC) {
        if (coolantC < 30) return 2000;
        if (coolantC < 40) return (int) Math.round(2000 + (coolantC - 30) * 80);
        if (coolantC < WARM_C) return 2800;
        return Integer.MAX_VALUE;
    }

    /**
     * Met à jour l'état avec les dernières valeurs. fresh = valeurs moteur reçues en direct dans cette session.
     * Retourne l'état à afficher.
     */
    public State update(Double coolantC, Double rpm, Double throttleDeg, boolean fresh, long now) {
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
        if (rpm != null && rpm > rpmLimit(coolantC)) detected = Cause.RPM;
        else if (throttleDeg != null && throttleDeg >= HARD_THROTTLE_DEG) detected = Cause.THROTTLE;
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
    /** Vrai une seule fois, au moment où l'alerte moteur froid apparaît (au plus toutes les 30 s). */
    public boolean speakWarning() { return speakWarning; }
    /** Vrai une seule fois, au moment où le message « température OK » apparaît. */
    public boolean speakOk() { return speakOk; }
}
