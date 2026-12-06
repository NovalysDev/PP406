import com.cockpit406.diagnostic.FuelEconomy;

import java.util.LinkedHashMap;
import java.util.Map;

/** V6 MP7.0 : consommation calculée comme une appli OBD (pression, température d'air, régime), autonomie depuis le plein. */
public final class FuelObdTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static Map<String, Double> frame(double rpm, double map, double air, Double speed, Double injection) {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put("rpm", rpm); m.put("map_mbar", map); m.put("air_r_c", air);
        if (speed != null) m.put("speed_kmh", speed);
        if (injection != null) m.put("injection_ms", injection);
        return m;
    }

    /** Formule écrite à part : kg d'air/h = tr/min / 120 × 0,85 × 2,946 L × P / (R·T) × 3 600, ÷ 14,7, ÷ 0,745. */
    private static double expectedLitresPerHour(double rpm, double mbar, double airC) {
        double kgAirPerHour = rpm / 120.0 * 0.85 * 2.946e-3 * (mbar * 100) / (287.05 * (airC + 273.15)) * 3600;
        return kgAirPerHour / 14.7 / 0.745;
    }

    public static void main(String[] args) {
        // Ralenti du 06/12 au matin (802 tr/min, 452 mbar, air 2 °C) : 3,14 L/h, comme une appli OBD sans débitmètre.
        FuelEconomy f = new FuelEconomy();
        f.configureAir();
        check(f.airBased() && !f.calibrated(), "calcul OBD sans réglage");
        f.beginTrip();
        long t = 0;
        for (int i = 0; i < 30; i++, t += 350) f.sample(frame(802, 452, 2, 0.0, 3.8), t);
        double idle = f.litresPerHour(t - 350);
        check(Math.abs(idle - expectedLitresPerHour(802, 452, 2)) < 0.01 && Math.abs(idle - 3.14) < 0.02, "ralenti : " + idle);
        check(Double.isNaN(f.litresPer100(t - 350)), "arrêté : L/h, pas de L/100");

        // Le temps d'injection est ignoré : une trame sans pression ni température ne compte pas.
        double before = f.tripLitres();
        Map<String, Double> injectionOnly = new LinkedHashMap<>();
        injectionOnly.put("rpm", 3000.0); injectionOnly.put("injection_ms", 9.0);
        f.sample(injectionOnly, t); t += 350;
        check(Math.abs(f.tripLitres() - before) < 1e-12, "temps d'injection ignoré");

        // 90 km/h stabilisé, 2 500 tr/min, 600 mbar, air 20 °C, 2 minutes.
        FuelEconomy c = new FuelEconomy();
        c.configureAir(); c.beginTrip(); c.startFill(1_000L);
        check(c.remainingLitres() == FuelEconomy.TANK_LITRES && Double.isNaN(c.rangeKm()), "plein noté : 70 L, autonomie en attente");
        long u = 0;
        for (int i = 0; i < 343; i++, u += 350) c.sample(frame(2500, 600, 20, 90.0, null), u);
        double perHour = expectedLitresPerHour(2500, 600, 20), per100 = c.litresPer100(u - 350);
        check(Math.abs(per100 - perHour / 90 * 100) < 0.05, "90 km/h : " + per100 + " attendu " + perHour / 90 * 100);
        check(c.tripKm() > 2.9 && Math.abs(c.tripAverage() - per100) < 0.1, "moyenne " + c.tripAverage() + " sur " + c.tripKm() + " km");
        double remaining = c.remainingLitres(), range = c.rangeKm();
        check(Math.abs(remaining - (70 - c.tripLitres())) < 1e-9, "litres restants " + remaining);
        check(Math.abs(range - remaining / c.tripAverage() * 100) < 0.5 && range > 400 && range < 600, "autonomie " + range);

        // Autres moteurs : configure() revient au temps d'injection.
        c.configure(FuelEconomy.ESTIMATED_FACTOR, FuelEconomy.ESTIMATE_SOURCE, FuelEconomy.MAX_GAP_MS);
        check(!c.airBased(), "autre moteur : dose");
        System.out.println(String.format(java.util.Locale.FRANCE,
            "FuelObdTest OK · ralenti %.2f L/h · 90 km/h %.1f L/100 · autonomie %.0f km (%.1f L restants)", idle, per100, range, remaining));
    }
}
