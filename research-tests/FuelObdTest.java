import com.cockpit406.diagnostic.FuelEconomy;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * V6 MP7.0 (0.12.61) : consommation calculée sur la « charge » du calculateur (air qu'il fait entrer, en ms), deux
 * injections par cycle, injecteurs 182 cm³/min ; autonomie depuis le plein. Trames synthétiques.
 */
public final class FuelObdTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static Map<String, Double> frame(double rpm, double load, Double speed) {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("rpm", rpm); m.put("load_ms", load); m.put("injection_ms", load * 0.6); m.put("map_mbar", 450.0); m.put("air_r_c", 10.0);
        if (speed != null) m.put("speed_kmh", speed);
        return m;
    }

    /** Écrit à part : 6 injecteurs × 1 injection par tour × charge (ms) × 182 cm³/min, en L/h. */
    private static double expectedLitresPerHour(double rpm, double loadMs) {
        double ccPerMs = 182.0 / 60000.0;
        double injectionsPerHour = rpm * 60 * 6;
        return injectionsPerHour * loadMs * ccPerMs / 1000.0;
    }

    public static void main(String[] args) {
        // Courbe de remplissage mesurée sur le V6 : bornée aux extrémités, interpolée entre les points.
        check(FuelEconomy.volumetricEfficiency(0) == 0.55 && FuelEconomy.volumetricEfficiency(800) == 0.55, "remplissage au ralenti");
        check(Math.abs(FuelEconomy.volumetricEfficiency(2000) - 0.70) < 1e-12, "remplissage à 2 000 tr/min");
        check(FuelEconomy.volumetricEfficiency(7000) == 0.95 && Double.isNaN(FuelEconomy.volumetricEfficiency(Double.NaN)) == false, "haut régime");
        check(Math.abs(FuelEconomy.LOAD_FACTOR - 2 * FuelEconomy.ESTIMATED_FACTOR) < 1e-15, "charge : deux fois l'ancienne estimation (2 injections par cycle)");

        // Ralenti chaud : 802 tr/min, charge 1,8 ms.
        FuelEconomy f = new FuelEconomy();
        f.configureLoad();
        check(f.airBased() && f.loadBased() && !f.calibrated() && f.source().contains("MP7.0"), "charge du calculateur, sans réglage");
        f.beginTrip();
        long t = 0;
        for (int i = 0; i < 30; i++, t += 350) f.sample(frame(802, 1.8, 0.0), t);
        double idle = f.litresPerHour(t - 350);
        check(Math.abs(idle - expectedLitresPerHour(802, 1.8)) < 0.01, "ralenti : " + idle + " attendu " + expectedLitresPerHour(802, 1.8));
        check(Double.isNaN(f.litresPer100(t - 350)), "arrêté : L/h, pas de L/100");

        // Le temps d'injection et la pression sont ignorés : une trame sans charge ne compte pas.
        double before = f.tripLitres();
        Map<String, Double> noLoad = new LinkedHashMap<>();
        noLoad.put("rpm", 3000.0); noLoad.put("injection_ms", 9.0); noLoad.put("map_mbar", 900.0); noLoad.put("air_r_c", 20.0);
        f.sample(noLoad, t); t += 350;
        check(Math.abs(f.tripLitres() - before) < 1e-12, "sans charge : rien compté");

        // 90 km/h stabilisé, 2 500 tr/min, charge 3,0 ms, 2 minutes.
        FuelEconomy c = new FuelEconomy();
        c.configureLoad(); c.beginTrip(); c.startFill(1_000L);
        check(c.remainingLitres() == FuelEconomy.TANK_LITRES && Double.isNaN(c.rangeKm()), "plein noté : 70 L, autonomie en attente");
        long u = 0;
        for (int i = 0; i < 343; i++, u += 350) c.sample(frame(2500, 3.0, 90.0), u);
        double perHour = expectedLitresPerHour(2500, 3.0), per100 = c.litresPer100(u - 350);
        check(Math.abs(per100 - perHour / 90 * 100) < 0.05, "90 km/h : " + per100 + " attendu " + perHour / 90 * 100);
        check(c.tripKm() > 2.9 && Math.abs(c.tripAverage() - per100) < 0.1, "moyenne " + c.tripAverage() + " sur " + c.tripKm() + " km");
        double remaining = c.remainingLitres(), range = c.rangeKm();
        check(Math.abs(remaining - (70 - c.tripLitres())) < 1e-9, "litres restants " + remaining);
        check(Math.abs(range - remaining / c.tripAverage() * 100) < 0.5 && range > 600 && range < 900, "autonomie " + range);

        // Autres moteurs : configure() revient à la dose lue (HDi), configureAir() au calcul par l'air.
        c.configure(FuelEconomy.ESTIMATED_FACTOR, FuelEconomy.ESTIMATE_SOURCE, FuelEconomy.MAX_GAP_MS);
        check(!c.airBased() && !c.loadBased(), "dose");
        c.configureAir(2.230e-3, "essai", 8000);
        check(c.airBased() && !c.loadBased(), "air");
        System.out.println(String.format(Locale.FRANCE,
            "FuelObdTest OK · ralenti %.2f L/h · 90 km/h %.1f L/100 · autonomie %.0f km (%.1f L restants)", idle, per100, range, remaining));
    }
}
