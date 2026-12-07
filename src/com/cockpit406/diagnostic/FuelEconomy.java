package com.cockpit406.diagnostic;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;

/**
 * Consommation calculée depuis ce que donne le calculateur moteur, sans aucun réglage (demande du propriétaire :
 * « ya rien à régler ! elle récupère l'info que récupère l'OBD »).
 *
 * 0.12.61 (07/12/2026) : la 0.12.60 (calcul des applis OBD, rendement fixe 85 %) affichait jusqu'à 4 L/100 de plus que
 * l'ordinateur de bord. Sur 26 trajets enregistrés de la 406 (moteur chaud), la « charge » du MP7.0 (groupe 0, ms)
 * correspond à l'air que le calculateur fait entrer : avec deux injections par cycle et les injecteurs Bosch de 182 cm³/min
 * à 14,7, le remplissage obtenu vaut 55 % au ralenti, 66 % de 1 000 à 2 000 tr/min, 74 % de 2 000 à 3 000, 84 % de 3 000
 * à 4 000 et plus de 90 % au-delà : une vraie courbe de V6 24 soupapes. Une seule injection par cycle donnerait 27 à 39 %
 * en pleine charge, impossible ; le rendement fixe de 85 % surestime donc en ville et à bas régime (trajet du 07/12 au
 * matin, 7,9 km à 0 °C : 16,0 L/100 avec la 0.12.60, 11,4 avec la charge, 8,8 avec l'ancienne estimation).
 *
 * Trois façons de compter, selon le calculateur :
 * - V6 3.0 ES9J4, Bosch MP7.0 : configureLoad, charge du calculateur × 2 injections par cycle × 182 cm³/min ;
 * - autres moteurs essence lus (2.0 EW10J4, 2.2 EW12J4, V6 210 ch) : configureAir, pression d'admission, température
 *   d'air, régime et cylindrée, avec la courbe de remplissage ci-dessus mesurée sur le V6 MP7.0 (pas encore vérifiée sur
 *   ces moteurs) ;
 * - 2.2 HDi, Bosch EDC15C2 : configure, quantité de gazole injectée donnée par le calculateur (mg par coup).
 * L'ordinateur de bord de la 406 Coupé n'est pas lisible par la prise diagnostic (aucun BSI, combiné ni afficheur dans
 * la fiche COUPE406 de PP2000). Le réglage sur un repère (calibrateWith…, fill) n'est plus proposé à l'écran ; il reste
 * ici pour les essais.
 */
public final class FuelEconomy {
    /** Au-delà de cet écart entre deux mesures, l'intervalle n'est pas compté (lecture interrompue). */
    public static final long MAX_GAP_MS = 3000;
    /** Fenêtre de la consommation instantanée. */
    public static final long WINDOW_MS = 4000;
    /** En dessous, on affiche des litres par heure plutôt que des litres aux 100 km. */
    public static final double MOVING_KMH = 5;
    public static final double MIN_COMPUTER_KM = 5, MIN_FILL_KM = 20;
    /** Bornes de saisie seulement (fautes de frappe), pas des seuils du véhicule. */
    public static final double INPUT_MIN_L100 = 2, INPUT_MAX_L100 = 40, INPUT_MIN_LITRES = 5, INPUT_MAX_LITRES = 120;

    public static final class Result {
        public final boolean ok;
        public final String message;
        Result(boolean ok, String message) { this.ok = ok; this.message = message; }
    }

