import com.cockpit406.diagnostic.StartupChecklist;
import com.cockpit406.diagnostic.StartupChecklist.Item;
import com.cockpit406.diagnostic.StartupChecklist.Status;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Contrôle au démarrage : codes réels de la table moteur 0261204407 rangés par organe. */
public final class StartupChecklistTest {
    private static final String REF = "0261204407";
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static Status status(StartupChecklist c, String key) {
        for (Item item : c.lines()) if (item.key.equals(key)) return item.status();
        throw new AssertionError("ligne absente : " + key);
    }

    public static void main(String[] args) {
        StartupChecklist c = new StartupChecklist();
        check(!c.started() && c.checkingIndex(0) == -1, "rien avant la session");
        check(c.title(0).equals("Contrôle au démarrage"), "titre au repos");

        // Session ouverte, calculateur pas encore identifié (ou autre que le MP7.0) : rien d'animé, défauts ignorés.
        c.reset();
        check(!c.started() && !c.animating(0) && c.title(0).equals("Contrôle au démarrage"), "attente sans animation");
        c.faults(REF, Collections.emptyList(), 500);
        check(!c.resolved(), "défauts ignorés avant l'identification du MP7.0");

        c.begin();
        check(c.checkingIndex(1000) == 0 && c.visibleStatus(0, 1000) == Status.WAITING, "en attente du calculateur");
        check(c.title(1000).equals("Contrôle en cours…"), "titre pendant l'attente");

        // Aucun défaut : tout OK, révélé ligne par ligne.
        c.faults(REF, Collections.emptyList(), 10_000);
        check(c.visibleStatus(0, 10_000) == Status.OK, "première ligne tout de suite");
        check(c.visibleStatus(1, 10_000) == Status.WAITING, "deuxième ligne pas encore");
        check(c.checkingIndex(10_000 + StartupChecklist.REVEAL_STEP_MS) == 1, "la suivante");
        long end = 10_000 + StartupChecklist.REVEAL_STEP_MS * c.lines().size();
        check(c.checkingIndex(end) == -1 && !c.animating(end), "tout est affiché");
        check(c.problems() == 0 && c.title(end).equals("Contrôle · tout OK"), "tout OK");
        check(!c.engineLight() && !c.batteryLight(), "témoins éteints");
        check(c.lines().size() == 13, "13 lignes sans « Autres défauts »");

        // Une deuxième lecture dans la même session est ignorée.
        c.faults(REF, Arrays.asList("110b"), end + 1);
        check(status(c, "air") == Status.OK, "seule la première lecture compte");

        // Défauts réels : air permanent, eau fugitif, injecteur, bobine, batterie, code inconnu.
        c.begin();
        List<String> codes = Arrays.asList("110b", "2111", "160c", "170a", "1d0c", "1154", "1f77");
        c.faults(REF, codes, 0);
        check(status(c, "air") == Status.ERROR, "sonde air : défaut permanent");
        check(status(c, "coolant") == Status.FUGITIVE, "sonde eau : défaut fugitif");
        check(status(c, "injection") == Status.ERROR, "injecteurs");
        check(status(c, "ignition") == Status.ERROR, "bobine → allumage");
        check(status(c, "battery") == Status.ERROR, "tension batterie");
        check(status(c, "lambda") == Status.ERROR, "sonde à oxygène");
        check(status(c, "map") == Status.OK && status(c, "rpm") == Status.OK, "organes sans défaut");
        check(status(c, "other") == Status.UNKNOWN, "1F77 inconnu → Autres défauts");
        check(c.lines().size() == 14, "ligne « Autres défauts » ajoutée");
        check(c.engineLight() && c.batteryLight(), "témoins moteur et batterie allumés");
        check(c.details().contains("1F77 · code inconnu de PP406"), "code inconnu cité");

        // Défaut fugitif seul : pas de témoin moteur.
        c.begin();
        c.faults(REF, Arrays.asList("210b"), 0);
        check(status(c, "air") == Status.FUGITIVE && !c.engineLight(), "fugitif : témoin éteint");

        // 6D09 lu sur la voiture le 05/12 : PP2000 ignore le bit 0x40 → 2D09, tension batterie - cohérence, fugitif.
        c.begin();
        c.faults(REF, Arrays.asList("6d09"), 0);
        check(status(c, "battery") == Status.FUGITIVE && c.lines().size() == 13, "6D09 : batterie fugitif, pas « Autres »");

        // Autre référence de calculateur : rien n'est rangé, tout part dans « Autres ».
        c.begin();
        c.faults("0000000000", Arrays.asList("110b"), 0);
        check(status(c, "air") == Status.OK && status(c, "other") == Status.UNKNOWN, "référence non couverte");

        // Lecture impossible : aucune conclusion.
        c.begin();
        c.unavailable(0);
        check(c.unreadable() && status(c, "coolant") == Status.UNKNOWN && !c.engineLight(), "défauts illisibles");
        check(c.title(10_000).equals("Défauts illisibles"), "titre défauts illisibles");

        // Valeurs récentes affichées à côté du statut.
        c.begin();
        Map<String, Double> values = new HashMap<>();
        Map<String, Long> ages = new HashMap<>();
        values.put("coolant_r_c", 23.0); ages.put("coolant_r_c", 5_000L);
        values.put("map_mbar", 985.0); ages.put("map_mbar", 1_000L);
        c.values(values, ages, 2_000, 6_000);
        Item coolant = null, map = null;
        for (Item item : c.lines()) { if (item.key.equals("coolant")) coolant = item; if (item.key.equals("map")) map = item; }
        check(coolant.value().equals("23 °C"), "eau affichée : " + coolant.value());
        check(map.value().isEmpty(), "mesure d'avant la session ignorée");

        System.out.println("Contrôle au démarrage : rangement des défauts, révélation ligne par ligne et témoins vérifiés.");
    }
}
