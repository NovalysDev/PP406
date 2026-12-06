package com.cockpit406.diagnostic;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lecture des défauts moteur KWP (service 17 FF 00, réponse 57) pour les calculateurs dont le CAL PP2000 utilise la table
 * de défauts relevée dans CAL216 (0x417d5c, réglage 1/1/0/0x28 contrôlé dans chaque CAL) : 4MP2 (216), ME7.4.6 (184),
 * 4.8P (97), Sagem S2000P (205, 422), IDE Sirius 81 du 2.0 HPi (238), MM5NP (374), S2000PM1 (356).
 * Un code dont le CAL et la base PP2000 ne donnent pas le même code PSA (« x » : 2 sur le 238, 7 sur le 356) n'est pas traduit.
 *
 * Réponse : 57, nombre de défauts annoncés, puis 3 octets par défaut (code sur 2 octets poids fort d'abord, statut).
 * Statut ≥ 0x28 → code PSA « permanent », sinon « fugitif » (règle du CAL). Le code s'affiche aussi au format OBD
 * (P0112 = capteur de température d'air, comme le libellé PP2000 du 4.8P pour le même code).
 * Les libellés ne viennent que de la base PP2000 pour ce calculateur précis, jamais d'un autre (même code interne,
 * sens différent selon le calculateur). Affichage seulement : aucune commande n'est envoyée ici.
 */
public final class EngineFaultCodes {
    private EngineFaultCodes() {}

    private static final Map<Integer, Map<String, String[]>> CODES = new HashMap<>();
    private static final Map<Integer, Map<String, String>> LABELS = new HashMap<>();
    public static final int PRESENT_THRESHOLD = 0x28;

    public static boolean supports(int profileId) {
        for (int p : EngineFaultTables.profiles()) if (p == profileId) return true;
        return edc15(profileId);
    }

    /** Bosch EDC15C2 des HDi (CAL 16, 168, 186, 207, 468) : table à caractérisation par bit d'état, voir formatEdc15. */
    public static boolean edc15(int profileId) {
        for (int p : EngineFaultTablesEdc15.profiles()) if (p == profileId) return true;
        return false;
    }

    private static final Map<Integer, Map<String, java.util.List<String[]>>> EDC15 = new HashMap<>();

    private static synchronized Map<String, java.util.List<String[]>> edc15Codes(int profileId) {
        Map<String, java.util.List<String[]>> m = EDC15.get(profileId);
        if (m == null) {
            m = new HashMap<>();
            for (String[] row : EngineFaultTablesEdc15.codes(profileId)) {
                java.util.List<String[]> rows = m.get(row[0]);
                if (rows == null) m.put(row[0], rows = new java.util.ArrayList<>());
                rows.add(row);
            }
            EDC15.put(profileId, m);
        }
        return m;
    }

    private static void block(StringBuilder out, String code, String description, byte[] data, int at) {
        if (out.length() > 0) out.append("\n\n");
        out.append(code).append('\n').append(description)
           .append("\nContexte brut : ").append(VciUsbProtocol.hex(Arrays.copyOfRange(data, at, at + 3)).toUpperCase(Locale.ROOT));
    }

    /**
     * EDC15C2 : chaque entrée du CAL donne un préfixe interne présent (« 0X »), un préfixe mémorisé (« HX ») et 8 lettres de
     * caractérisation, une par bit de l'octet d'état (« - » = sans objet). CAL207/468 (0x4035d4) : un défaut par bit allumé,
     * première entrée du code dont la lettre de ce bit existe. CAL16/168/186 (CAL168 0x401a4c) : un seul défaut par
     * enregistrement, première entrée puis premier bit allumé dont la lettre existe. Présent ou mémorisé : PP2000 le demande
     * par une requête de contexte (DEMANDE_CONTEXTE / LEC_TRM) que PP406 n'envoie pas ; les deux codes sont donc cités.
     * Les libellés PP2000 de ces calculateurs sont dans le thésaurus chiffré : aucun libellé n'est affiché.
     */
    private static String formatEdc15(int profileId, byte[] data) {
        int announced = data[1] & 255, received = (data.length - 2) / 3;
        if (announced == 0 && received == 0) return "Aucun défaut retourné par le calculateur.";
        boolean everyBit = EngineFaultTablesEdc15.everyBit(profileId);
        Map<String, java.util.List<String[]>> table = edc15Codes(profileId);
        StringBuilder out = new StringBuilder();
        for (int i = 2; i + 3 <= data.length; i += 3) {
            int hi = data[i] & 255, lo = data[i + 1] & 255, status = data[i + 2] & 255;
            String code = obd(hi, lo), statusText = String.format(Locale.ROOT, "statut %02X", status);
            java.util.List<String[]> rows = table.get(String.format(Locale.ROOT, "%02x%02x", hi, lo));
            if (rows == null) {
                block(out, code, "Statut " + statusText.substring(7) + " · code absent de la table PP2000 de ce calculateur (PP2000 ne l’affiche pas)\nCode inconnu de PP2000 pour ce calculateur.", data, i);
                continue;
            }
            if ("x".equals(rows.get(0)[4])) {
                block(out, code, "Statut " + statusText.substring(7) + " · le CAL et la base PP2000 ne donnent pas le même code PSA : non traduit\nSources PP2000 contradictoires pour ce code : aucun libellé affiché.", data, i);
                continue;
            }
            // Une table par variante de calculateur (CAL16/168/186 : CEF, CFI, CFV) ; résultats identiques regroupés.
            java.util.List<String> variants = edc15Variants(profileId);
            Map<String, java.util.List<String>> results = new java.util.LinkedHashMap<>();
            for (String variant : variants) {
                java.util.List<String[]> own = new java.util.ArrayList<>();
                for (String[] row : rows) if (row[5].isEmpty() || row[5].equals(variant)) own.add(row);
                java.util.List<String> texts = decodeEdc15(own, status, everyBit, statusText);
                if (texts.isEmpty()) texts.add(own.isEmpty()
                    ? "Statut " + statusText.substring(7) + " · code absent de la table PP2000 pour cette variante (PP2000 ne l’affiche pas)."
                    : status == 0 ? "Statut 00 : aucun bit d’état, PP2000 n’affiche rien pour cet enregistrement."
                    : "Statut " + statusText.substring(7) + " · aucune caractérisation PP2000 pour ces bits d’état (PP2000 ne l’affiche pas).");
                for (String text : texts) {
                    java.util.List<String> where = results.get(text);
                    if (where == null) results.put(text, where = new java.util.ArrayList<>());
                    where.add(variant);
                }
            }
            for (Map.Entry<String, java.util.List<String>> e : results.entrySet()) {
                String text = e.getKey();
                if (variants.size() > 1 && e.getValue().size() < variants.size()) {
                    StringBuilder names = new StringBuilder();
                    for (String v : e.getValue()) names.append(names.length() > 0 ? ", " : "").append(v);
                    text += "\nSeulement pour la variante " + names + " du calculateur : PP2000 la reconnaît à l’identification, PP406 ne sait pas encore laquelle est branchée.";
                }
                block(out, code, text, data, i);
            }
        }
        if (received != announced)
            out.append("\n\nListe ").append(received < announced ? "incomplète" : "inattendue").append(" : ").append(announced)
               .append(" défaut(s) annoncé(s), ").append(received).append(" reçu(s) ; la suite (DEFAUTS_SUITE) n’est pas demandée.");
        return out.toString();
    }

    /** Ordre des CAL : CAL207/468 bit par bit (un défaut par bit) ; CAL16/168/186 entrée par entrée (un seul défaut). */
    private static java.util.List<String> decodeEdc15(java.util.List<String[]> rows, int status, boolean everyBit, String statusText) {
        java.util.List<String> found = new java.util.ArrayList<>();
        if (everyBit) {
            for (int bit = 0; bit < 8; bit++) {
                if ((status & (1 << bit)) == 0) continue;
                for (String[] row : rows) {
                    char letter = row[3].charAt(bit);
                    if (letter == '-') continue;
                    found.add(characterised(row, letter, bit, statusText));
                    break;
                }
            }
        } else {
            search:
            for (String[] row : rows)
                for (int bit = 0; bit < 8; bit++) {
                    char letter = row[3].charAt(bit);
                    if ((status & (1 << bit)) == 0 || letter == '-') continue;
                    found.add(characterised(row, letter, bit, statusText));
                    break search;
                }
        }
        return found;
    }

    private static final Map<Integer, java.util.List<String>> EDC15_VARIANTS = new HashMap<>();

    /** Variantes de calculateur de la table (CEF, CFI, CFV), ou une seule variante vide si la table n'en a pas. */
    private static synchronized java.util.List<String> edc15Variants(int profileId) {
        java.util.List<String> v = EDC15_VARIANTS.get(profileId);
        if (v == null) {
            v = new java.util.ArrayList<>();
            for (String[] row : EngineFaultTablesEdc15.codes(profileId)) if (!row[5].isEmpty() && !v.contains(row[5])) v.add(row[5]);
            if (v.isEmpty()) v.add("");
            EDC15_VARIANTS.put(profileId, v);
        }
        return v;
    }

    private static String characterised(String[] row, char letter, int bit, String statusText) {
        return "Caractérisation " + letter + " (bit " + bit + ") · " + statusText + " · code PSA " + row[1] + letter + " s’il est présent, "
            + row[2] + letter + " s’il est mémorisé\nPrésent ou mémorisé : PP2000 le demande au calculateur par une requête de contexte que PP406 n’envoie pas. "
            + "Libellé PP2000 non disponible (thésaurus chiffré).";
    }

    private static synchronized Map<String, String[]> codes(int profileId) {
        Map<String, String[]> m = CODES.get(profileId);
        if (m == null) {
            m = new HashMap<>();
            for (String[] row : EngineFaultTables.codes(profileId)) m.put(row[0], row);
            CODES.put(profileId, m);
        }
        return m;
    }

    private static synchronized Map<String, String> labels(int profileId) {
        Map<String, String> m = LABELS.get(profileId);
        if (m == null) {
            m = new HashMap<>();
            for (String[] row : EngineFaultTables.labels(profileId)) m.put(row[0], row[1]);
            LABELS.put(profileId, m);
        }
        return m;
    }

    /** Code au format OBD/SAE : deux bits de tête P, C, B ou U, puis quatre chiffres. */
    public static String obd(int hi, int lo) {
        return "PCBU".charAt((hi >> 6) & 3) + String.format(Locale.ROOT, "%d%X%02X", (hi >> 4) & 3, hi & 15, lo);
    }

    /**
     * Texte de défauts au format des autres relevés (bloc « code », puis description ; la première ligne de description
     * sert d'aperçu), ou null si le profil n'est pas pris en charge ou si la réponse n'a pas la forme attendue : le texte
     * brut habituel est alors conservé, sans conclusion.
     */
    public static String format(int profileId, byte[] data) {
        if (!supports(profileId) || data == null || data.length < 2 || (data[0] & 255) != 0x57 || (data.length - 2) % 3 != 0) return null;
        if (edc15(profileId)) return formatEdc15(profileId, data);
        int announced = data[1] & 255, received = (data.length - 2) / 3;
        if (announced == 0 && received == 0) return "Aucun défaut retourné par le calculateur.";
        Map<String, String[]> table = codes(profileId);
        Map<String, String> text = labels(profileId);
        StringBuilder out = new StringBuilder();
        for (int i = 2; i + 3 <= data.length; i += 3) {
            int hi = data[i] & 255, lo = data[i + 1] & 255, status = data[i + 2] & 255;
            boolean permanent = status >= PRESENT_THRESHOLD;
            StringBuilder state = new StringBuilder(permanent ? "Permanent" : "Fugitif")
                .append(String.format(Locale.ROOT, " · statut %02X", status));
            String label = null;
            boolean ambiguous = false;
            String[] row = table.get(String.format(Locale.ROOT, "%02x%02x", hi, lo));
            boolean contradictory = row != null && "x".equals(row[2]);
            if (row == null) {
                state.append(" · code absent de la table PP2000 de ce calculateur (PP2000 ne l’affiche pas)");
            } else if (contradictory) {
                state.append(" · le CAL et la base PP2000 ne donnent pas le même code PSA : non traduit");
            } else {
                String[] options = row[1].split("\\|");
                StringBuilder internal = new StringBuilder();
                for (String option : options) {
                    String[] pair = option.split("/");
                    String code = pair[permanent ? 0 : Math.min(1, pair.length - 1)];
                    if (internal.length() > 0) internal.append(" ou ");
                    internal.append(code);
                    String l = text.get(code);
                    if (l == null) l = text.get(pair[0]);
                    if (l != null) {
                        if (label != null && !label.equals(l)) ambiguous = true;
                        else label = l;
                    }
                }
                state.append(" · code PSA ").append(internal);
                if (options.length > 1) state.append(" (selon la variante du calculateur)");
                else if ("v".equals(row[2])) state.append(" (code d’une variante du calculateur)");
            }
            if (out.length() > 0) out.append("\n\n");
            out.append(obd(hi, lo)).append('\n');
            if (label != null && !ambiguous) out.append(label).append('\n').append(state);
            else out.append(state).append('\n').append(row == null ? "Code inconnu de PP2000 pour ce calculateur."
                : contradictory ? "Sources PP2000 contradictoires pour ce code : aucun libellé affiché." : "Libellé PP2000 non disponible pour ce calculateur.");
            out.append("\nContexte brut : ").append(VciUsbProtocol.hex(Arrays.copyOfRange(data, i, i + 3)).toUpperCase(Locale.ROOT));
        }
        if (received != announced)
            out.append("\n\nListe ").append(received < announced ? "incomplète" : "inattendue").append(" : ").append(announced)
               .append(" défaut(s) annoncé(s), ").append(received).append(" reçu(s) ; la suite (DEFAUTS_SUITE) n’est pas demandée.");
        return out.toString();
    }
}
