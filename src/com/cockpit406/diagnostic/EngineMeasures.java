package com.cockpit406.diagnostic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mesures en direct des autres moteurs (2.2i 4MP2, 2.0 4.8P, V6 ME7.4.6, HDi EDC15C2 207/468) : positions, conversions et
 * noms PSA relevés dans les fonctions de trame des CAL PP2000 (EngineMeasureTables). Rien n'est inventé : sans conversion
 * dans le CAL, la valeur brute est montrée ; les courbes de thermistance et les lectures sur plusieurs octets sont écartées.
 * Libellé lisible seulement quand chaque mot du nom PSA est connu, sinon le nom PSA tel quel. Jamais essayé sur voiture.
 */
public final class EngineMeasures {
    private EngineMeasures() {}

    public static final class Measure {
        public final String name, label, unit, text;
        public final double value;
        public final boolean raw;
        Measure(String name, String label, String unit, double value, boolean raw, String text) {
            this.name = name; this.label = label; this.unit = unit; this.value = value; this.raw = raw; this.text = text;
        }
    }

    public static boolean supports(int profile) {
        for (int p : EngineMeasureTables.PROFILES) if (p == profile) return true;
        return false;
    }

    /** Réponse complète du calculateur (61, identifiant de trame, octets…) ; liste vide si la trame n'est pas décrite. */
    public static List<Measure> decode(int profile, byte[] data) {
        List<Measure> out = new ArrayList<>();
        if (data == null || data.length < 3 || (data[0] & 255) != 0x61) return out;
        String frame = String.format(Locale.ROOT, "%02x", data[1] & 255);
        String[][] rows = EngineMeasureTables.rows(profile);
        Double rpm = null;
        for (String[] r : rows) {
            if (r[0].equals(frame) && r[2].equals("REGIMEMOTEUR")) { rpm = compute(r, data); break; }
        }
        for (String[] r : rows) {
            if (!r[0].equals(frame)) continue;
            Double v = compute(r, data);
            if (v == null) continue;
            if (r[6].contains("z") && rpm != null && rpm == 0) v = 0.0;
            boolean raw = r[3].equals("r");
            // Unité et libellé de PP2000 (thésaurus) quand ses fiches s'accordent ; jamais d'unité sur un octet brut.
            String ppUnit = EngineMeasureLabels.unit(profile, r[2]), ppLabel = EngineMeasureLabels.label(profile, r[2]);
            String unit = raw ? "" : ppUnit != null ? ppUnit : unit(r[2]);
            String number = raw ? String.format(Locale.ROOT, "%d (brut)", Math.round(v)) : number(v, r);
            // Valeur discrète avec libellé de la base PP2000 (rapport engagé « 3eme », « point mort », états…) : texte de PP2000.
            // Seulement quand la valeur lue est la valeur codée (octet brut ou conversion ×1 + 0).
            boolean coded = raw || (r[3].equals("f") && r[4].equals("1,0"));
            String discrete = coded && v == Math.rint(v) ? EngineDiscreteValues.label(profile, r[2], Math.round(v)) : null;
            if (discrete != null) { number = discrete; unit = ""; }
            out.add(new Measure(r[2], ppLabel != null ? ppLabel : label(r[2]), unit, v, raw, number + (unit.isEmpty() ? "" : " " + unit)));
        }
        return out;
    }

    /** Aide PP2000 de la mesure (repères constructeur résolus par le thésaurus), ou null. */
    public static String help(int profile, String psa) {
        return EngineMeasureLabels.help(profile, psa);
    }

    /** Texte d'une trame pour l'écran Valeurs : une mesure par ligne. */
    public static String format(int profile, byte[] data) {
        List<Measure> list = decode(profile, data);
        if (list.isEmpty()) return null;
        StringBuilder b = new StringBuilder();
        for (Measure m : list) b.append(m.label).append(" : ").append(m.text).append('\n');
        return b.toString().trim();
    }

