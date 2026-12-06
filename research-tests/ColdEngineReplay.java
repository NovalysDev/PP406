import com.cockpit406.diagnostic.ColdEngineAdvice;
import com.cockpit406.diagnostic.ColdEngineAdvice.State;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rejoue des sessions USB réelles du MP7.0 dans ColdEngineAdvice (règle du 06/12 : 2 000 tr/min sous 40 °C, 2 800 de 40 à 80 °C)
 * et liste les alertes qui seraient apparues. Mêmes décodages que Mp70Decoder : régime octet 2 × 40, eau r octet 9 × 3/4 − 48
 * et papillon octet 7 × 79/20 / 10 dans le groupe 2. Ne prouve pas l'affichage sur la tablette, seulement le calcul.
 */
public final class ColdEngineReplay {
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"(group0|group2)\"");
    private static final Pattern STATUS = Pattern.compile("\"status\"\\s*:\\s*1\\b");
    private static final Pattern DATA = Pattern.compile("\"data\"\\s*:\\s*\"([0-9a-fA-F]+)\"");
    private static final Pattern TIME = Pattern.compile("\"time_ms\"\\s*:\\s*(\\d+)");

    public static void main(String[] args) throws Exception {
        for (String path : args) {
            ColdEngineAdvice advice = new ColdEngineAdvice();
            Double coolant = null, throttle = null;
            long first = -1;
            int warnings = 0, voices = 0;
            StringBuilder list = new StringBuilder();
            for (String line : Files.readAllLines(Paths.get(path), StandardCharsets.UTF_8)) {
                if (!line.contains("\"command\"") || !NAME.matcher(line).find() || !STATUS.matcher(line).find()) continue;
                Matcher d = DATA.matcher(line), t = TIME.matcher(line);
                if (!d.find() || !t.find()) continue;
                String hex = d.group(1);
                if (hex.length() < 8 || !hex.startsWith("11")) continue;
                int group = Integer.parseInt(hex.substring(2, 4), 16), length = hex.length() / 2;
                if ((group != 0 && group != 2) || length != (group == 0 ? 20 : 24)) continue;
                long now = Long.parseLong(t.group(1));
                if (first < 0) first = now;
                double rpm = Integer.parseInt(hex.substring(4, 6), 16) * 40;
                if (group == 2) {
                    coolant = (double) (Integer.parseInt(hex.substring(18, 20), 16) * 3 / 4 - 48);
                    throttle = (Integer.parseInt(hex.substring(14, 16), 16) * 79 / 20) / 10.0;
                }
                State before = advice.state();
                State state = advice.update(coolant, rpm, throttle, coolant != null, now);
                if (advice.speakWarning()) voices++;
                if (state == State.WARNING && before != State.WARNING) {
                    warnings++;
                    if (warnings <= 12) list.append(String.format(Locale.FRANCE, "    %6.0f s · eau %.0f °C · %.0f tr/min · papillon %.1f° · cause %s%n",
                        (now - first) / 1000.0, coolant, rpm, throttle == null ? Double.NaN : throttle, advice.cause()));
                }
            }
            System.out.println(Paths.get(path).getFileName() + " : " + warnings + " alertes, " + voices + " annonces vocales");
            System.out.print(list);
        }
    }
}