    /**
     * Injecteurs essence des 406 Coupé vendues en France (données du propriétaire : catalogues Düsenklinik, Nature et autres).
     * Débit statique par injecteur à 3 bars, valeur retenue. Colonnes : moteur, injecteur, référence PSA, cm³/min, nombre.
     */
    public static final String[][] INJECTORS_406_COUPE = {
        {"2.0 XU10J4R · 135 ch", "Bosch 0 280 155 803", "1984 C4", "200", "4"},
        {"2.0 EW10J4 · 137 ch", "Bosch 0 280 156 328", "1984 E2", "201", "4"},
        {"2.2 EW12J4 · 160 ch", "Sagem 01F004A (Valeo 348005)", "1984 E4", "205", "4"},
        {"3.0 ES9J4 · 194 ch", "Bosch 0 280 155 613", "1984 A3", "182", "6"},
        {"3.0 ES9J4S · 210 ch", "Bosch 0 280 155 994", "1984 E5", "182", "6"},
    };
    /** Ligne ES9J4 du tableau (Bosch MP7.0 0261204407). */
    public static final double INJECTOR_CC_PER_MIN = Double.parseDouble(INJECTORS_406_COUPE[3][3]),
        INJECTORS = Double.parseDouble(INJECTORS_406_COUPE[3][4]), INJECTIONS_PER_INJECTOR_PER_REV = 0.5;
    /** Ancienne estimation (jusqu'à la 0.12.59) : temps d'injection, une injection par cycle. Litres par (ms × tour) ≈ 9,1e-6. */
    public static final double ESTIMATED_FACTOR = INJECTOR_CC_PER_MIN / 1000.0 / 60000.0 * INJECTORS * INJECTIONS_PER_INJECTOR_PER_REV;
    public static final String ESTIMATE_SOURCE = "estimation · injecteurs Bosch 0 280 155 613, 182 cm³/min";

    /** V6 MP7.0 : deux injections par cycle, soit une par injecteur et par tour. Litres par (ms de charge × tour) ≈ 1,82e-5. */
    public static final double LOAD_FACTOR = INJECTOR_CC_PER_MIN / 1000.0 / 60000.0 * INJECTORS;
    public static final String LOAD_SOURCE = "air calculé par le MP7.0 (sa « charge »), 2 injections par cycle, injecteurs 182 cm³/min, mélange 14,7";

    public static final double V6_DISPLACEMENT_M3 = 2.946e-3, STOICHIOMETRIC_AFR = 14.7, PETROL_KG_PER_L = 0.745, AIR_R = 287.05;
    /** Remplissage selon le régime : médianes mesurées sur 26 trajets du V6 MP7.0 de la voiture (charge du calculateur). */
    static final double[][] VE_BY_RPM = {{800, 0.55}, {1500, 0.66}, {2500, 0.74}, {3500, 0.84}, {4500, 0.91}, {5500, 0.95}};

    /** Rendement volumétrique au régime donné (interpolé entre les points mesurés, borné aux extrémités). */
    public static double volumetricEfficiency(double rpm) {
        if (!(rpm > VE_BY_RPM[0][0])) return VE_BY_RPM[0][1];
        for (int i = 1; i < VE_BY_RPM.length; i++) {
            if (rpm <= VE_BY_RPM[i][0]) {
                double[] a = VE_BY_RPM[i - 1], b = VE_BY_RPM[i];
                return a[1] + (b[1] - a[1]) * (rpm - a[0]) / (b[0] - a[0]);
            }
        }
        return VE_BY_RPM[VE_BY_RPM.length - 1][1];
    }

    /** Litres par (remplissage × mbar/K × tour) pour une cylindrée en m³ : ½ cylindrée × 100 Pa/mbar ÷ R ÷ 14,7 ÷ 0,745. */
    public static double airFactor(double displacementM3) {
        return displacementM3 * 100 / (2 * AIR_R) / STOICHIOMETRIC_AFR / PETROL_KG_PER_L;
    }

    /** Réservoir de la 406 Coupé, pour l'autonomie estimée depuis le dernier plein noté. */
    public static final double TANK_LITRES = 70;
    /** Fenêtre de la consommation instantanée du MP7.0 (mesures plus fréquentes). */
    public static final long AIR_WINDOW_MS = 2000;
    /** Moyennes utilisées pour l'autonomie : depuis le plein au-delà de ces km, sinon celle du trajet. */
    public static final double RANGE_FILL_KM = 10, RANGE_TRIP_KM = 2;

    private static final int DOSE = 0, AIR = 1, LOAD = 2;
    private int mode = DOSE;
    private double factor = Double.NaN;      // litres par (dose × tour), réglé sur un repère réel (essais seulement)
    private String source = "";
    private double tripPulse, tripKm;        // depuis l'ouverture de la session moteur
    private double fillPulse, fillKm;        // depuis le dernier plein noté
    private long fillStartedWall = -1;
    private long lastInjectionAt = -1, lastSpeedAt = -1;
    private double lastSpeed = Double.NaN;
    private long lastRpmAt = -1;             // régime lu seul (trame différente de la dose sur certains calculateurs)
    private double lastRpm = Double.NaN;
    private long lastAirAt = -1;             // température d'air lue dans une autre trame que la pression (4MP2 C0)
    private double lastAir = Double.NaN;
    private final ArrayDeque<double[]> window = new ArrayDeque<>(); // {instant, impulsion, durée en s}
    private double estimatedFactor = ESTIMATED_FACTOR;
    private String estimateSource = ESTIMATE_SOURCE;
    private long maxGapMs = MAX_GAP_MS;

