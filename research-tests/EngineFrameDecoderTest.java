import com.cockpit406.diagnostic.EngineFrameDecoder;
import com.cockpit406.diagnostic.EngineMeasures;
import com.cockpit406.diagnostic.FuelEconomy;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Autres calculateurs moteur (0.12.61) : positions relevées dans les CAL PP2000, consommation de tous les Coupé lus
 * (2.2 HDi, 2.0 et 2.2 essence, V6 210 ch) sur des trames synthétiques. Jamais vérifié sur ces voitures.
 */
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

    /** Valeur d'une mesure nommée décodée par EngineMeasures (même table que le CAL), ou null. */
    private static Double named(int profile, byte[] data, String name) {
        for (EngineMeasures.Measure m : EngineMeasures.decode(profile, data)) if (m.name.equals(name)) return m.value;
        return null;
    }

    /** Les trois valeurs du calcul de conso sont celles des mesures nommées du CAL, sans temps d'injection. */
    private static Map<String, Double> petrolFrame(int profile, byte[] data, String what) {
        Map<String, Double> d = EngineFrameDecoder.decode(profile, data);
        Double rpm = named(profile, data, "REGIMEMOTEUR"), map = named(profile, data, "PRESSIONTUBULURE"), air = named(profile, data, "TEMPERATUREAIR");
        check(rpm != null && d.get("rpm") != null && near(d.get("rpm"), rpm, 1e-9), what + " régime : " + d + " / " + rpm);
        check(map != null && d.get("map_mbar") != null && near(d.get("map_mbar"), map, 1e-9), what + " pression : " + d + " / " + map);
        if (air != null) check(d.get("air_r_c") != null && near(d.get("air_r_c"), air, 1e-9), what + " air : " + d + " / " + air);
        check(!d.containsKey("injection_ms"), what + " : plus de temps d'injection");
        return d;
    }

    public static void main(String[] args) {
        // Profils : tous les moteurs du Coupé lus par PP406.
        for (int hdi : new int[]{16, 168, 186, 207, 468}) check(EngineFrameDecoder.engine(hdi) == EngineFrameDecoder.EDC15C2, hdi + " = EDC15C2");
        check(EngineFrameDecoder.engine(97) == EngineFrameDecoder.MM48P, "97 = 4.8P");
        check(EngineFrameDecoder.engine(216) == EngineFrameDecoder.MM4MP2 && EngineFrameDecoder.engine(184) == EngineFrameDecoder.ME746, "216 = 4MP2, 184 = ME7.4.6");
        check(EngineFrameDecoder.engine(216, "VF38CRFN812345678") == EngineFrameDecoder.MM4MP2_RFN, "4MP2 avec VIN RFN : 2.0");
        check(EngineFrameDecoder.engine(216, "VF38C3FZ812345678") == EngineFrameDecoder.MM4MP2, "4MP2 avec VIN 3FZ : 2.2");
        check(EngineFrameDecoder.vinEngineCode("VF38CXFZ812345678").equals("XFZ") && EngineFrameDecoder.vinEngineCode("court").isEmpty(), "code moteur du VIN");
        for (int none : new int[]{13, 12, 29, 49, 72, 205, 422}) check(!EngineFrameDecoder.supports(none), "pas de conso pour " + none);
        check(EngineFrameDecoder.engine("mm48p") == EngineFrameDecoder.MM48P && EngineFrameDecoder.engine("") == null, "clés");
        check(EngineFrameDecoder.profileNumber("read:207:10") == 207 && EngineFrameDecoder.profileNumber("motor") == -1
            && EngineFrameDecoder.profileNumber("read:x:10") == -1, "numéro de profil");
        check(EngineFrameDecoder.MM4MP2.airBased() && EngineFrameDecoder.ME746.airBased() && !EngineFrameDecoder.EDC15C2.airBased(), "essence par l'air, HDi par la dose");
        check(EngineFrameDecoder.EDC15C2.label.contains("HDi") && !EngineFrameDecoder.MM48P.source.contains("85 %"), "libellés");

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

        // Essence : régime, pression et température d'air pris dans les mesures nommées du CAL ; vitesse en C4 octet 20.
        Map<String, Double> k4 = petrolFrame(216, frame(0xc4, 25, 2, 25, 11, 60, 14, 35, 20, 108), "216 C4");
        check(k4.get("speed_kmh") == 110, "216 : vitesse brut + 2 km/h : " + k4);
        check(EngineFrameDecoder.decode(216, frame(0xc4, 25, 2, 25, 14, 35)).get("speed_kmh") == 0, "216 à l'arrêt : 0 km/h, pas 2");
        check(EngineFrameDecoder.decode(216, frame(0xb0, 25, 2, 25)).isEmpty(), "216 B0 (état calculateur) : rien");
        Map<String, Double> e4 = petrolFrame(184, frame(0xc4, 25, 2, 25, 11, 60, 14, 35, 20, 80), "184 C4");
        check(e4.get("speed_kmh") == 100, "184 : vitesse brut × 1,25 : " + e4);
        Map<String, Double> m0 = petrolFrame(97, frame(0xc0, 22, 2, 25, 13, 60, 15, 22), "97 C0");
        check(!m0.containsKey("speed_kmh"), "97 C0 : pas de vitesse");
        Map<String, Double> m4 = EngineFrameDecoder.decode(97, frame(0xc4, 25, 2, 78, 20, 110));
        check(m4.get("rpm") == 78 * 32 && m4.get("speed_kmh") == 110, "97 C4 : régime ×32 et vitesse : " + m4);
        // Réponse négative ou trop courte : refusée ; profil non pris en charge : vide.
        boolean refused = false;
        try { EngineFrameDecoder.decode(207, new byte[]{0x7f, 0x21, 0x12}); } catch (IllegalArgumentException e) { refused = true; }
        check(refused, "réponse négative refusée");
        check(EngineFrameDecoder.decode(13, new byte[]{0x7f}).isEmpty(), "profil non pris en charge : vide");

        // Facteur gazole : 2 injections par tour, 0,835 kg/L.
        check(near(EngineFrameDecoder.DIESEL_FACTOR, 2.3952e-6, 1e-9), "facteur gazole : " + EngineFrameDecoder.DIESEL_FACTOR);

        // 2.2 HDi 168 : un tour de lecture toutes les 3 s, C7 puis C8 1,5 s plus tard. 14,9 mg à 2000 tr/min, 100 km/h.
        EngineFrameDecoder.Engine hdi = EngineFrameDecoder.EDC15C2;
        FuelEconomy f = new FuelEconomy();
        f.configure(hdi.estimatedFactor, hdi.source, hdi.maxGapMs);
        f.beginTrip();
        Map<String, Double> dose = EngineFrameDecoder.decode(168, frame(0xc8, 12, 5, 38));
        double mg = dose.get("fuel_mg_stroke");
        f.sample(dose, 0);
        check(!f.live(0), "dose sans régime lu : pas comptée");
        long t = 1000;
        for (; t < 601_000; t += 3000) {
            Map<String, Double> head = new HashMap<>(); head.put("rpm", 2000.0); head.put("speed_kmh", 100.0);
            f.sample(head, t);
            f.sample(dose, t + 1500);
        }
        double hdiPerHour = mg * 2000 * EngineFrameDecoder.DIESEL_FACTOR * 60;
        check(f.live(t - 1500) && near(f.litresPerHour(t - 1500), hdiPerHour, 0.01), "L/h HDi : " + f.litresPerHour(t - 1500) + " attendu " + hdiPerHour);
        check(near(f.tripKm(), 600_000 / 3_600_000.0 * 100, 0.1), "km lus : " + f.tripKm());
        check(near(f.tripAverage(), hdiPerHour, 0.05), "moyenne HDi à 100 km/h : " + f.tripAverage());
        check(f.source().contains("EDC15C2") && !f.calibrated() && !f.airBased(), "source HDi");
        check(!f.live(t - 1500 + 8001) && Double.isNaN(f.litresPerHour(t - 1500 + 8001)), "lecture arrêtée");

        // 2.2 EW12J4 (4MP2) : air calculé avec la cylindrée 2 230 cm³ et le remplissage au régime, trames lues toutes les 2 s.
        EngineFrameDecoder.Engine ew12 = EngineFrameDecoder.MM4MP2;
        FuelEconomy p = new FuelEconomy();
        p.configureAir(ew12.displacementM3, ew12.source, ew12.maxGapMs);
        p.beginTrip();
        check(p.airBased() && !p.loadBased(), "2.2 : calcul par l'air");
        for (long s = 0; s <= 60_000; s += 2000) p.sample(k4, s);
        double rpm = k4.get("rpm"), map = k4.get("map_mbar"), air = k4.get("air_r_c");
        double ve = FuelEconomy.volumetricEfficiency(rpm);
        double airKgPerHour = rpm / 120.0 * ve * 2.230e-3 * (map * 100) / (287.05 * (air + 273.15)) * 3600;
        double ew12PerHour = airKgPerHour / 14.7 / 0.745;
        check(near(p.litresPerHour(60_000), ew12PerHour, 0.01), "2.2 : " + p.litresPerHour(60_000) + " attendu " + ew12PerHour);
        // Trame avec la pression sans la température (4MP2 C0) : la dernière température lue sert.
        Map<String, Double> noAir = new HashMap<>(k4); noAir.remove("air_r_c");
        double before = p.tripLitres();
        p.sample(noAir, 62_000);
        check(p.tripLitres() > before, "pression sans température : dernière température reprise");
        double carried = p.tripLitres();
        p.sample(noAir, 62_000 + ew12.maxGapMs + 3000);
        check(p.tripLitres() == carried && !p.live(62_000 + ew12.maxGapMs + 3000), "température trop ancienne : pas de calcul inventé");

        System.out.println("EngineFrameDecoderTest OK · 2.2 HDi " + String.format(Locale.FRANCE, "%.2f", hdiPerHour)
            + " L/h à 2 000 tr/min · 2.2 essence " + String.format(Locale.FRANCE, "%.2f L/h à %.0f tr/min, %.0f mbar, %.0f °C", ew12PerHour, rpm, map, air));
    }
}
