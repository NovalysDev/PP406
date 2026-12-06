import com.cockpit406.diagnostic.BatteryVoltageLight;
import com.cockpit406.diagnostic.BatteryVoltageLight.Color;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Témoin batterie : valeurs synthétiques, puis rejeu facultatif de sessions USB réelles passées en arguments
 * (trames group0/group2 du MP7.0, tension = octet 3 × 141/200 / 10 comme Mp70Decoder).
 */
public final class BatteryVoltageLightTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        BatteryVoltageLight b = new BatteryVoltageLight();
        long t = 1_000_000;
        check(b.update(null, 800.0, true, null, null, t) == Color.OFF, "sans tension : gris");
        check(b.update(14.0, 800.0, false, null, null, t) == Color.OFF, "mesure ancienne : gris");
        check(b.update(14.0, 800.0, true, null, null, t) == Color.GREEN, "14,0 V moteur tournant : vert tout de suite");
        check(b.update(12.5, 800.0, true, null, null, t += 1000) == Color.GREEN, "12,5 V moteur tournant : encore vert pendant 5 s");
        check(b.update(12.5, 800.0, true, null, null, t += 4000) == Color.GREEN, "12,5 V depuis 4 s : encore vert");
        check(b.update(12.5, 800.0, true, null, null, t += 1000) == Color.RED, "12,5 V depuis 5 s : rouge");
        check(b.explanation().contains("13,0 à 15,0 V"), "plage citée : " + b.explanation());
        check(b.update(14.0, 800.0, true, null, null, t += 500) == Color.RED, "retour correct : reste rouge 2 s");
        check(b.update(14.0, 800.0, true, null, null, t += 2000) == Color.GREEN, "correct depuis 2 s : vert");
        check(b.update(15.4, 3000.0, true, null, null, t += 100) == Color.GREEN, "surtension brève : vert");
        check(b.update(15.4, 3000.0, true, null, null, t += 5000) == Color.RED, "15,4 V depuis 5 s : rouge (surcharge)");

        // Moteur arrêté, contact mis : au moins 12,0 V.
        BatteryVoltageLight off = new BatteryVoltageLight();
        long u = 0;
        check(off.update(12.3, 0.0, true, null, null, u) == Color.GREEN, "12,3 V contact mis : vert");
        check(off.update(11.6, 0.0, true, null, null, u += 6000) == Color.GREEN, "11,6 V : vert les 5 premières secondes");
        check(off.update(11.6, 0.0, true, null, null, u += 5000) == Color.RED, "11,6 V depuis 5 s : rouge");

        // Démarrage : démarreur puis 10 s de délai, pas de jugement même à 9,5 V puis 10,2 V.
        BatteryVoltageLight start = new BatteryVoltageLight();
        long s = 0;
        check(start.update(12.4, 0.0, true, null, null, s) == Color.GREEN, "contact mis");
        check(start.update(9.5, 240.0, true, null, null, s += 300) == Color.GREEN, "démarreur : pas de jugement");
        check(start.update(10.2, 840.0, true, null, null, s += 300) == Color.GREEN, "juste démarré : pas de jugement");
        check(start.update(10.2, 840.0, true, null, null, s += 9000) == Color.GREEN, "toujours dans le délai de 10 s");
        check(start.explanation().contains("10 s"), "délai expliqué");
        check(start.update(12.6, 840.0, true, null, null, s += 1500) == Color.GREEN, "délai fini, 12,6 V : le rouge attend 5 s");
        check(start.update(12.6, 840.0, true, null, null, s += 5000) == Color.RED, "alternateur qui ne charge pas : rouge");

        // Lecture ouverte moteur déjà tournant : jugée tout de suite, sans délai de démarrage.
        BatteryVoltageLight running = new BatteryVoltageLight();
        check(running.update(13.8, 1500.0, true, null, null, 0) == Color.GREEN, "ouverture moteur tournant : vert");

        // Limites personnelles « Tension calculateur » : elles remplacent la plage moteur tournant.
        BatteryVoltageLight personal = new BatteryVoltageLight();
        check(personal.update(13.4, 800.0, true, 13.5, 14.6, 0) == Color.OFF, "13,4 V sous la limite personnelle 13,5 : pas de vert");
        check(personal.update(13.4, 800.0, true, 13.5, 14.6, 5000) == Color.RED, "13,4 V depuis 5 s : rouge");

        // Perte de la lecture : retour au gris.
        check(personal.update(13.4, 800.0, false, 13.5, 14.6, 5100) == Color.OFF, "lecture perdue : gris");

        int sessions = 0;
        for (String path : args) {
            sessions++;
            replay(path);
        }
        System.out.println("Témoin batterie : seuils, délais et limites personnelles vérifiés (synthétique)"
            + (sessions == 0 ? "" : " ; " + sessions + " sessions réelles rejouées sans rouge") + ".");
    }

    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"(group0|group2)\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*1\\b");
    private static final Pattern DATA = Pattern.compile("\"data\"\\s*:\\s*\"([0-9a-fA-F]+)\"");
    private static final Pattern TIME = Pattern.compile("\"time_ms\"\\s*:\\s*(\\d+)");

    private static void replay(String path) throws Exception {
        BatteryVoltageLight light = new BatteryVoltageLight();
        int frames = 0, green = 0;
        for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
            if (!line.contains("\"command\"") || !NAME.matcher(line).find() || !STATUS.matcher(line).find()) continue;
            Matcher d = DATA.matcher(line), t = TIME.matcher(line);
            if (!d.find() || !t.find()) continue;
            String hex = d.group(1);
            if (hex.length() < 8 || !hex.substring(0, 2).equals("11")) continue;
            int group = Integer.parseInt(hex.substring(2, 4), 16), length = hex.length() / 2;
            if ((group != 0 && group != 2) || length != (group == 0 ? 20 : 24)) continue;
            double rpm = Integer.parseInt(hex.substring(4, 6), 16) * 40;
            double volts = (Integer.parseInt(hex.substring(6, 8), 16) * 141 / 200) / 10.0;
            Color c = light.update(volts, rpm, true, null, null, Long.parseLong(t.group(1)));
            check(c != Color.RED, path + " : rouge à " + volts + " V, " + rpm + " tr/min");
            frames++;
            if (c == Color.GREEN) green++;
        }
        check(frames > 0, path + " : aucune trame de mesure");
        System.out.println("  " + Paths.get(path).getFileName() + " : " + frames + " trames, vert sur " + green);
    }
}
