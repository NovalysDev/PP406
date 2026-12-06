package com.cockpit406.diagnostic;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Valeurs utiles à la consommation dans les trames que PP406 lit déjà sur les autres calculateurs moteur (lecture seule).
 * Positions et échelles relevées dans les fichiers PP2000 CAL&lt;n&gt;.dll fournis par le propriétaire le 05/12/2026.
 * Dans PP2000, la réponse est précédée de 5 octets d'en-tête : la position PP2000 n correspond ici à l'octet n − 5
 * de la réponse (0x61, identifiant de trame, puis les données), comme pour le MP7.2 déjà décodé.
 * Non vérifié sur une voiture : la consommation reste affichée avec « ≈ » jusqu'au réglage sur l'ordinateur de bord ou un plein.
 *
 * Calculateurs sans consommation : MP7.2 (CAL13), MP7.3 (CAL12), MM1AP (CAL29) et SL96 (CAL49) n'ont pas de temps
 * d'injection dans leurs trames PP2000. Le Sagem S2000P (CAL205/422) en a un, mais ses codes moteur cités (LFY, 6FZ, NFZ,
 * LFZ, KFW) sont des 1.4 à 1.8 dont le débit d'injecteur n'est pas connu ici : il n'est pas estimé.
 *
 * Bosch ME7.4.6 (CAL184, V6 ES9J4S 210 ch) : régime en C0/C4 position 7 (× 40), vitesse en C4 position 25 (× 1,25),
 * mais PP2000 convertit TEMPS_INJECTION (C0 position 11, C4 position 12) par pas de 256/75 = 3,41 ms : trop grossier
 * pour une consommation. Pas d'estimation tant qu'une trame réelle n'a pas été comparée à l'ordinateur de bord.
 */
public final class EngineFrameDecoder {
    private EngineFrameDecoder() {}

    public static final class Engine {
        public final String key, label, source;
        public final double estimatedFactor;
        public final long maxGapMs;
        Engine(String key, String label, double estimatedFactor, String source, long maxGapMs) {
            this.key = key; this.label = label; this.estimatedFactor = estimatedFactor; this.source = source; this.maxGapMs = maxGapMs;
        }
    }

    /** Gazole : 0,835 kg/L ; 4 cylindres, une injection principale par cylindre tous les deux tours. */
    public static final double DIESEL_KG_PER_L = 0.835, DIESEL_INJECTIONS_PER_REV = 2;
    /** Litres par (mg injectés par coup × tour moteur). */
    public static final double DIESEL_FACTOR = DIESEL_INJECTIONS_PER_REV * 1e-6 / DIESEL_KG_PER_L;
    /** Essence 4 cylindres en injection séquentielle : une injection par cylindre tous les deux tours. */
    public static final double PETROL_4CYL_INJECTIONS_PER_REV = 2;
    /** Débit des injecteurs du 2.0 EW10J4 (Bosch 0 280 156 328, PSA 1984 E2), tableau fourni par le propriétaire. */
    public static final double EW10J4_CC_PER_MIN = Double.parseDouble(FuelEconomy.INJECTORS_406_COUPE[1][3]);
    /** Litres par (ms d'injection × tour moteur) sur le 2.0 EW10J4. */
    public static final double EW10J4_FACTOR = EW10J4_CC_PER_MIN / 1000.0 / 60000.0 * PETROL_4CYL_INJECTIONS_PER_REV;
    /** Débit des injecteurs du 2.2 EW12J4 (Sagem 01F004A, PSA 1984 E4), tableau fourni par le propriétaire. */
    public static final double EW12J4_CC_PER_MIN = Double.parseDouble(FuelEconomy.INJECTORS_406_COUPE[2][3]);
    /** Litres par (ms d'injection × tour moteur) sur le 2.2 EW12J4. */
    public static final double EW12J4_FACTOR = EW12J4_CC_PER_MIN / 1000.0 / 60000.0 * PETROL_4CYL_INJECTIONS_PER_REV;
    /** Les trames sont lues l'une après l'autre (jusqu'à 9 groupes) : un tour complet peut durer plusieurs secondes. */
    public static final long GENERIC_MAX_GAP_MS = 8000;

    /** CAL168 cite les codes moteur RHZ et RHY ; CAL207 et CAL468 citent aussi 4HX (2.2 HDi). */
    public static final Engine EDC15C2 = new Engine("edc15c2", "HDi · Bosch EDC15C2", DIESEL_FACTOR,
        "estimation · quantité injectée lue au calculateur EDC15C2, gazole 0,835 kg/L", GENERIC_MAX_GAP_MS);
    /** CAL97 cite les codes moteur RFN et RFR (2.0 16V EW10J4). */
    public static final Engine MM48P = new Engine("mm48p", "2.0 16V EW10J4 · Magneti Marelli 4.8P", EW10J4_FACTOR,
        "estimation · temps d’injection lu au calculateur 4.8P, injecteurs Bosch 0 280 156 328, 201 cm³/min", GENERIC_MAX_GAP_MS);

    /** CAL216 cite 3FZ (2.2 EW12J4) ; PP2000 associe le 3FZ des 406 au 4MP2 (MENU_DEF D9, D92000, D92001). */
    public static final Engine MM4MP2 = new Engine("mm4mp2", "2.2 EW12J4 · Magneti Marelli 4MP2", EW12J4_FACTOR,
        "estimation · temps d’injection lu au calculateur 4MP2, injecteurs Sagem 01F004A, 205 cm³/min", GENERIC_MAX_GAP_MS);

