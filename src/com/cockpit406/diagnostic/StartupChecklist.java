package com.cockpit406.diagnostic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Contrôle au démarrage, ligne par ligne, entre les deux compteurs.
 * Chaque ligne suit les défauts que le calculateur moteur a lui-même enregistrés avec ses propres seuils :
 * OK = le calculateur ne signale rien pour cet organe. PP406 n'ajoute aucun seuil chiffré.
 * Seule la première lecture des défauts d'une session est prise en compte.
 */
public final class StartupChecklist {
    public enum Status { WAITING, OK, FUGITIVE, UNKNOWN, ERROR }
    /** Délai entre deux lignes révélées : « vérif … OK, la suivante ». */
    public static final long REVEAL_STEP_MS = 220;

    public static final class Item {
        public final String key, label, valueKey, unit;
        public final int decimals;
        Status status = Status.WAITING;
        final List<String> faults = new ArrayList<>();
        Double value;
        Item(String key, String label, String valueKey, String unit, int decimals) {
            this.key = key; this.label = label; this.valueKey = valueKey; this.unit = unit; this.decimals = decimals;
        }
        public Status status() { return status; }
        public List<String> faults() { return Collections.unmodifiableList(faults); }
        public String value() {
            if (value == null || unit.isEmpty()) return "";
            return String.format(Locale.FRANCE, "%." + decimals + "f %s", value, unit);
        }
    }

    private final List<Item> items = new ArrayList<>();
    private final Item other = new Item("other", "Autres défauts", null, "", 0);
    private boolean started, resolved, unreadable;
    private long resolvedAt = -1;

    public StartupChecklist() {
        add("ecu", "Calculateur", null, "", 0);
        add("battery", "Batterie", "battery_v", "V", 1);
        add("coolant", "Sonde eau", "coolant_r_c", "°C", 0);
        add("air", "Sonde air", "air_r_c", "°C", 0);
        add("map", "Pression tubulure", "map_mbar", "mbar", 0);
        add("throttle", "Papillon", "throttle_deg", "°", 1);
        add("rpm", "Capteur régime", "rpm", "tr/min", 0);
        add("speed", "Capteur vitesse", "speed_kmh", "km/h", 0);
        add("ignition", "Allumage", null, "", 0);
        add("injection", "Injection", "injection_ms", "ms", 1);
        add("lambda", "Sonde à oxygène", "oxygen_mv", "mV", 0);
        add("idle", "Ralenti", "idle_duty_pct", "%", 0);
        add("canister", "Canister", "canister_duty_pct", "%", 0);
    }

    private void add(String key, String label, String valueKey, String unit, int decimals) {
        items.add(new Item(key, label, valueKey, unit, decimals));
    }

    /** Lignes affichées : la ligne « Autres défauts » n'apparaît que si un code n'est rangé nulle part. */
    public List<Item> lines() {
        List<Item> out = new ArrayList<>(items);
        if (!other.faults.isEmpty()) out.add(other);
        return out;
    }

    /** Recherche sans calculateur identifié (07/12/2026) : « … » animés pendant 20 s, puis « N/C ». */
    public static final long SEARCH_MS = 20000;
    private long searchSince = -1;
    /** Écran ouvert, ou session moteur ouverte sans calculateur identifié : la recherche (re)commence. */
    public void search(long now) { if (!started) searchSince = now; }
    public boolean searching(long now) { return !started && searchSince >= 0 && now - searchSince < SEARCH_MS; }
    public boolean notConnected(long now) { return !started && searchSince >= 0 && now - searchSince >= SEARCH_MS; }
    public boolean started() { return started; }
    public boolean resolved() { return resolved; }
    public boolean unreadable() { return unreadable; }

    /** Session moteur ouverte, calculateur pas encore identifié : rien n'est animé. */
    public void reset() { begin(); started = false; }

