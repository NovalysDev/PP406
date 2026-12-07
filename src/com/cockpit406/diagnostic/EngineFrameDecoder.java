package com.cockpit406.diagnostic;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Valeurs utiles à la consommation dans les trames que PP406 lit sur les autres calculateurs moteur (lecture seule).
 * Positions et échelles relevées dans les fichiers PP2000 CAL&lt;n&gt;.dll fournis par le propriétaire le 05/12/2026 ;
 * pression collecteur, température d'air et régime des moteurs essence lus dans EngineMeasureTables (mêmes CAL).
 * Dans PP2000, la réponse est précédée de 5 octets d'en-tête : la position PP2000 n correspond ici à l'octet n − 5
 * de la réponse (0x61, identifiant de trame, puis les données), comme pour le MP7.2 déjà décodé.
 *
 * Depuis la 0.12.61 (demande du propriétaire du 06/12/2026 : la consommation « pour tous les Coupé »), chaque moteur
 * essence lu calcule l'air aspiré : pression collecteur (mbar, ralenti ≈ 350 d'après PP2000), température d'air et
 * régime, avec la cylindrée du moteur et la courbe de remplissage mesurée sur le V6 MP7.0 (FuelEconomy.volumetricEfficiency).
 * Les HDi EDC15C2 donnent eux-mêmes la quantité de gazole injectée (mg par coup) : elle est lue telle quelle. Aucun
 * réglage, aucun « ≈ ». Jamais essayé sur ces voitures.
 *
 * Moteur du Coupé sans consommation : 2.0 16V XU10J4R (Bosch MP5.2, CAL9 et CAL31), que PP406 ne lit pas (transport
 * « BOSCH » à cinq fichiers). Autres calculateurs sans consommation : MP7.2 (CAL13, 306), MP7.3 (CAL12), MM1AP (CAL29),
 * SL96 (CAL49), Sagem S2000P (CAL205/422, 1.4 à 1.8).
 */
public final class EngineFrameDecoder {
    private EngineFrameDecoder() {}

    public static final class Engine {
        public final String key, label, source;
        /** Litres par dose × tour : (mbar/K) × tour pour le calcul OBD, (mg par coup) × tour pour le HDi. */
        public final double estimatedFactor;
        public final long maxGapMs;
        /** Cylindrée en m³ pour le calcul OBD (essence) ; 0 quand le calculateur donne la quantité injectée (HDi). */
        public final double displacementM3;
        Engine(String key, String label, double estimatedFactor, String source, long maxGapMs, double displacementM3) {
            this.key = key; this.label = label; this.estimatedFactor = estimatedFactor; this.source = source; this.maxGapMs = maxGapMs;
            this.displacementM3 = displacementM3;
        }
        public boolean airBased() { return displacementM3 > 0; }
    }

    /** Gazole : 0,835 kg/L ; 4 cylindres, une injection principale par cylindre tous les deux tours. */
    public static final double DIESEL_KG_PER_L = 0.835, DIESEL_INJECTIONS_PER_REV = 2;
    /** Litres par (mg injectés par coup × tour moteur). */
    public static final double DIESEL_FACTOR = DIESEL_INJECTIONS_PER_REV * 1e-6 / DIESEL_KG_PER_L;
    /** Cylindrées constructeur : 2.0 EW10J4 1 997 cm³, 2.2 EW12J4 2 230 cm³, V6 3.0 ES9J4S 2 946 cm³. */
    public static final double EW10J4_M3 = 1.997e-3, EW12J4_M3 = 2.230e-3, ES9J4S_M3 = 2.946e-3;
    /** Les trames sont lues l'une après l'autre (jusqu'à 9 groupes) : un tour complet peut durer plusieurs secondes. */
    public static final long GENERIC_MAX_GAP_MS = 8000;

    private static Engine petrol(String key, String label, double m3, String ecu, String cc) {
        return new Engine(key, label, FuelEconomy.airFactor(m3),
            "air calculé : pression d’admission, température d’air et régime lus au " + ecu + ", " + cc
                + " cm³, remplissage selon le régime (mesuré sur le V6), mélange 14,7", GENERIC_MAX_GAP_MS, m3);
    }

