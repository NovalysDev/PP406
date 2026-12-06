import com.cockpit406.diagnostic.EngineFrameDecoder;
import com.cockpit406.diagnostic.FuelEconomy;
import java.util.Map;

/** Autres calculateurs moteur : positions relevées dans les CAL PP2000, puis consommation sur un trajet synthétique. */
public final class EngineFrameDecoderTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }
    private static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    /** Réponse 0x61, identifiant de trame, puis length octets de données à zéro sauf ceux donnés (index de la réponse, valeur). */
    private static byte[] frame(int id, int length, int... pairs) {
        byte[] b = new byte[length];
        b[0] = 0x61; b[1] = (byte) id;
        for (int i = 0; i < pairs.length; i += 2) b[pairs[i]] = (byte) pairs[i + 1];
        return b;
    }

    public static void main(String[] args) {
        // Profils pris en charge.
        check(EngineFrameDecoder.engine(168) == EngineFrameDecoder.EDC15C2, "168 = EDC15C2");
        check(EngineFrameDecoder.engine(207) == EngineFrameDecoder.EDC15C2 && EngineFrameDecoder.engine(468) == EngineFrameDecoder.EDC15C2, "207 et 468 = EDC15C2");
        check(EngineFrameDecoder.engine(97) == EngineFrameDecoder.MM48P, "97 = MM48P");
        for (int none : new int[]{13, 12, 29, 49, 72, 205, 422}) check(!EngineFrameDecoder.supports(none), "pas de conso pour " + none);
        check(EngineFrameDecoder.engine("mm48p") == EngineFrameDecoder.MM48P && EngineFrameDecoder.engine("") == null, "clés");
        check(EngineFrameDecoder.profileNumber("read:207:10") == 207 && EngineFrameDecoder.profileNumber("motor") == -1
            && EngineFrameDecoder.profileNumber("read:x:10") == -1, "numéro de profil");

        // EDC15C2 207/468 : C4 régime (octet 2) et vitesse (octet 20), C8 régime et quantité injectée (octet 5).
        Map<String, Double> c4 = EngineFrameDecoder.decode(207, frame(0xc4, 24, 2, 62, 20, 90));
        check(near(c4.get("rpm"), 62 * 32.12549, 1e-6) && c4.get("speed_kmh") == 90 && !c4.containsKey("fuel_mg_stroke"), "207 C4 : " + c4);
        Map<String, Double> c8 = EngineFrameDecoder.decode(468, frame(0xc8, 12, 2, 62, 5, 38));
        check(near(c8.get("fuel_mg_stroke"), 38 * 0.39216, 1e-9) && c8.containsKey("rpm"), "468 C8 : " + c8);
        check(EngineFrameDecoder.decode(207, frame(0xc0, 24, 2, 62)).isEmpty(), "207 C0 : rien d'utile");

        // EDC15C2 168 : C7 régime (octet 2) et vitesse (octet 11), C8 quantité injectée seule.
        Map<String, Double> c7 = EngineFrameDecoder.decode(168, frame(0xc7, 16, 2, 62, 11, 100));
        check(c7.get("speed_kmh") == 100 && c7.containsKey("rpm"), "168 C7 : " + c7);
        Map<String, Double> c8b = EngineFrameDecoder.decode(168, frame(0xc8, 12, 5, 38));
        check(c8b.containsKey("fuel_mg_stroke") && !c8b.containsKey("rpm"), "168 C8 : dose sans régime");

        // MM48P : C0 régime ×32 et temps d'injection octet 6 ×0,39 ; C4 temps d'injection octet 7, vitesse octet 20.
        Map<String, Double> m0 = EngineFrameDecoder.decode(97, frame(0xc0, 22, 2, 25, 6, 8));
        check(m0.get("rpm") == 800 && near(m0.get("injection_ms"), 3.12, 1e-9) && !m0.containsKey("speed_kmh"), "97 C0 : " + m0);
        Map<String, Double> m4 = EngineFrameDecoder.decode(97, frame(0xc4, 25, 2, 78, 7, 20, 20, 110));
        check(m4.get("rpm") == 78 * 32 && near(m4.get("injection_ms"), 7.8, 1e-9) && m4.get("speed_kmh") == 110, "97 C4 : " + m4);
        check(EngineFrameDecoder.decode(97, frame(0xc4, 10, 2, 78, 7, 20)).get("speed_kmh") == null, "97 C4 courte : sans vitesse");

        // MM4MP2 (2.2i 3FZ, CAL216) : mêmes octets que le 4.8P, vitesse = brut + 2 km/h (enregistrement 0x46), 0 reste 0.
        check(EngineFrameDecoder.engine(216) == EngineFrameDecoder.MM4MP2 && EngineFrameDecoder.engine("mm4mp2") == EngineFrameDecoder.MM4MP2, "216 = MM4MP2");
        check(!EngineFrameDecoder.supports(184), "184 ME7.4.6 : pas d'estimation (pas de 3,41 ms)");
        Map<String, Double> k0 = EngineFrameDecoder.decode(216, frame(0xc0, 22, 2, 25, 6, 8));
        check(k0.get("rpm") == 800 && near(k0.get("injection_ms"), 3.12, 1e-9) && !k0.containsKey("speed_kmh"), "216 C0 : " + k0);
        Map<String, Double> k4 = EngineFrameDecoder.decode(216, frame(0xc4, 25, 2, 78, 7, 20, 20, 108));
        check(k4.get("rpm") == 78 * 32 && near(k4.get("injection_ms"), 7.8, 1e-9) && k4.get("speed_kmh") == 110, "216 C4 : " + k4);
        check(EngineFrameDecoder.decode(216, frame(0xc4, 25, 2, 25, 7, 8)).get("speed_kmh") == 0, "216 à l'arrêt : 0 km/h, pas 2");
        check(EngineFrameDecoder.decode(216, frame(0xb0, 25, 2, 25)).isEmpty(), "216 B0 (état calculateur) : rien");
        check(near(EngineFrameDecoder.EW12J4_FACTOR, 205 * 2 / 1000.0 / 60000.0, 1e-15), "facteur EW12J4 : " + EngineFrameDecoder.EW12J4_FACTOR);

        // Réponse négative ou trop courte : refusée.
        boolean refused = false;
        try { EngineFrameDecoder.decode(207, new byte[]{0x7f, 0x21, 0x12}); } catch (IllegalArgumentException e) { refused = true; }
        check(refused, "réponse négative refusée");
        check(EngineFrameDecoder.decode(13, new byte[]{0x7f}).isEmpty(), "profil non pris en charge : vide");

        // Facteurs : gazole 2 injections/tour à 0,835 kg/L ; EW10J4 201 cm³/min, 2 injections/tour.
        check(near(EngineFrameDecoder.DIESEL_FACTOR, 2.3952e-6, 1e-9), "facteur gazole : " + EngineFrameDecoder.DIESEL_FACTOR);
        check(near(EngineFrameDecoder.EW10J4_FACTOR, 6.7e-6, 1e-12), "facteur EW10J4 : " + EngineFrameDecoder.EW10J4_FACTOR);

        // HDi 168 : un tour de lecture toutes les 3 s, C7 puis C8 1,5 s plus tard. 15 mg à 2000 tr/min, 100 km/h.
        EngineFrameDecoder.Engine hdi = EngineFrameDecoder.EDC15C2;
        FuelEconomy f = new FuelEconomy();
        f.configure(hdi.estimatedFactor, hdi.source, hdi.maxGapMs);
        f.beginTrip();
        Map<String, Double> dose = EngineFrameDecoder.decode(168, frame(0xc8, 12, 5, 38)); // 14,902 mg
        double mg = dose.get("fuel_mg_stroke");
        f.sample(dose, 0);
        check(!f.live(0), "dose sans régime lu : pas comptée");
        long t = 1000;
        for (; t < 601_000; t += 3000) {
            Map<String, Double> head = new java.util.HashMap<>(); head.put("rpm", 2000.0); head.put("speed_kmh", 100.0);
            f.sample(head, t);
            f.sample(dose, t + 1500);
        }
        double expectedPerHour = mg * 2000 * EngineFrameDecoder.DIESEL_FACTOR * 60;
        check(f.live(t - 1500) && near(f.litresPerHour(t - 1500), expectedPerHour, 0.01), "L/h HDi : " + f.litresPerHour(t - 1500) + " attendu " + expectedPerHour);
        check(near(f.tripKm(), 600_000 / 3_600_000.0 * 100, 0.1), "km lus : " + f.tripKm());
        check(near(f.tripAverage(), expectedPerHour, 0.05), "moyenne HDi à 100 km/h : " + f.tripAverage());
        check(f.source().contains("EDC15C2") && !f.calibrated(), "source estimation HDi");
        // Plus de 8 s sans dose : plus en direct.
        check(!f.live(t - 1500 + 8001) && Double.isNaN(f.litresPerHour(t - 1500 + 8001)), "lecture arrêtée");

        // EW10J4 au ralenti : 3,12 ms à 800 tr/min ≈ 1,0 L/h.
        FuelEconomy p = new FuelEconomy();
        p.configure(EngineFrameDecoder.MM48P.estimatedFactor, EngineFrameDecoder.MM48P.source, EngineFrameDecoder.MM48P.maxGapMs);
        p.beginTrip();
        for (long s = 0; s <= 60_000; s += 2000) p.sample(m0, s);
        check(near(p.litresPerHour(60_000), 3.12 * 800 * 6.7e-6 * 60, 0.001), "ralenti EW10J4 : " + p.litresPerHour(60_000));

        // Le V6 garde son estimation d'origine.
        FuelEconomy v6 = new FuelEconomy();
        check(v6.factorInUse() == FuelEconomy.ESTIMATED_FACTOR && v6.source().equals(FuelEconomy.ESTIMATE_SOURCE), "V6 inchangé");
        System.out.println("EngineFrameDecoderTest OK · HDi " + String.format(java.util.Locale.FRANCE, "%.2f", expectedPerHour)
            + " L/h · EW10J4 ralenti " + String.format(java.util.Locale.FRANCE, "%.2f", p.litresPerHour(60_000)) + " L/h");
    }
}