    /** Dose lue telle quelle (temps d'injection en ms, ou gazole en mg par coup sur le HDi) : litres par dose × tour. */
    public void configure(double estimatedFactor, String estimateSource, long maxGapMs) {
        this.estimatedFactor = estimatedFactor; this.estimateSource = estimateSource; this.maxGapMs = maxGapMs; mode = DOSE;
    }

    /** V6 3.0 ES9J4, Bosch MP7.0 : charge du calculateur (« load_ms » du groupe 0). */
    public void configureLoad() {
        configure(LOAD_FACTOR, LOAD_SOURCE, MAX_GAP_MS); mode = LOAD;
    }

    /** Autre moteur essence : pression d'admission, température d'air, régime, cylindrée (m³) et courbe de remplissage. */
    public void configureAir(double displacementM3, String source, long maxGapMs) {
        configure(airFactor(displacementM3), source, maxGapMs); mode = AIR;
    }

    /** Calcul par l'air (charge du MP7.0 ou pression d'admission), pas par une dose lue. */
    public boolean airBased() { return mode != DOSE; }
    public boolean loadBased() { return mode == LOAD; }

    public boolean calibrated() { return factor > 0 && !Double.isInfinite(factor); }
    public double factor() { return factor; }
    /** Facteur utilisé : le réglage s'il existe (essais), sinon celui du calcul. */
    public double factorInUse() { return calibrated() ? factor : estimatedFactor; }
    public String source() { return calibrated() ? source : estimateSource; }
    private long windowMs() { return Math.max(WINDOW_MS, maxGapMs); }
    public double tripKm() { return tripKm; }
    public double fillKm() { return fillKm; }
    public double fillPulse() { return fillPulse; }
    public long fillStartedWall() { return fillStartedWall; }

    /** Restauration après redémarrage de PP406. */
    public void restore(double factor, String source, double fillPulse, double fillKm, long fillStartedWall) {
        this.factor = factor > 0 && !Double.isInfinite(factor) ? factor : Double.NaN;
        this.source = source == null ? "" : source;
        this.fillPulse = Math.max(0, fillPulse);
        this.fillKm = Math.max(0, fillKm);
        this.fillStartedWall = fillStartedWall;
    }

    /** Nouvelle session moteur : le trajet repart de zéro. */
    public void beginTrip() {
        tripPulse = 0; tripKm = 0; lastInjectionAt = -1; lastSpeedAt = -1; lastSpeed = Double.NaN; window.clear();
        lastRpmAt = -1; lastRpm = Double.NaN; lastAirAt = -1; lastAir = Double.NaN;
    }

    private static boolean finite(Double v) { return v != null && !v.isNaN() && !v.isInfinite(); }

    /**
     * Une trame décodée du calculateur moteur : dose avec le régime, et/ou vitesse. Une dose lue sans régime (EDC15C2 168 :
     * régime en C7, dose en C8) prend le dernier régime lu, s'il est récent.
     */
    public void sample(Map<String, Double> decoded, long now) {
        if (decoded == null) return;
        Double rpm = decoded.get("rpm"), speed = decoded.get("speed_kmh"), dose;
        if (finite(rpm)) { lastRpm = rpm; lastRpmAt = now; }
        boolean rpmRecent = lastRpmAt >= 0 && now >= lastRpmAt && now - lastRpmAt <= maxGapMs;
        if (mode == LOAD) {
            dose = decoded.get("load_ms");
        } else if (mode == AIR) {
            // Pression d'admission (mbar) sur température d'air (K), × remplissage au régime. Une trame qui a la pression
            // sans la température (4MP2 C0) prend la dernière température lue, si elle est récente.
            Double map = decoded.get("map_mbar"), air = decoded.get("air_r_c");
            if (finite(air) && air > -60 && air < 150) { lastAir = air; lastAirAt = now; }
            else if (lastAirAt >= 0 && now >= lastAirAt && now - lastAirAt <= maxGapMs) air = lastAir;
            else air = null;
            double r = finite(rpm) ? rpm : rpmRecent ? lastRpm : Double.NaN;
            dose = finite(map) && finite(air) && !Double.isNaN(r) ? volumetricEfficiency(r) * map / (air + 273.15) : null;
        } else {
            dose = decoded.get("injection_ms");
            if (dose == null) dose = decoded.get("fuel_mg_stroke");
        }
        if (finite(dose)) {
            if (finite(rpm)) sampleDose(dose, rpm, now);
            else if (rpmRecent) sampleDose(dose, lastRpm, now);
        }
        if (finite(speed)) sampleSpeed(speed, now);
    }