    /**
     * Le Coupé n'a eu que le 2.2 HDi (code moteur 4HX), cité par CAL207 et CAL468 (avec des 2.0 HDi RHZ, RHS, RHW).
     * CAL16 et CAL168 ne citent que des 2.0 HDi (RHZ, RHY : 406 berline et break) ; CAL186 ne cite aucun code moteur
     * (relevé PP406-CAL/moteurs-406.txt). Même trames et même calcul pour tous.
     */
    public static final Engine EDC15C2 = new Engine("edc15c2", "HDi · Bosch EDC15C2", DIESEL_FACTOR,
        "quantité de gazole injectée lue au calculateur EDC15C2, gazole 0,835 kg/L", GENERIC_MAX_GAP_MS, 0);
    /** CAL97 cite les codes moteur RFN et RFR (2.0 16V EW10J4). */
    public static final Engine MM48P = petrol("mm48p", "2.0 16V EW10J4 · Magneti Marelli 4.8P", EW10J4_M3, "4.8P", "1 997");
    /** CAL216 cite 3FZ (2.2 EW12J4) ; PP2000 associe le 3FZ des 406 au 4MP2 (MENU_DEF D9, D92000, D92001). */
    public static final Engine MM4MP2 = petrol("mm4mp2", "2.2 EW12J4 · Magneti Marelli 4MP2", EW12J4_M3, "4MP2", "2 230");
    /** CAL216 a aussi une variante REEL_RFN : 2.0 EW10J4 sur 4MP2, reconnu au code moteur du VIN. */
    public static final Engine MM4MP2_RFN = petrol("mm4mp2_rfn", "2.0 16V EW10J4 · Magneti Marelli 4MP2", EW10J4_M3, "4MP2", "1 997");
    /** CAL184 : V6 ES9J4S 210 ch (code moteur XFX). */
    public static final Engine ME746 = petrol("me746", "V6 3.0 ES9J4S 210 ch · Bosch ME7.4.6", ES9J4S_M3, "ME7.4.6", "2 946");
    private static final Engine[] ENGINES = {EDC15C2, MM48P, MM4MP2, MM4MP2_RFN, ME746};

    static final double DIESEL_RPM_PER_BIT = 32.12549, MG_PER_BIT = 0.39216;
    /** CAL97 TRAMEC4 : régime position 7 (octet 2) × 32, absent des tables de mesures nommées. */
    static final double MM48P_RPM_PER_BIT = 32;
    /** Table de conversion construite par CAL216 (fonction 0x423d1c) : vitesse brut + 2 km/h. */
    static final double MM4MP2_SPEED_OFFSET_KMH = 2;
    /** CAL184 : VITESSE_VEHICULE en C4 octet 20, enregistrement 0,4,5 → brut × 5/4. */
    static final double ME746_KMH_PER_BIT = 1.25;

    public static boolean supports(int profileId) { return engine(profileId) != null; }

    public static Engine engine(int profileId) { return engine(profileId, ""); }

    /** Moteur d'un profil de lecture ; le VIN départage les deux moteurs du 4MP2 (3FZ 2.2, RFN 2.0). */
    public static Engine engine(int profileId, String vin) {
        switch (profileId) {
            case 16: case 168: case 186: case 207: case 468: return EDC15C2;
            case 97: return MM48P;
            case 216: return "RFN".equals(vinEngineCode(vin)) ? MM4MP2_RFN : MM4MP2;
            case 184: return ME746;
            default: return null;
        }
    }

    public static Engine engine(String key) {
        for (Engine e : ENGINES) if (e.key.equals(key)) return e;
        return null;
    }

    /** Code moteur du VIN Peugeot (positions 6 à 8, par exemple XFZ, 3FZ, RFN, RHZ), ou "". */
    public static String vinEngineCode(String vin) {
        return vin != null && vin.length() == 17 ? vin.substring(5, 8).toUpperCase(Locale.ROOT) : "";
    }