    static Double compute(String[] r, byte[] data) {
        int index;
        try { index = Integer.parseInt(r[1]); } catch (NumberFormatException e) { return null; }
        if (index < 2 || index >= data.length) return null;
        int raw = data[index] & 255;
        switch (r[3]) {
            case "r": return (double) raw;
            case "f": {
                String[] p = r[4].split(",");
                return raw * Double.parseDouble(p[0]) + Double.parseDouble(p[1]);
            }
            case "t": {
                String[] p = r[4].split(",");
                int flags = Integer.parseInt(p[0]);
                double a = Double.parseDouble(p[1]), b = Double.parseDouble(p[2]), c = Double.parseDouble(p[3]);
                double d = Double.parseDouble(p[4]), e = Double.parseDouble(p[5]), g = Double.parseDouble(p[6]);
                if (a == 0 || d == 0 || g == 0) return null;
                // Formule du CAL216 (0x4245d2) : f = b/a ; (brut ± e/g)·f ± c/d selon les bits 0x80, 0x20, 0x40.
                double f = ((flags & 0x80) != 0 ? -1 : 1) * b / a;
                double v = (flags & 0x20) != 0 ? (raw + e / g) * f : (raw - e / g) * f;
                return (flags & 0x40) != 0 ? v + c / d : v - c / d;
            }
            default: return null;
        }
    }

    private static String number(double v, String[] r) {
        int decimals;
        if (!r[5].isEmpty()) {
            try { decimals = Math.min(3, Integer.parseInt(r[5])); } catch (NumberFormatException e) { decimals = 1; }
        } else {
            double step = Math.abs(step(r));
            decimals = step >= 1 ? 0 : step >= 0.1 ? 1 : 2;
        }
        return String.format(Locale.FRANCE, "%,." + decimals + "f", v);
    }

    private static double step(String[] r) {
        String[] p = r[4].split(",");
        try {
            if (r[3].equals("f")) return Double.parseDouble(p[0]);
            if (r[3].equals("t")) return Double.parseDouble(p[2]) / Double.parseDouble(p[1]);
        } catch (RuntimeException ignored) { }
        return 1;
    }