    /** Dose et régime au même instant. */
    public void sampleDose(double dose, double rpm, long now) {
        if (Double.isNaN(dose) || Double.isInfinite(dose) || Double.isNaN(rpm) || Double.isInfinite(rpm)) return;
        if (lastInjectionAt >= 0 && now > lastInjectionAt && now - lastInjectionAt <= maxGapMs) {
            double seconds = (now - lastInjectionAt) / 1000.0;
            double pulse = Math.max(0, dose) * Math.max(0, rpm) / 60.0 * seconds;
            tripPulse += pulse;
            if (fillStartedWall >= 0) fillPulse += pulse;
            window.addLast(new double[]{now, pulse, seconds});
        }
        lastInjectionAt = now;
        while (!window.isEmpty() && window.peekFirst()[0] < now - windowMs()) window.removeFirst();
    }

    /** Vitesse du véhicule lue au calculateur. */
    public void sampleSpeed(double speed, long now) {
        if (Double.isNaN(speed) || Double.isInfinite(speed)) return;
        if (lastSpeedAt >= 0 && now > lastSpeedAt && now - lastSpeedAt <= maxGapMs) {
            double km = Math.max(0, speed) * (now - lastSpeedAt) / 3_600_000.0;
            tripKm += km;
            if (fillStartedWall >= 0) fillKm += km;
        }
        lastSpeedAt = now; lastSpeed = speed;
    }

    /** Débit instantané en litres par heure, ou NaN. */
    public double litresPerHour(long now) {
        if (lastInjectionAt < 0 || now - lastInjectionAt > maxGapMs) return Double.NaN;
        double pulse = 0, seconds = 0;
        for (double[] w : window) if (w[0] >= now - instantWindowMs()) { pulse += w[1]; seconds += w[2]; }
        if (seconds < 0.5) return Double.NaN;
        return factorInUse() * pulse / seconds * 3600;
    }

    /** 2 s sur le MP7.0 ; autres calculateurs lus groupe après groupe : fenêtre plus longue. */
    private long instantWindowMs() { return mode != DOSE && maxGapMs <= MAX_GAP_MS ? AIR_WINDOW_MS : windowMs(); }

    /** Plein noté pour l'autonomie, sans rien régler : le comptage des litres repart de ce plein. */
    public void startFill(long wall) { fillStartedWall = wall; fillPulse = 0; fillKm = 0; }

    /** Litres restants estimés depuis le dernier plein noté (réservoir de 70 L), ou NaN sans plein noté. */
    public double remainingLitres() {
        if (fillStartedWall < 0) return Double.NaN;
        return Math.max(0, TANK_LITRES - factorInUse() * fillPulse);
    }

    /** Moyenne depuis le plein noté (au-delà de 10 km lus), sinon celle du trajet (au-delà de 2 km), sinon NaN. */
    public double rangeAverage() {
        if (fillStartedWall >= 0 && fillKm >= RANGE_FILL_KM && fillPulse > 0) return factorInUse() * fillPulse / fillKm * 100;
        if (tripKm >= RANGE_TRIP_KM && tripPulse > 0) return factorInUse() * tripPulse / tripKm * 100;
        return Double.NaN;
    }

    /** Kilomètres restants estimés jusqu'à la panne sèche, ou NaN. */
    public double rangeKm() {
        double litres = remainingLitres(), average = rangeAverage();
        if (Double.isNaN(litres) || Double.isNaN(average) || average <= 0) return Double.NaN;
        return litres / average * 100;
    }

    /** Consommation instantanée en litres aux 100 km quand la voiture roule, sinon NaN. */
    public double litresPer100(long now) {
        double perHour = litresPerHour(now);
        if (Double.isNaN(perHour) || lastSpeedAt < 0 || now - lastSpeedAt > maxGapMs || !(lastSpeed >= MOVING_KMH)) return Double.NaN;
        return perHour / lastSpeed * 100;
    }