    static final double DIESEL_RPM_PER_BIT = 32.12549, MG_PER_BIT = 0.39216;
    static final double MM48P_RPM_PER_BIT = 32, MM48P_MS_PER_BIT = 0.39;
    /** Table de conversion construite par CAL216 (fonction 0x423d1c) : régime × 32, TPSINJECTION × 0,39 ms, vitesse brut + 2. */
    static final double MM4MP2_RPM_PER_BIT = 32, MM4MP2_MS_PER_BIT = 0.39, MM4MP2_SPEED_OFFSET_KMH = 2;

    public static boolean supports(int profileId) { return engine(profileId) != null; }

    public static Engine engine(int profileId) {
        switch (profileId) {
            case 168: case 207: case 468: return EDC15C2;
            case 97: return MM48P;
            case 216: return MM4MP2;
            default: return null;
        }
    }

    public static Engine engine(String key) {
        if (EDC15C2.key.equals(key)) return EDC15C2;
        if (MM48P.key.equals(key)) return MM48P;
        if (MM4MP2.key.equals(key)) return MM4MP2;
        return null;
    }

    /** Numéro de calculateur d'un profil de lecture « read:&lt;n&gt;:… », ou -1. */
    public static int profileNumber(String profile) {
        if (profile == null || !profile.startsWith("read:")) return -1;
        int end = profile.indexOf(':', 5);
        try { return Integer.parseInt(end < 0 ? profile.substring(5) : profile.substring(5, end)); }
        catch (NumberFormatException e) { return -1; }
    }

    private static int u(byte[] data, int offset) { return data[offset] & 255; }

    /** Valeurs « rpm », « speed_kmh », « fuel_mg_stroke » ou « injection_ms » présentes dans cette trame ; vide si elle n'en contient pas. */
    public static Map<String, Double> decode(int profileId, byte[] data) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (!supports(profileId)) return out;
        if (data == null || data.length < 3 || (data[0] & 255) != 0x61) throw new IllegalArgumentException("Trame non reconnue");
        int frame = u(data, 1);
        if (profileId == 168) {
            // CAL168 : REGIMEMOTEUR et VITESSEVEHICULE dans LECTURE_PARAM_7 (C7, positions 7 et 16), DEBITINJECTE dans LECTURE_PARAM_8 (C8, position 10).
            if (frame == 0xc7 && data.length > 11) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("speed_kmh", (double) u(data, 11)); }
            else if (frame == 0xc8 && data.length > 5) out.put("fuel_mg_stroke", u(data, 5) * MG_PER_BIT);
        } else if (profileId == 97) {
            // CAL97 : TRAMEC0 régime position 7 et TEMPSINJECTION position 11 ; TRAMEC4 régime 7, TEMPSINJECTION 12, VITESSEVEHICULE 25.
            if (frame == 0xc0 && data.length > 6) { out.put("rpm", u(data, 2) * MM48P_RPM_PER_BIT); out.put("injection_ms", u(data, 6) * MM48P_MS_PER_BIT); }
            else if (frame == 0xc4 && data.length > 7) {
                out.put("rpm", u(data, 2) * MM48P_RPM_PER_BIT); out.put("injection_ms", u(data, 7) * MM48P_MS_PER_BIT);
                if (data.length > 20) out.put("speed_kmh", (double) u(data, 20));
            }
        } else if (profileId == 216) {
            // CAL216 : TRAMEMC0 (21 C0 80 01) régime position 7 et TPSINJECTION position 11 ; TRAMEMC4 (21 C4 80 01)
            // régime 7, TPSINJECTION 12, VITESSEVEHICULE 25. PP2000 ajoute 2 km/h à la vitesse (enregistrement 0x46) ;
            // un brut nul reste 0 pour ne pas compter de distance à l'arrêt.
            if (frame == 0xc0 && data.length > 6) { out.put("rpm", u(data, 2) * MM4MP2_RPM_PER_BIT); out.put("injection_ms", u(data, 6) * MM4MP2_MS_PER_BIT); }
            else if (frame == 0xc4 && data.length > 7) {
                out.put("rpm", u(data, 2) * MM4MP2_RPM_PER_BIT); out.put("injection_ms", u(data, 7) * MM4MP2_MS_PER_BIT);
                if (data.length > 20) { int raw = u(data, 20); out.put("speed_kmh", raw == 0 ? 0.0 : raw + MM4MP2_SPEED_OFFSET_KMH); }
            }
        } else {
            // CAL207 / CAL468 : LECTURE_PARAM_4 (C4) régime position 7 et vitesse position 25 ; LECTURE_PARAM_8 (C8) régime position 7 et DEBITCONSIGNE position 10.
            if (frame == 0xc4 && data.length > 20) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("speed_kmh", (double) u(data, 20)); }
            else if (frame == 0xc8 && data.length > 5) { out.put("rpm", u(data, 2) * DIESEL_RPM_PER_BIT); out.put("fuel_mg_stroke", u(data, 5) * MG_PER_BIT); }
        }
        return out;
    }
}
