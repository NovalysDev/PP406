package com.cockpit406.diagnostic;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.Map;

/**
 * Consommation calculée depuis la dose injectée (temps d'injection sur essence, quantité en mg par coup sur diesel)
 * et le régime lus au calculateur moteur. Depuis la 0.12.60, le V6 MP7.0 utilise le calcul des applis OBD (configureAir,
 * pression d'admission / température d'air / régime) et plus aucun réglage ; l'historique ci-dessous reste pour le
 * temps d'injection, gardé pour les autres moteurs. Par défaut le V6 3.0 ES9J4 à calculateur Bosch MP7.0 0261204407 ;
 * les autres calculateurs lus sont décrits dans EngineFrameDecoder et réglés par configure().
 * Estimation de départ du V6 : injecteurs Bosch 0 280 155 613 (PSA 1984 A3), 182 cm³/min à 3 bars (catalogues : 176 à 182,
 * référence donnée par le propriétaire), 6 injecteurs, une injection par injecteur et par cycle (commande par paires
 * 1/5, 2/6, 3/4, cylindres à un tour d'écart). Le temps mort d'ouverture n'est pas connu : l'estimation est affichée
 * avec « ≈ » jusqu'au réglage sur un repère réel (moyenne de l'ordinateur de bord ou de l'OBD2 sur un trajet, ou litres d'un plein).
 * Le calculateur commande les injecteurs par paires sur trois sorties (documentation Citroën MP7.0, B1HA2BP0) ; le document ne dit pas
 * si chaque paire injecte une fois par cycle ou à chaque tour. Sur les trajets enregistrés de la 406 (15/11 et 05/12/2026),
 * l'hypothèse « une fois par cycle » donne 6,5 à 7,0 L/100 de moyenne : si le calculateur injecte à chaque tour, la vraie
 * consommation est le double. Le réglage sur un repère réel corrige les deux cas.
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
     * Débit statique par injecteur à 3 bars, valeur retenue. Le débit ne suffit pas : la consommation = débit × temps
     * d'ouverture × nombre d'injections, et ce temps d'ouverture doit être lu en direct au calculateur. PP406 ne le lit
     * aujourd'hui que sur le Bosch MP7.0 0261204407 (ES9J4) ; les lecteurs Sagem S2000, Bosch ME7.4.x et Magneti Marelli
     * lisent l'identification et les défauts. Le 2.2 HDi (Bosch 0 445 110 036, rampe commune) se calcule autrement :
     * le calculateur donne directement la quantité injectée.
     * Colonnes : moteur, injecteur, référence PSA, cm³/min à 3 bars, nombre d'injecteurs.
     */
    public static final String[][] INJECTORS_406_COUPE = {
        {"2.0 XU10J4R · 135 ch", "Bosch 0 280 155 803", "1984 C4", "200", "4"},
        {"2.0 EW10J4 · 137 ch", "Bosch 0 280 156 328", "1984 E2", "201", "4"},
        {"2.2 EW12J4 · 160 ch", "Sagem 01F004A (Valeo 348005)", "1984 E4", "205", "4"},
        {"3.0 ES9J4 · 194 ch", "Bosch 0 280 155 613", "1984 A3", "182", "6"},
        {"3.0 ES9J4S · 210 ch", "Bosch 0 280 155 994", "1984 E5", "182", "6"},
    };
    /** Ligne ES9J4 du tableau : seul moteur dont PP406 lit le temps d'injection (Bosch MP7.0 0261204407). */
    public static final double INJECTOR_CC_PER_MIN = Double.parseDouble(INJECTORS_406_COUPE[3][3]),
        INJECTORS = Double.parseDouble(INJECTORS_406_COUPE[3][4]), INJECTIONS_PER_INJECTOR_PER_REV = 0.5;
    /** Litres par (ms d'injection × tour moteur) d'après le débit Bosch : ≈ 9,1e-6. */
    public static final double ESTIMATED_FACTOR = INJECTOR_CC_PER_MIN / 1000.0 / 60000.0 * INJECTORS * INJECTIONS_PER_INJECTOR_PER_REV;
    public static final String ESTIMATE_SOURCE = "estimation · injecteurs Bosch 0 280 155 613, 182 cm³/min";

    /*
     * V6 MP7.0 sans débitmètre d'air : même calcul qu'une appli OBD (demande du propriétaire du 06/12/2026, « elle récupère
     * l'info que récupère l'OBD », sans réglage). Air aspiré par tour = ½ cylindrée × rendement volumétrique × P / (R·T),
     * carburant = air ÷ 14,7, litres = kg ÷ densité. Pression tubulure, température d'air et régime lus au calculateur.
     * L'ordinateur de bord de la 406 Coupé n'est pas lisible par la prise diagnostic (aucun BSI, combiné ni afficheur dans
     * la fiche COUPE406 de PP2000).
     */
    public static final double V6_DISPLACEMENT_M3 = 2.946e-3, OBD_VOLUMETRIC_EFFICIENCY = 0.85, STOICHIOMETRIC_AFR = 14.7,
        PETROL_KG_PER_L = 0.745, AIR_R = 287.05;
    /** Litres par (mbar/K × tour) : ≈ 3,98e-5. */
    public static final double AIR_FACTOR = OBD_VOLUMETRIC_EFFICIENCY * V6_DISPLACEMENT_M3 * 100 / (2 * AIR_R) / STOICHIOMETRIC_AFR / PETROL_KG_PER_L;
    public static final String AIR_SOURCE = "calcul des applis OBD : pression d’admission, température d’air et régime, 2 946 cm³, rendement 85 %, mélange 14,7";
    /** Réservoir de la 406 Coupé, pour l'autonomie estimée depuis le dernier plein noté. */
    public static final double TANK_LITRES = 70;
    /** Fenêtre de la consommation instantanée en calcul OBD (mesures plus fréquentes : deux groupes par seconde). */
    public static final long AIR_WINDOW_MS = 2000;
    /** Moyennes utilisées pour l'autonomie : depuis le plein au-delà de ces km, sinon celle du trajet. */
    public static final double RANGE_FILL_KM = 10, RANGE_TRIP_KM = 2;

    private boolean airBased;
    private double factor = Double.NaN;      // litres par (ms × tour), réglé sur un repère réel
    private String source = "";
    private double tripPulse, tripKm;        // depuis l'ouverture de la session moteur
    private double fillPulse, fillKm;        // depuis le dernier plein noté
    private long fillStartedWall = -1;
    private long lastInjectionAt = -1, lastSpeedAt = -1;
    private double lastSpeed = Double.NaN;
    private long lastRpmAt = -1;             // régime lu seul (trame différente de la dose sur certains calculateurs)
    private double lastRpm = Double.NaN;
    private final ArrayDeque<double[]> window = new ArrayDeque<>(); // {instant, impulsion, durée en s}
    private double estimatedFactor = ESTIMATED_FACTOR;
    private String estimateSource = ESTIMATE_SOURCE;
    private long maxGapMs = MAX_GAP_MS;

    /**
     * Moteur suivi : facteur d'estimation avant réglage (litres par dose × tour), sa provenance, et l'écart maximal
     * entre deux mesures. Par défaut le V6 ES9J4 (MP7.0) ; le HDi EDC15C2 donne une dose en mg par coup.
     */
    public void configure(double estimatedFactor, String estimateSource, long maxGapMs) {
        this.estimatedFactor = estimatedFactor; this.estimateSource = estimateSource; this.maxGapMs = maxGapMs; airBased = false;
    }

    /** V6 MP7.0 : calcul des applis OBD (pression, température d'air, régime) au lieu du temps d'injection. */
    public void configureAir() {
        configure(AIR_FACTOR, AIR_SOURCE, MAX_GAP_MS); airBased = true;
    }

    public boolean airBased() { return airBased; }

    public boolean calibrated() { return factor > 0 && !Double.isInfinite(factor); }
    public double factor() { return factor; }
    /** Facteur utilisé : le réglage s'il existe, sinon l'estimation Bosch. */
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
        lastRpmAt = -1; lastRpm = Double.NaN;
    }

    private static boolean finite(Double v) { return v != null && !v.isNaN() && !v.isInfinite(); }

    /**
     * Une trame décodée du calculateur moteur : dose (« injection_ms » sur essence, « fuel_mg_stroke » sur diesel) avec
     * le régime, et/ou vitesse. Sur le MP7.0 : temps d'injection et régime dans le groupe 0, vitesse dans le groupe 2.
     * Une dose lue sans régime (EDC15C2 168 : régime en C7, dose en C8) prend le dernier régime lu, s'il est récent.
     */
    public void sample(Map<String, Double> decoded, long now) {
        if (decoded == null) return;
        Double dose = decoded.get("injection_ms"), rpm = decoded.get("rpm"), speed = decoded.get("speed_kmh");
        if (dose == null) dose = decoded.get("fuel_mg_stroke");
        if (airBased) {
            // Pression d'admission (mbar) sur température d'air (K) : groupes 0 et 2 du MP7.0.
            Double map = decoded.get("map_mbar"), air = decoded.get("air_r_c");
            dose = finite(map) && finite(air) && air > -60 && air < 150 ? map / (air + 273.15) : null;
        }
        if (finite(rpm)) { lastRpm = rpm; lastRpmAt = now; }
        if (finite(dose)) {
            if (finite(rpm)) sampleDose(dose, rpm, now);
            else if (lastRpmAt >= 0 && now >= lastRpmAt && now - lastRpmAt <= maxGapMs) sampleDose(dose, lastRpm, now);
        }
        if (finite(speed)) sampleSpeed(speed, now);
    }

    /** Dose injectée et régime au même instant. */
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

    private long instantWindowMs() { return airBased ? AIR_WINDOW_MS : windowMs(); }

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

    /** Réglage sur la moyenne affichée par l'ordinateur de bord, remis à zéro au départ de ce trajet. */
    public Result calibrateWithComputer(double averageL100, String date) {
        return calibrateWithReference(averageL100, "ordinateur de bord", "l’ordinateur de bord", date);
    }

    /**
     * Réglage sur une moyenne de référence remise à zéro au départ de ce trajet : ordinateur de bord, ou appli OBD2
     * (demande du propriétaire du 06/12/2026 : afficher la même consommation que l'OBD2).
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
     * Plein fait (à ras, au premier déclic). Le premier plein lance le comptage ; le suivant règle le facteur.
     * realKm : kilomètres du compteur journalier depuis le plein précédent, facultatif (null), pour tenir compte des trajets sans PP406.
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
