package com.cockpit406.diagnostic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ordre d'essai des lecteurs moteur d'après le code moteur PSA du VIN (caractères 6 à 8 : VF38C<b>XFZ</b>…).
 *
 * Tous les calculateurs moteur KWP des 406 répondent à la même initialisation (adresse 10) et à la même identification
 * (21 80) : sans indication, le premier profil essayé qui répond est retenu, même s'il n'est pas le bon. PP2000 choisit
 * lui-même le calculateur d'après le code moteur (table MENU_DEF de PP2000V1.FDB, véhicules 406, D9, D92000, D92001) ;
 * les codes RFM, HFX, NFX, 5FZ et RHW viennent des étiquettes $M$/$C$ des CAL PP2000.
 *
 * Cette classe ne fait que placer en tête les lecteurs dont le titre est le calculateur attendu : aucun lecteur
 * n'est ajouté ni retiré, les autres restent essayés ensuite dans leur ordre d'origine.
 */
public final class EngineCodeOrder {
    private EngineCodeOrder() {}

    private static final Map<String, List<String>> ECUS = new HashMap<>();
    private static void put(String ecus, String... codes) { for (String c : codes) ECUS.put(c, Arrays.asList(ecus.split(","))); }
    static {
        put("MP7.0", "XFZ");                                   // V6 3.0 ES9J4
        put("ME746", "XFX");                                   // V6 3.0 ES9J4S 210 ch
        put("MM4MP2", "3FZ");                                  // 2.2 EW12J4
        put("MM48P", "RFN", "RFR", "RFM", "R6F", "HFX", "NFX"); // 2.0 EW10J4 et dérivés
        put("EDC15C2", "4HX", "RHZ", "RHS", "RHW");            // HDi
        put("EDC15C2,HDI_SID801", "RHY");                      // 2.0 HDi : EDC15C2 ou SID801 (D92001)
        put("S2000P", "5FZ", "6FZ");                           // 1.8 16V
        put("MM1AP", "LFX");
        put("MP7.3,SL96", "LFY");
        put("IDE_SIRIUS81", "RLZ");
        put("EPIC", "P8C");
        put("VP20", "DHX");
    }

    /** Code moteur PSA (3 caractères) d'un VIN Peugeot VF3 complet, sinon null. */
    public static String code(String vin) {
        String v = vin == null ? "" : vin.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return v.length() == 17 && v.startsWith("VF3") ? v.substring(5, 8) : null;
    }

    /** Calculateurs moteur attendus pour ce VIN, vide si le code moteur n'est pas connu ici. */
    public static List<String> expected(String vin) {
        List<String> ecus = ECUS.get(code(vin));
        return ecus == null ? new ArrayList<String>() : ecus;
    }

    /** Titre de lecteur → calculateur : « Bosch MP7.0 » (profil fixe « motor ») correspond à MP7.0. */
    static boolean matches(String title, String ecu) {
        return title != null && (title.equals(ecu) || title.endsWith(" " + ecu));
    }

    public interface Titles { String title(String candidate); }

    /**
     * Vrai si un profil déjà retenu pour le moteur n'est pas le calculateur attendu pour ce VIN alors qu'un lecteur
     * de ce calculateur figure parmi les candidats (par exemple un 2.2i 3FZ mémorisé sur le premier profil qui a répondu).
     */
    public static boolean contradicts(String module, String known, List<String> candidates, String vin, Titles titles) {
        if (!"motor".equals(module) || known == null) return false;
        List<String> ecus = expected(vin);
        if (ecus.isEmpty()) return false;
        for (String ecu : ecus) if (matches(titles.title(known), ecu)) return false;
        for (String c : candidates) for (String ecu : ecus) if (matches(titles.title(c), ecu)) return true;
        return false;
    }

    /**
     * Candidats du module moteur réordonnés : d'abord ceux du calculateur attendu pour ce VIN (dans l'ordre de la
     * liste reçue, qui garde en tête un profil déjà mémorisé), puis tous les autres. Autres modules : inchangé.
     */
    public static List<String> order(String module, List<String> candidates, String vin, Titles titles) {
        List<String> out = new ArrayList<>(candidates);
        if (!"motor".equals(module)) return out;
        List<String> ecus = expected(vin);
        if (ecus.isEmpty()) return out;
        List<String> first = new ArrayList<>(), rest = new ArrayList<>();
        for (String ecu : ecus)
            for (String c : out) if (!first.contains(c) && matches(titles.title(c), ecu)) first.add(c);
        for (String c : out) if (!first.contains(c)) rest.add(c);
        first.addAll(rest);
        return first;
    }
}
