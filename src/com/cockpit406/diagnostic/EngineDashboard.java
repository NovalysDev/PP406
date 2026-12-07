package com.cockpit406.diagnostic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Compteurs et cases de la page Valeurs pour les autres moteurs (2.2i 4MP2, 2.0 4.8P, V6 ME7.4.6, HDi EDC15C2) :
 * choix de l'échelle du compte-tours par calculateur et des mesures montrées, à partir des mesures nommées
 * (EngineMeasures). Aucune valeur n'est calculée ici : seulement un choix d'affichage.
 */
public final class EngineDashboard {
    private EngineDashboard() {}

    /** Échelle du compte-tours : diesel pour les HDi, V6 comme le MP7.0, 4 cylindres essence sinon. */
    public static NeedleDial.Instrument rpmInstrument(int profile) {
        switch (profile) {
            case 16: case 168: case 186: case 207: case 468: return NeedleDial.Instrument.RPM_DIESEL;
            case 184: return NeedleDial.Instrument.RPM;
            default: return NeedleDial.Instrument.RPM_PETROL_4CYL;
        }
    }

    /** Origine de l'échelle, affichée sous les compteurs. */
    public static String scaleNote(int profile) {
        NeedleDial.Instrument i = rpmInstrument(profile);
        if (i == NeedleDial.Instrument.RPM_DIESEL)
            return "Compte-tours HDi comme le combiné de la 406 Coupé HDi : 0–6 000, zone rouge dès 5 000 tr/min.";
        if (i == NeedleDial.Instrument.RPM_PETROL_4CYL)
            return "Compte-tours 2.0 / 2.2i comme le combiné de la 406 Coupé : 0–7 000, zone rouge dès 6 500 tr/min.";
        if (i == NeedleDial.Instrument.RPM)
            return "Compte-tours V6 : même échelle que le V6 MP7.0 (zone rouge à 6 400 tr/min).";
        return "Compte-tours : échelle du combiné non trouvée.";
    }

    private static final String[] RPM = {"REGIMEMOTEUR", "REGIME_MOTEUR"};
    private static final String[] SPEED = {"VITESSEVEHICULE", "VITESSE_VEHICULE"};
    /** Eau convertie par le CAL (°C) : jamais la valeur brute ni la « brute » d'avant correction. */
    private static final String[] COOLANT = {"TEMPERATUREEAU", "TEMP_EAU_CORRIGEE"};
    /** Pédale d'accélérateur en % (HDi EDC15C2 : brut × 100/255). */
    private static final String[] PEDAL = {"POSITIONPEDALE"};

    public static EngineMeasures.Measure rpm(Map<String, EngineMeasures.Measure> named) { return first(named, RPM); }
    public static EngineMeasures.Measure speed(Map<String, EngineMeasures.Measure> named) { return first(named, SPEED); }
    public static EngineMeasures.Measure coolant(Map<String, EngineMeasures.Measure> named) { return first(named, COOLANT); }
    public static EngineMeasures.Measure pedal(Map<String, EngineMeasures.Measure> named) { return first(named, PEDAL); }

    /** Diesel HDi : seuils moteur froid plus bas (ColdEngineAdvice). */
    public static boolean diesel(int profile) { return rpmInstrument(profile) == NeedleDial.Instrument.RPM_DIESEL; }

    private static EngineMeasures.Measure first(Map<String, EngineMeasures.Measure> named, String[] names) {
        if (named == null) return null;
        for (String n : names) {
            EngineMeasures.Measure m = named.get(n);
            if (m != null && !m.raw) return m;
        }
        return null;
    }

    /**
     * Rapport engagé pour le compteur de vitesse, seulement quand la base PP2000 en donne le libellé (texte ou thésaurus),
     * en court au-dessus du chiffre de vitesse : « 3eme » ou « 3ème » → « 3e », « 1 » → « 1re », « Point mort » ou
     * « Neutre » → « N », « Marche arrière » → « R » ; rien pour « inconnu(e) ».
     */
    public static String gearCaption(int profile, Map<String, EngineMeasures.Measure> named) {
        if (named == null) return null;
        for (EngineMeasures.Measure m : named.values()) {
            if (!m.name.startsWith("RAPPORT") || m.value != Math.rint(m.value)) continue;
            String label = EngineDiscreteValues.label(profile, m.name, Math.round(m.value));
            if (label == null || label.isEmpty() || label.startsWith("inconnu")) continue;
            if (Character.isDigit(label.charAt(0))) {
                int end = 0;
                while (end < label.length() && Character.isDigit(label.charAt(end))) end++;
                int gear = Integer.parseInt(label.substring(0, end));
                return gear == 1 ? "1re" : gear + "e";
            }
            String plain = label.toLowerCase(java.util.Locale.ROOT);
            if (plain.startsWith("point mort") || plain.startsWith("neutre")) return "N";
            if (plain.startsWith("marche arri")) return "R";
            return Character.toUpperCase(label.charAt(0)) + label.substring(1);
        }
        return null;
    }

    /** Cases, dans cet ordre quand la mesure existe (noms PSA des cinq calculateurs) ; jamais une valeur brute. */
    private static final String[][] CARDS = {
        {"TEMPERATUREEAU", "TEMP_EAU_CORRIGEE"}, {"TEMPERATUREHUILE", "TEMPERATURE_HUILE_MOTEUR", "TEMP_HUILE_MOTEUR"},
        {"TEMPERATUREAIR"}, {"TENSIONBATTERIE", "TENSIONBATT", "TENSION_BATTERIE"},
        {"TEMPSINJECTION", "TPSINJECTION", "TEMPS_INJECTION"}, {"CHARGEMOTEUR", "CHARGE_MOTEUR"}, {"COUPLEMOTEUR"},
        {"ANGLEPAPILLON"}, {"POSITIONPEDALE"}, {"PRESSIONTUBULURE"}, {"PRESSIONTURBO", "PRESSION_TURBO", "PRESSIONTURBOCOR"},
        {"PRESSIONCARBURANT"}, {"DEBITAIR"}, {"DEBITCONSIGNE"}, {"DEBITINJECTE"}, {"AVANCEALL"}, {"AVANCE"},
        {"TENSIONSONDEAMONT", "TENSION_SONDE_1_AMONT"}
    };
    public static final int MAX_CARDS = 12;

    public static List<EngineMeasures.Measure> cards(Collection<EngineMeasures.Measure> all) {
        List<EngineMeasures.Measure> out = new ArrayList<>();
        if (all == null) return out;
        for (String[] names : CARDS) {
            found:
            for (String name : names) {
                for (EngineMeasures.Measure m : all) {
                    if (m.raw || !m.name.equals(name)) continue;
                    out.add(m);
                    break found;
                }
            }
            if (out.size() == MAX_CARDS) break;
        }
        return out;
    }
}
