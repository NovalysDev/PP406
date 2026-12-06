package com.cockpit406.diagnostic;

import java.util.Locale;

/**
 * Couleur du témoin batterie d'après la tension lue en direct par le calculateur moteur (demande du propriétaire du 06/12/2026 :
 * vert si la tension est bonne, rouge si elle est mauvaise).
 *
 * Plages : repères généraux d'une batterie 12 V au plomb, pas des seuils Peugeot.
 * Moteur tournant (au moins 500 tr/min) : charge correcte de 13,0 à 15,0 V, ou les limites personnelles « Tension calculateur »
 * réglées dans Valeurs → Alertes. Moteur arrêté, contact mis : au moins 12,0 V.
 * Relevés de la 406 (tension calculateur, 15/11 et 05/12/2026) : 13,3 à 14,3 V en roulant, 12,3 V contact mis, 9,5 V au démarreur,
 * creux d'au plus 1,4 s juste après le démarrage. D'où : rien n'est jugé au démarreur ni pendant les 10 s qui suivent un démarrage,
 * et le rouge n'apparaît qu'après 5 s de tension hors plage. Lecture seule : aucune commande n'est envoyée au calculateur.
 */
public final class BatteryVoltageLight {
    public enum Color { OFF, GREEN, RED }

    public static final double RUNNING_LOW_V = 13.0, RUNNING_HIGH_V = 15.0, STOPPED_LOW_V = 12.0;
    public static final int RUNNING_RPM = 500;
    public static final long RED_AFTER_MS = 5000, GREEN_AFTER_MS = 2000, START_GRACE_MS = 10000;

    private Color color = Color.OFF;
    private long badSince = Long.MIN_VALUE, okSince = Long.MIN_VALUE, startedAt = Long.MIN_VALUE;
    private Boolean wasRunning;
    private double volts = Double.NaN, rpm = Double.NaN, low = Double.NaN, high = Double.NaN;
    private boolean judged;

    /**
     * fresh = tension et régime reçus en direct dans cette session. personalLow/personalHigh = limites réglées par l'utilisateur
     * pour la tension (null si absentes) ; elles remplacent la plage moteur tournant.
     */
    public Color update(Double voltsNow, Double rpmNow, boolean fresh, Double personalLow, Double personalHigh, long now) {
        if (!fresh || !ValueAlerts.finite(voltsNow) || !ValueAlerts.finite(rpmNow)) {
            reset();
            return color;
        }
        volts = voltsNow;
        rpm = rpmNow;
        boolean running = rpmNow >= RUNNING_RPM;
        // Le délai de démarrage ne vaut que si l'arrêt a été vu dans cette lecture ; une lecture ouverte moteur tournant est jugée tout de suite.
        if (running && Boolean.FALSE.equals(wasRunning)) startedAt = now;
        if (!running) startedAt = Long.MIN_VALUE;
        wasRunning = running;
        boolean cranking = rpmNow > 0 && !running;
        boolean settling = running && startedAt != Long.MIN_VALUE && now - startedAt < START_GRACE_MS;
        if (running) {
            low = ValueAlerts.finite(personalLow) ? personalLow : RUNNING_LOW_V;
            high = ValueAlerts.finite(personalHigh) ? personalHigh : RUNNING_HIGH_V;
        } else {
            low = STOPPED_LOW_V;
            high = RUNNING_HIGH_V;
        }
        if (cranking || settling) {
            judged = false;
            badSince = Long.MIN_VALUE;
            okSince = Long.MIN_VALUE;
            return color;
        }
        judged = true;
        if (voltsNow >= low && voltsNow <= high) {
            badSince = Long.MIN_VALUE;
            if (okSince == Long.MIN_VALUE) okSince = now;
            if (color == Color.OFF || now - okSince >= GREEN_AFTER_MS) color = Color.GREEN;
        } else {
            okSince = Long.MIN_VALUE;
            if (badSince == Long.MIN_VALUE) badSince = now;
            if (now - badSince >= RED_AFTER_MS) color = Color.RED;
        }
        return color;
    }

    private void reset() {
        color = Color.OFF;
        badSince = okSince = startedAt = Long.MIN_VALUE;
        wasRunning = null;
        volts = rpm = low = high = Double.NaN;
        judged = false;
    }

    public Color color() { return color; }

    /** Dernière mesure et plage appliquée, pour l'aide du témoin. */
    public String explanation() {
        if (Double.isNaN(volts)) return "Aucune tension reçue en direct du calculateur moteur.";
        String state = rpm >= RUNNING_RPM ? "moteur tournant" : rpm > 0 ? "démarreur" : "moteur arrêté, contact mis";
        String text = String.format(Locale.FRANCE, "Dernière mesure : %.1f V à %.0f tr/min (%s).", volts, rpm, state);
        if (!judged) return text + "\nPas de jugement au démarreur ni dans les 10 s qui suivent le démarrage.";
        return text + String.format(Locale.FRANCE, "\nPlage appliquée : %.1f à %.1f V.", low, high);
    }
}