    /** Calculateur MP7.0 du V6 ES9J4 identifié : tout repasse en attente de la lecture des défauts. */
    public void begin() {
        started = true; resolved = false; unreadable = false; resolvedAt = -1;
        for (Item item : items) { item.status = Status.WAITING; item.faults.clear(); item.value = null; }
        other.status = Status.WAITING; other.faults.clear();
    }

    /** Organe concerné par un libellé de défaut du calculateur moteur. */
    static String family(String label) {
        String t = label.toLowerCase(Locale.ROOT);
        if (t.contains("thermistance eau")) return "coolant";
        if (t.contains("thermistance air")) return "air";
        if (t.contains("pression tubulure")) return "map";
        if (t.contains("papillon")) return "throttle";
        if (t.contains("capteur régime")) return "rpm";
        if (t.contains("vitesse véhicule")) return "speed";
        if (t.contains("bobine") || t.contains("cliquetis") || t.contains("shunt allumage")) return "ignition";
        if (t.contains("injecteur") || t.contains("relais pompe")) return "injection";
        if (t.contains("sonde à oxygène") || t.contains("richesse")) return "lambda";
        if (t.contains("ralenti")) return "idle";
        if (t.contains("canister")) return "canister";
        if (t.contains("tension batterie")) return "battery";
        if (t.contains("calculateur")) return "ecu";
        return "other";
    }

    static Status severity(String label) {
        String t = label.toLowerCase(Locale.ROOT);
        if (t.contains("défaut fugitif")) return Status.FUGITIVE;
        return Status.ERROR;
    }

    private static Status worse(Status a, Status b) { return a.ordinal() >= b.ordinal() ? a : b; }

    private Item item(String key) {
        for (Item item : items) if (item.key.equals(key)) return item;
        return other;
    }

    /** Première liste de défauts lue après l'ouverture de la session. */
    public void faults(String reference, List<String> codes, long now) {
        if (!started || resolved) return;
        for (Item item : items) item.status = Status.OK;
        for (String code : codes) {
            String shown = code.toUpperCase(Locale.ROOT);
            List<String> labels = EcuFaults.motorLabels(reference, code);
            Set<String> families = new LinkedHashSet<>();
            for (String label : labels) families.add(family(label));
            if (labels.isEmpty() || families.size() != 1) {
                other.faults.add(shown + (labels.isEmpty() ? " · code inconnu de PP406" : " · libellé dépendant de la variante"));
                other.status = worse(other.status == Status.WAITING ? Status.UNKNOWN : other.status, Status.UNKNOWN);
                continue;
            }
            Item target = item(families.iterator().next());
            Status status = Status.FUGITIVE;
            for (String label : labels) status = worse(status, severity(label));
            target.faults.add(shown + " · " + labels.get(0).replace('\n', ' '));
            target.status = worse(target.status, status);
        }
        resolved = true; resolvedAt = now;
    }

    /** La lecture des défauts a échoué : on ne peut rien conclure. */
    public void unavailable(long now) {
        if (!started || resolved) return;
        for (Item item : items) item.status = Status.UNKNOWN;
        unreadable = true; resolved = true; resolvedAt = now;
    }

    /** Dernière valeur récente de chaque organe, affichée à côté de son statut. */
    public void values(Map<String, Double> values, Map<String, Long> ages, long sessionStart, long now) {
        if (!started) return;
        for (Item item : items) {
            if (item.valueKey == null) continue;
            Double v = values.get(item.valueKey);
            Long stamp = ages.get(item.valueKey);
            if (v != null && !v.isNaN() && !v.isInfinite() && stamp != null && stamp >= sessionStart && stamp <= now && now - stamp < 3000) item.value = v;
        }
    }

    /** Statut visible à l'instant : les lignes se révèlent l'une après l'autre. */
    public Status visibleStatus(int index, long now) {
        if (!resolved || now < resolvedAt + (long) index * REVEAL_STEP_MS) return Status.WAITING;
        return lines().get(index).status;
    }