    /** Numéro de calculateur d'un profil de lecture « read:&lt;n&gt;:… », ou -1. */
    public static int profileNumber(String profile) {
        if (profile == null || !profile.startsWith("read:")) return -1;
        int end = profile.indexOf(':', 5);
        try { return Integer.parseInt(end < 0 ? profile.substring(5) : profile.substring(5, end)); }
        catch (NumberFormatException e) { return -1; }
    }

    private static int u(byte[] data, int offset) { return data[offset] & 255; }

    /**
     * Valeurs « rpm », « speed_kmh », « map_mbar », « air_r_c » (essence) ou « fuel_mg_stroke » (HDi) présentes dans
     * cette trame ; vide si elle n'en contient pas.
     */
    public static Map<String, Double> decode(int profileId, byte[] data) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (!supports(profileId)) return out;
        if (data == null || data.length < 3 || (data[0] & 255) != 0x61) throw new IllegalArgumentException("Trame non reconnue");
        int frame = u(data, 1);
        switch (profileId) {
            case 16: case 168: case 186:
                // CAL16/168/186 : REGIMEMOTEUR et VITESSEVEHICULE dans LECTURE_PARAM_7 (C7, octets 2 et 11), DEBITINJECTE dans LECTURE_PARAM_8 (C8, octet 5).
                if (frame == 0xc7 && data.length > 11) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("speed_kmh", (double) u(data, 11)); }
                else if (frame == 0xc8 && data.length > 5) out.put("fuel_mg_stroke", u(data, 5) * MG_PER_BIT);
                break;
            case 207: case 468:
                // CAL207 / CAL468 : LECTURE_PARAM_4 (C4) régime octet 2 et vitesse octet 20 ; LECTURE_PARAM_8 (C8) régime octet 2 et DEBITCONSIGNE octet 5.
                if (frame == 0xc4 && data.length > 20) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("speed_kmh", (double) u(data, 20)); }
                else if (frame == 0xc8 && data.length > 5) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("fuel_mg_stroke", u(data, 5) * MG_PER_BIT); }
                break;
            default:
                petrol(profileId, frame, data, out);
        }
        return out;
    }

    /**
     * Essence (97, 216, 184) : REGIMEMOTEUR, PRESSIONTUBULURE et TEMPERATUREAIR avec les conversions du CAL
     * (EngineMeasureTables), vitesse en C4 octet 20. Exemples : CAL216 C4 régime 2, air 11, pression 14, vitesse 20 ;
     * CAL97 C0 régime 2, air 13, pression 15 ; CAL184 C4 régime 2, air 11, pression 14, vitesse 20.
     */
    private static void petrol(int profile, int frame, byte[] data, Map<String, Double> out) {
        String id = String.format(Locale.ROOT, "%02x", frame);
        Double rpm = named(profile, id, data, "REGIMEMOTEUR");
        if (rpm == null && profile == 97 && frame == 0xc4) rpm = u(data, 2) * MM48P_RPM_PER_BIT;
        Double map = named(profile, id, data, "PRESSIONTUBULURE"), air = named(profile, id, data, "TEMPERATUREAIR");
        if (rpm != null) out.put("rpm", rpm);
        if (map != null) out.put("map_mbar", map);
        if (air != null) out.put("air_r_c", air);
        if (frame == 0xc4 && data.length > 20) {
            int raw = u(data, 20);
            // CAL216 : PP2000 ajoute 2 km/h (enregistrement 0x46) ; un brut nul reste 0 pour ne pas compter de distance à l'arrêt.
            if (profile == 216) out.put("speed_kmh", raw == 0 ? 0.0 : raw + MM4MP2_SPEED_OFFSET_KMH);
            else if (profile == 184) out.put("speed_kmh", raw * ME746_KMH_PER_BIT);
            else out.put("speed_kmh", (double) raw);
        }
    }

    private static Double named(int profile, String frame, byte[] data, String name) {
        for (String[] r : EngineMeasureTables.rows(profile)) if (r[0].equals(frame) && r[2].equals(name)) return EngineMeasures.compute(r, data);
        return null;
    }
}
