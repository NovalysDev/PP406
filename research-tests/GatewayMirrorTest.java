import com.cockpit406.diagnostic.GatewayMirror;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Affichage miroir par la passerelle (08/12/2026) : ce que l'appareil qui commande envoie est relu à l'identique
 * par l'autre appareil (valeurs moteur, référence, défauts, fin de lecture).
 */
public final class GatewayMirrorTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) {
        Map<String, Double> decoded = new LinkedHashMap<>();
        decoded.put("group", 2.0);
        decoded.put("rpm", 812.0);
        decoded.put("speed_kmh", 0.0);
        decoded.put("coolant_r_c", -3.25);
        decoded.put("oxygen_mv", 1.0E-4);
        decoded.put("bad", Double.NaN);
        String text = GatewayMirror.values(2, decoded);
        check(!text.contains("group=") && !text.contains("bad"), "ni la clé group ni une valeur NaN : " + text);
        GatewayMirror.Frame f = GatewayMirror.parse(text);
        check(f != null && f.kind == GatewayMirror.VALUES && f.group == 2, "échantillon du groupe 2");
        check(f.values.size() == 4, "4 valeurs : " + f.values);
        check(f.values.get("rpm") == 812.0 && f.values.get("speed_kmh") == 0.0, "régime et vitesse");
        check(f.values.get("coolant_r_c") == -3.25 && f.values.get("oxygen_mv") == 1.0E-4, "négatif et notation scientifique");
        check(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 200, "message court : " + text.length());

        GatewayMirror.Frame id = GatewayMirror.parse(GatewayMirror.identified("9640123480"));
        check(id.kind == GatewayMirror.IDENTIFIED && id.text.equals("9640123480"), "référence du calculateur");

        GatewayMirror.Frame faults = GatewayMirror.parse(GatewayMirror.faults(Arrays.asList("P0562 fugitif", "1234, inconnu")));
        check(faults.kind == GatewayMirror.FAULTS && faults.items.equals(Arrays.asList("P0562 fugitif", "1234, inconnu")), "défauts, virgule comprise : " + faults.items);
        GatewayMirror.Frame none = GatewayMirror.parse(GatewayMirror.faults(Arrays.<String>asList()));
        check(none.kind == GatewayMirror.FAULTS && none.items.isEmpty(), "aucun défaut");

        check(GatewayMirror.parse(GatewayMirror.ended()).kind == GatewayMirror.ENDED, "fin de lecture");
        check(GatewayMirror.parse("") == null && GatewayMirror.parse("Z|x") == null && GatewayMirror.parse("V|x|rpm=1") == null, "messages illisibles ignorés");
        GatewayMirror.Frame empty = GatewayMirror.parse(GatewayMirror.values(0, new LinkedHashMap<String, Double>()));
        check(empty.kind == GatewayMirror.VALUES && empty.group == 0 && empty.values.isEmpty(), "échantillon vide");
        System.out.println("GatewayMirrorTest OK");
    }
}