    /** Ligne en cours de vérification (points animés), ou -1 quand tout est affiché. */
    public int checkingIndex(long now) {
        if (!started) return -1;
        if (!resolved) return 0;
        int count = lines().size();
        long elapsed = now - resolvedAt;
        int index = (int) Math.max(0, elapsed / REVEAL_STEP_MS);
        return index < count ? index : -1;
    }

    public boolean animating(long now) { return started && checkingIndex(now) >= 0 || searching(now); }

    public int problems() {
        int n = 0;
        for (Item item : lines()) if (item.status == Status.ERROR || item.status == Status.UNKNOWN || item.status == Status.FUGITIVE) n++;
        return n;
    }

    /** Témoin moteur : défaut permanent ou code inconnu enregistré par le calculateur. */
    public boolean engineLight() {
        if (!resolved || unreadable) return false;
        for (Item item : lines()) if (item.status == Status.ERROR || item.status == Status.UNKNOWN) return true;
        return false;
    }

    /** Témoin batterie : défaut « tension batterie » enregistré par le calculateur. */
    public boolean batteryLight() {
        return resolved && !unreadable && item("battery").status == Status.ERROR;
    }

    public String title(long now) {
        if (!started) return searching(now) ? "Recherche des capteurs…" : notConnected(now) ? "Contrôle · non connecté" : "Contrôle au démarrage";
        if (animating(now)) return "Contrôle en cours…";
        if (unreadable) return "Défauts illisibles";
        int n = problems();
        return n == 0 ? "Contrôle · tout OK" : "Contrôle · " + n + (n == 1 ? " alerte" : " alertes");
    }

    /**
     * Position en lignes sous l'ordonnée y de la liste dessinée (StartupChecklistView) : la ligne i a sa ligne de base à
     * pad + row × (i + 2,15) et occupe la bande [base − 0,85 row ; base + 0,15 row[ ; la partie entière donne la ligne,
     * la partie décimale la place dedans (0 = haut, 1 = bas).
     */
    public static float linePosition(float y, float pad, float row) {
        return (y - pad) / row - 1.3f;
    }

    public static String word(Status status) {
        switch (status) {
            case OK: return "OK";
            case ERROR: return "erreur";
            case FUGITIVE: return "fugitif";
            case UNKNOWN: return "?";
            default: return "…";
        }
    }

    /** Texte détaillé pour la fenêtre ouverte en touchant la liste. */
    public String details() {
        StringBuilder out = new StringBuilder();
        if (!started) return "Le contrôle démarre tout seul dès que le calculateur moteur du V6 ES9J4 est identifié. Branche la LEXIA et mets le contact.";
        if (!resolved) return "Lecture des défauts du calculateur en cours…";
        if (unreadable) out.append("La lecture des défauts n’a pas abouti : aucune conclusion possible. Relis les défauts dans l’onglet Défauts.\n\n");
        for (Item item : lines()) {
            out.append(item.label).append(" : ").append(word(item.status));
            String value = item.value();
            if (!value.isEmpty()) out.append(" · ").append(value);
            out.append('\n');
            for (String fault : item.faults) {
                out.append("   ").append(fault).append('\n');
                // En clair, en une ligne (07/12/2026) ; l'explication complète est dans l'onglet Défauts.
                int cut = fault.indexOf(" · ");
                out.append("      → ").append(FaultExplanations.explain("motor", cut < 0 ? fault : fault.substring(cut + 3)).brief).append('\n');
            }
        }
        out.append("\nExplication complète de chaque défaut : onglet Défauts, toucher le code.\n")
           .append("OK = le calculateur moteur n’a enregistré aucun défaut pour cet organe. ")
           .append("Les limites sont celles que Peugeot a programmées dans le calculateur ; PP406 n’en ajoute aucune.\n")
           .append("Erreur = défaut permanent · fugitif = défaut apparu puis disparu · ? = code non identifié.");
        return out.toString();
    }

    Map<String, Status> snapshot() {
        Map<String, Status> out = new HashMap<>();
        for (Item item : lines()) out.put(item.key, item.status);
        return out;
    }
}