    // --- libellés -----------------------------------------------------------------------------------
    private static final Map<String, String> WORDS = new HashMap<>();
    static {
        String[][] w = {
            {"ADMISSION", "admission"}, {"AIR", "air"}, {"ANGLE", "angle"}, {"PAPILLON", "papillon"}, {"PAP", "papillon"},
            {"AUTORISATION", "autorisation"}, {"CLIMATISATION", "climatisation"}, {"CLIM", "clim"}, {"AVANCE", "avance"},
            {"ALL", "allumage"}, {"INJECTION", "injection"}, {"PRINCIPAL", "principale"}, {"PRE", "pré"}, {"AV", "avance"},
            {"BOBINE", "bobine"}, {"CHARGE", "charge"}, {"CHG", "charge"}, {"MOTEUR", "moteur"}, {"COMMANDE", "commande"},
            {"RELAIS", "relais"}, {"DE", "de"}, {"PUISSANCE", "puissance"}, {"CONSIGNE", "consigne"}, {"GMV", "GMV"},
            {"CONTACT", "contact"}, {"FREIN", "frein"}, {"CORRECTION", "correction"}, {"DEBIT", "débit"},
            {"INJECTEUR", "injecteur"}, {"INJ", "injecteur"}, {"COUPLE", "couple"}, {"COUPURE", "coupure"},
            {"DECELERATION", "décélération"}, {"DEMANDE", "demande"}, {"POMPE", "pompe"}, {"HP", "HP"},
            {"ELECTROVANNE", "électrovanne"}, {"DEPASEUR", "déphaseur"}, {"ENTREE", "entrée"}, {"THERMOSTAT", "thermostat"},
            {"THERMO", "thermostat"}, {"ETAT", "état"}, {"CANISTER", "canister"}, {"REGULATION", "régulation"},
            {"REGUL", "régulation"}, {"RICHESSE", "richesse"}, {"ARRIERE", "arrière"}, {"AVANT", "avant"}, {"SONDE", "sonde"},
            {"AMONT", "amont"}, {"AVAL", "aval"}, {"PAS", "pas"}, {"A", "à"}, {"POSITION", "position"}, {"PEDALE", "pédale"},
            {"CAME", "came"}, {"CYLINDRES", "cylindres"}, {"PRESSION", "pression"}, {"CARBURANT", "carburant"},
            {"TUBULURE", "tubulure"}, {"TURBO", "turbo"}, {"CIRCUIT", "circuit"}, {"REFRIGERANT", "réfrigérant"},
            {"RAPPORT", "rapport"}, {"BOITE", "boîte"}, {"BV", "boîte"}, {"RCO", "RCO"}, {"EV", "électrovanne"},
            {"RALENTI", "ralenti"}, {"EGR", "EGR"}, {"VANNE", "vanne"}, {"RECONNAISSANCE", "reconnaissance"},
            {"RECO", "reconnaissance"}, {"BVA", "BVA"}, {"TEMPERATURE", "température"}, {"TEMP", "température"},
            {"BRUTE", "brute"}, {"CORRIGEE", "corrigée"}, {"EAU", "eau"}, {"HUILE", "huile"}, {"TEMPS", "temps"},
            {"TPS", "temps"}, {"ALIM", "alimentation"}, {"TENSION", "tension"}, {"BATTERIE", "batterie"}, {"BATT", "batterie"},
            {"SORTIE", "sortie"}, {"VITESSE", "vitesse"}, {"VEHICULE", "véhicule"}, {"MAX", "max."}, {"ACCELERATEUR", "accélérateur"},
            {"REGIME", "régime"}, {"V", "V"}, {"TP", "temps"},
            // Abréviations PSA des HDi EDC15C2 16/168/186 (pas d'écran ni de libellé dans la base pour ces types).
            {"DENSITE", "densité"}, {"BRU", "brute"}, {"COR", "corrigée"}, {"CARB", "carburant"}, {"INJECTE", "injecté"},
            {"MAXI", "maxi"}, {"TRANSITOIR", "transitoire"}, {"PRESS", "pression"},
        };
        for (String[] p : w) WORDS.put(p[0], p[1]);
    }

    /** « REGIMEMOTEUR » → « Régime moteur » quand chaque morceau est un mot connu ; sinon le nom PSA tel quel. */
    public static String label(String psa) {
        List<String> words = split(psa);
        if (words == null) return psa;
        StringBuilder b = new StringBuilder();
        for (String w : words) {
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        String s = b.toString();
        return s.isEmpty() ? psa : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static List<String> split(String psa) {
        List<String> out = new ArrayList<>();
        for (String part : psa.split("_")) {
            int i = 0;
            while (i < part.length()) {
                if (Character.isDigit(part.charAt(i))) {
                    int j = i;
                    while (j < part.length() && Character.isDigit(part.charAt(j))) j++;
                    out.add(part.substring(i, j));
                    i = j;
                    continue;
                }
                String best = null;
                for (int j = part.length(); j > i; j--) {
                    String w = part.substring(i, j);
                    if (WORDS.containsKey(w) && (best == null || w.length() > best.length())) best = w;
                }
                if (best == null) return null;
                out.add(WORDS.get(best));
                i += best.length();
            }
        }
        return out;
    }

    /** Unités sûres seulement : régime, vitesse du véhicule, températures, tension batterie. */
    static String unit(String psa) {
        List<String> w = split(psa);
        if (w == null || w.isEmpty()) return "";
        String first = w.get(0);
        if (first.equals("régime") && w.size() > 1 && w.get(1).equals("moteur")) return "tr/min";
        if (first.equals("vitesse") && w.contains("véhicule")) return "km/h";
        if (first.equals("température")) return "°C";
        if (first.equals("tension") && w.contains("batterie")) return "V";
        return "";
    }
}