    public boolean moving(long now) { return lastSpeedAt >= 0 && now - lastSpeedAt <= maxGapMs && lastSpeed >= MOVING_KMH; }
    /** Une dose a été lue récemment : la consommation instantanée est disponible. */
    public boolean live(long now) { return lastInjectionAt >= 0 && now - lastInjectionAt <= maxGapMs; }

    /** Moyenne du trajet en cours, ou NaN. */
    public double tripAverage() {
        if (tripKm < 0.5) return Double.NaN;
        return factorInUse() * tripPulse / tripKm * 100;
    }

    /** Litres consommés pendant le trajet en cours, ou NaN. */
    public double tripLitres() { return factorInUse() * tripPulse; }

    /** Réglage sur la moyenne affichée par l'ordinateur de bord, remis à zéro au départ de ce trajet (essais seulement). */
    public Result calibrateWithComputer(double averageL100, String date) {
        return calibrateWithReference(averageL100, "ordinateur de bord", "l’ordinateur de bord", date);
    }

    /**
     * Réglage sur une moyenne de référence remise à zéro au départ de ce trajet (essais seulement, plus proposé à l'écran).
     * reference = nom enregistré dans la source du réglage ; shownAs = même nom dans une phrase (« l’OBD2 »).
     */
    public Result calibrateWithReference(double averageL100, String reference, String shownAs, String date) {
        if (!(averageL100 >= INPUT_MIN_L100 && averageL100 <= INPUT_MAX_L100))
            return new Result(false, "Moyenne à vérifier : tape la valeur affichée, par exemple 9,4.");
        if (tripKm < MIN_COMPUTER_KM)
            return new Result(false, String.format(Locale.FRANCE, "Trajet trop court : %.1f km lus. Roule au moins %.0f km avec PP406 branchée.", tripKm, MIN_COMPUTER_KM));
        if (tripPulse <= 0) return new Result(false, "Aucune injection lue pendant ce trajet.");
        factor = averageL100 * tripKm / 100 / tripPulse;
        source = reference + " · " + date;
        return new Result(true, String.format(Locale.FRANCE, "Réglée sur %.1f L/100 pour %.1f km lus. PP406 affichera désormais la même consommation que %s.", averageL100, tripKm, shownAs));
    }

    /**
     * Plein fait (à ras, au premier déclic), essais seulement. Le premier plein lance le comptage ; le suivant règle le facteur.
     * realKm : kilomètres du compteur journalier depuis le plein précédent, facultatif (null).
     */
    public Result fill(double litres, Double realKm, long wall, String date) {
        if (fillStartedWall < 0) {
            fillStartedWall = wall; fillPulse = 0; fillKm = 0;
            return new Result(true, "Plein noté : PP406 compte maintenant jusqu’au prochain plein. Au prochain plein à ras, tape les litres de la pompe.");
        }
        if (!(litres >= INPUT_MIN_LITRES && litres <= INPUT_MAX_LITRES)) return new Result(false, "Litres à vérifier : tape la quantité affichée par la pompe.");
        double read = fillKm, pulse = fillPulse;
        fillStartedWall = wall; fillPulse = 0; fillKm = 0;
        if (pulse <= 0 || read < MIN_FILL_KM)
            return new Result(false, String.format(Locale.FRANCE, "Seulement %.0f km lus par PP406 depuis le plein précédent : pas assez pour régler. Le comptage repart de ce plein.", read));
        double coverage = 1;
        if (realKm != null && realKm > 0) coverage = Math.min(1, read / realKm);
        if (coverage < 0.5)
            return new Result(false, String.format(Locale.FRANCE, "PP406 n’a lu que %.0f %% des kilomètres depuis le plein précédent : réglage pas assez sûr. Le comptage repart de ce plein.", coverage * 100));
        factor = litres * coverage / pulse;
        source = "plein · " + date;
        return new Result(true, String.format(Locale.FRANCE, "Réglée sur le plein : %.1f L pour %.0f km lus%s. Moyenne depuis le plein précédent : %.1f L/100.",
            litres, read, coverage < 1 ? String.format(Locale.FRANCE, " (%.0f %% des km réels)", coverage * 100) : "", litres * coverage / read * 100));
    }
}
