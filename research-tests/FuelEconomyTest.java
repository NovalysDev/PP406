import com.cockpit406.diagnostic.FuelEconomy;
import java.util.HashMap;
import java.util.Map;

/** Consommation : trajet synthétique à valeurs connues, réglage ordinateur de bord puis plein. */
public final class FuelEconomyTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }
    private static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    private static Map<String, Double> group0(double injection, double rpm) {
        Map<String, Double> m = new HashMap<>(); m.put("injection_ms", injection); m.put("rpm", rpm); return m;
    }
    private static Map<String, Double> group2(double speed) {
        Map<String, Double> m = new HashMap<>(); m.put("speed_kmh", speed); m.put("rpm", 2000.0); return m;
    }

    /** Roule à vitesse et injection constantes : une trame de chaque groupe toutes les 500 ms. */
    private static long drive(FuelEconomy f, long t, long durationMs, double speed, double injection, double rpm) {
        for (long end = t + durationMs; t < end; t += 500) {
            f.sample(group0(injection, rpm), t);
            f.sample(group2(speed), t + 250);
        }
        return t;
    }

    public static void main(String[] args) {
        FuelEconomy f = new FuelEconomy();
        f.beginTrip();
        long t = drive(f, 0, 600_000, 90, 4.0, 2500);        // 10 min à 90 km/h = 15 km
        check(near(f.tripKm(), 15, 0.05), "15 km lus : " + f.tripKm());
        // Sans réglage : estimation Bosch. 4 ms × 2500 tr/min × 9,1e-6 L/(ms·tour) × 60 = 5,46 L/h → 6,07 L/100 à 90 km/h.
        check(!f.calibrated() && f.source().startsWith("estimation"), "estimation avant réglage");
        check(near(FuelEconomy.ESTIMATED_FACTOR, 9.1e-6, 1e-9), "facteur Bosch : " + FuelEconomy.ESTIMATED_FACTOR);
        check(near(f.tripAverage(), 6.07, 0.02), "moyenne estimée : " + f.tripAverage());

        // Réglage : l'ordinateur de bord affiche 8,0 L/100 sur ce trajet.
        check(!f.calibrateWithComputer(0.5, "05/12").ok, "faute de frappe refusée");
        FuelEconomy.Result r = f.calibrateWithComputer(8.0, "05/12");
        check(r.ok && f.calibrated(), r.message);
        check(near(f.tripAverage(), 8.0, 0.01), "moyenne = ordinateur de bord : " + f.tripAverage());
        check(near(f.litresPer100(t - 250), 8.0, 0.1), "instantané au même régime : " + f.litresPer100(t - 250));
        check(near(f.tripLitres(), 1.2, 0.01), "1,2 L pour 15 km");

        // Même vitesse, injection doublée : consommation doublée.
        t = drive(f, t, 20_000, 90, 8.0, 2500);
        check(near(f.litresPer100(t - 250), 16.0, 0.3), "injection ×2 → 16 L/100 : " + f.litresPer100(t - 250));

        // À l'arrêt au ralenti : litres par heure, pas de L/100.
        t = drive(f, t, 20_000, 0, 2.5, 750);
        check(Double.isNaN(f.litresPer100(t - 250)) && f.litresPerHour(t - 250) > 0, "arrêt : L/h seulement");

        // Lecture interrompue : rien n'est compté pendant le trou.
        double km = f.tripKm();
        f.sample(group2(90), t + 60_000);
        check(near(f.tripKm(), km, 1e-9), "trou de lecture ignoré");
        check(Double.isNaN(f.litresPerHour(t + 60_000)), "plus de valeur instantanée après un trou");

        // Plein : le premier lance le comptage, le suivant règle.
        FuelEconomy p = new FuelEconomy();
        check(p.fill(0, null, 1000, "01/12").ok && p.fillStartedWall() == 1000, "premier plein noté");
        p.beginTrip();
        t = drive(p, 0, 2_400_000, 90, 4.0, 2500);           // 60 km lus
        r = p.fill(6.0, 80.0, 2000, "05/12");                  // 6 L à la pompe, 80 km au compteur : 75 % lus
        check(r.ok && p.calibrated(), r.message);
        // 6 L × 75 % sur 60 km lus → 7,5 L/100.
        p.beginTrip();
        t = drive(p, 0, 600_000, 90, 4.0, 2500);
        check(near(p.tripAverage(), 7.5, 0.02), "moyenne après plein : " + p.tripAverage());
        check(p.fillKm() > 14 && p.fillStartedWall() == 2000, "comptage reparti du dernier plein");

        // Trop peu de km lus : pas de réglage, le comptage repart.
        FuelEconomy q = new FuelEconomy();
        q.fill(0, null, 1, "01/12");
        q.beginTrip(); drive(q, 0, 60_000, 60, 3.0, 2000);    // 1 km
        check(!q.fill(40, null, 2, "05/12").ok && !q.calibrated(), "1 km ne suffit pas");

        // Restauration après redémarrage.
        FuelEconomy s = new FuelEconomy();
        s.restore(f.factor(), f.source(), 0, 0, -1);
        check(s.calibrated() && s.source().startsWith("ordinateur de bord"), "réglage conservé");

        // Réglage sur la moyenne d'une appli OBD2 : 13,4 L/100 sur 15 km lus, le double de l'estimation à 6,07.
        FuelEconomy o = new FuelEconomy();
        o.beginTrip(); drive(o, 0, 600_000, 90, 4.0, 2500);
        FuelEconomy.Result obd = o.calibrateWithReference(13.4, "OBD2", "l’OBD2", "06/12");
        check(obd.ok && o.source().equals("OBD2 · 06/12") && obd.message.endsWith("que l’OBD2."), obd.message);
        check(near(o.tripAverage(), 13.4, 0.01) && near(o.factor() / FuelEconomy.ESTIMATED_FACTOR, 13.4 / 6.07, 0.01), "facteur OBD2 : " + o.factor());
        System.out.println("Consommation : réglage ordinateur de bord et OBD2, plein, instantané, arrêt et trous de lecture vérifiés (synthétique).");
    }
}
