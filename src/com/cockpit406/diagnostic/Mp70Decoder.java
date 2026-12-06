package com.cockpit406.diagnostic;

import java.util.LinkedHashMap;
import java.util.Map;

/** Decodes only the two MP7.0 layouts verified on this car. No transport or commands. */
public final class Mp70Decoder {
    private Mp70Decoder() {}

    public static Map<String, Double> decode(String hex) {
        if (hex == null || (hex.length() & 1) != 0) throw new IllegalArgumentException("Invalid hex");
        int[] data = new int[hex.length() / 2];
        for (int i = 0; i < data.length; i++) {
            int high = Character.digit(hex.charAt(i * 2), 16);
            int low = Character.digit(hex.charAt(i * 2 + 1), 16);
            if (high < 0 || low < 0) throw new IllegalArgumentException("Invalid hex");
            data[i] = high * 16 + low;
        }
        if (data.length < 2 || data[0] != 0x11) throw new IllegalArgumentException("Not a measurement");
        int group = data[1];
        if ((group != 0 && group != 2) || data.length != (group == 0 ? 20 : 24)) {
            throw new IllegalArgumentException("Unverified group or length");
        }
        Map<String, Double> values = new LinkedHashMap<>();
        put(values, "group", group);
        put(values, "rpm", data[2] * 40);
        put(values, "battery_v", (data[3] * 141 / 200) / 10.0);
        if (group == 2) {
            put(values, "throttle_deg", (data[7] * 79 / 20) / 10.0);
            put(values, "throttle_mv", data[8] * 98 / 5);
            put(values, "coolant_r_c", data[9] * 3 / 4 - 48);
            put(values, "coolant_s_c", data[10] * 3 / 4 - 48);
            put(values, "air_r_c", data[11] * 3 / 4 - 48);
            put(values, "air_s_c", data[12] * 3 / 4 - 48);
            put(values, "idle_duty_pct", data[13]);
            put(values, "map_mbar", data[14] * 71 / 16);
            put(values, "canister_duty_pct", data[16] * 25 / 64);
            put(values, "oxygen_mv", data[18] * 247 / 50);
            put(values, "speed_kmh", data[21] * 39 / 35);
            // États de la page M2 du script LEXIA du MP7.0 (RTEP/EBP/NTEST/EBP_0M__.TT, libellés du dictionnaire
            // LIGNE6), recoupés sur 9 608 trames réelles : le papillon « Ralenti » n'apparaît qu'à angle nul, « Plein gaz »
            // qu'au-delà de 60° ; chaque rapport correspond à un rapport vitesse/régime constant.
            throttleState(values, data[6]);
            put(values, "canister_state", data[15] == 1 ? 1 : 0);
            put(values, "oxygen_state", data[17] == 1 ? 1 : 0);
            put(values, "ac_allowed", data[19] == 1 ? 1 : 0);
            put(values, "gearbox_auto", data[22] == 1 ? 1 : 0);
            // Boîte manuelle : 0 = point mort, 1 à 5 = rapport. Boîte automatique (DRIVE0..4, NEUTRE, RECUL) : non vérifiée.
            if (data[22] != 1 && data[23] <= 5) put(values, "gear", data[23]);
        } else {
            put(values, "load_ms", (data[5] / 2) / 10.0);
            put(values, "injection_ms", ((data[6] << 8 | data[7]) / 75) / 10.0);
            put(values, "throttle_deg", (data[10] * 79 / 20) / 10.0);
            put(values, "throttle_mv", data[11] * 98 / 5);
            put(values, "coolant_r_c", data[12] * 3 / 4 - 48);
            put(values, "coolant_s_c", data[13] * 3 / 4 - 48);
            put(values, "air_r_c", data[14] * 3 / 4 - 48);
            put(values, "air_s_c", data[15] * 3 / 4 - 48);
            put(values, "map_mbar", data[16] * 71 / 16);
            put(values, "oxygen_mv", data[19] * 247 / 50);
            // Page M0 du même script : commande de ralenti (égale à celle du groupe 2 sur les trajets), état papillon, canister.
            put(values, "idle_duty_pct", data[17]);
            throttleState(values, data[9]);
            put(values, "canister_state", data[18] == 1 ? 1 : 0);
        }
        return values;
    }

    /** 1 = Ralenti, 2 = Mi-course, 4 = Plein gaz (masque 7 du script) ; autre valeur : LEXIA affiche « --------- ». */
    private static void throttleState(Map<String, Double> values, int raw) {
        int state = raw & 7;
        if (state == 1 || state == 2 || state == 4) put(values, "throttle_state", state);
    }

    /** Libellés LEXIA (dictionnaire LIGNE6) des états ; null si la valeur n'en a pas. */
    public static String throttleLabel(Double state) {
        if (state == null) return null;
        switch (state.intValue()) {
            case 1: return "Ralenti";
            case 2: return "Mi-course";
            case 4: return "Plein gaz";
            default: return null;
        }
    }

    public static String gearLabel(Double gear) {
        if (gear == null || gear < 0 || gear > 5 || gear != Math.floor(gear)) return null;
        int g = gear.intValue();
        return g == 0 ? "N" : g == 1 ? "1re" : g + "e";
    }

    /** Ligne d'états pour la zone des trames brutes. */
    public static String statesLine(Map<String, Double> values) {
        StringBuilder out = new StringBuilder("États LEXIA :");
        String throttle = throttleLabel(values.get("throttle_state"));
        if (throttle != null) out.append(" papillon ").append(throttle).append(" ·");
        Double gear = values.get("gear"), auto = values.get("gearbox_auto");
        if (auto != null) out.append(auto == 1 ? " boîte BVA ·" : " boîte BVM ·");
        String g = gearLabel(gear);
        if (g != null) out.append(" rapport ").append(g.equals("N") ? "point mort" : g).append(" ·");
        appendFlag(out, values, "canister_state", "canister");
        appendFlag(out, values, "oxygen_state", "sonde O2");
        appendFlag(out, values, "ac_allowed", "autorisation clim");
        String text = out.toString();
        if (text.endsWith(" ·")) text = text.substring(0, text.length() - 2);
        return text.equals("États LEXIA :") ? null : text;
    }

    private static void appendFlag(StringBuilder out, Map<String, Double> values, String key, String label) {
        Double v = values.get(key);
        if (v != null) out.append(' ').append(label).append(' ').append(v.intValue()).append(" ·");
    }

    private static void put(Map<String, Double> values, String key, double value) {
        values.put(key, value);
    }
}
