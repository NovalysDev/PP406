import com.cockpit406.diagnostic.Mp70Decoder;

import java.util.Map;

/**
 * États du MP7.0 ajoutés d'après le script LEXIA (RTEP/EBP/NTEST/EBP_0M__.TT, pages M0 et M2, dictionnaire LIGNE6).
 * Trames réelles de la voiture (sessions du 15/11/2026, tablette P028).
 */
public final class Mp70StatesTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) {
        // 2 000 tr/min à 44 km/h = 22,0 km/h pour 1 000 tr/min : la 3e sur les trajets enregistrés.
        Map<String, Double> third = Mp70Decoder.decode("110232c2c32b022245b2b27d7d2d52014101720000280003");
        check(third.get("rpm") == 2000 && third.get("speed_kmh") == 44, "régime/vitesse : " + third);
        check(third.get("gear") == 3 && Mp70Decoder.gearLabel(third.get("gear")).equals("3e"), "3e : " + third.get("gear"));
        check(third.get("gearbox_auto") == 0, "boîte manuelle");
        check(third.get("throttle_state") == 2 && Mp70Decoder.throttleLabel(third.get("throttle_state")).equals("Mi-course"), "papillon mi-course");
        check(third.get("oxygen_state") == 1 && third.get("canister_state") == 1 && third.get("ac_allowed") == 0, "états : " + third);
        check(Mp70Decoder.statesLine(third).equals("États LEXIA : papillon Mi-course · boîte BVM · rapport 3e · canister 1 · sonde O2 1 · autorisation clim 0"),
            Mp70Decoder.statesLine(third));

        // Plein gaz : état 4 seulement au-delà de 60° de papillon (79,7° ici), en 1re.
        Map<String, Double> full = Mp70Decoder.decode("110293bcbb9304caeeaeae757560cd00ff01b90000290001");
        check(full.get("throttle_state") == 4 && full.get("throttle_deg") > 60, "plein gaz : " + full);
        check(Mp70Decoder.gearLabel(full.get("gear")).equals("1re"), "1re");

        // Démarrage à froid au point mort : papillon au ralenti, sonde O2 pas encore active, canister fermé.
        Map<String, Double> cold = Mp70Decoder.decode("110200afad02010024a4a47f8132d5000000a00000000000");
        check(cold.get("throttle_state") == 1 && cold.get("throttle_deg") == 0, "ralenti : " + cold);
        check(cold.get("gear") == 0 && Mp70Decoder.gearLabel(cold.get("gear")).equals("N"), "point mort");
        check(cold.get("oxygen_state") == 0 && cold.get("canister_state") == 0, "à froid : " + cold);

        // Groupe 0 : commande de ralenti (octet 17), état papillon (octet 9), canister (octet 18).
        Map<String, Double> g0 = Mp70Decoder.decode("110028c2c2300a5300022246b2b278785d2b010a");
        check(g0.get("idle_duty_pct") == 43 && g0.get("throttle_state") == 2 && g0.get("canister_state") == 1, "groupe 0 : " + g0);
        check(!g0.containsKey("gear"), "pas de rapport dans le groupe 0");

        // Valeurs sans libellé LEXIA : rien d'inventé.
        Map<String, Double> odd = Mp70Decoder.decode("110232c2c32b032245b2b27d7d2d52014101720000280109");
        check(!odd.containsKey("throttle_state"), "état papillon 3 inconnu");
        check(!odd.containsKey("gear") && odd.get("gearbox_auto") == 1, "boîte automatique : rapport non affiché");
        check(Mp70Decoder.gearLabel(6.0) == null && Mp70Decoder.gearLabel(null) == null, "rapport hors plage");
        System.out.println("Mp70StatesTest OK · " + Mp70Decoder.statesLine(third));
    }
}
