import com.cockpit406.diagnostic.ClimateDecoder;
import com.cockpit406.diagnostic.VciUsbProtocol;
import java.util.Map;

/** Température extérieure (clim Valeo, groupe 1) : deux vraies trames de la 406 du propriétaire (0.12.62). */
public final class ClimateDecoderTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }
    private static boolean near(Double value, double expected) { return value != null && Math.abs(value - expected) < 1e-9; }

    public static void main(String[] args) {
        // 05/12/2026, 16 h 08 : 2,1 °C dehors.
        Map<String, Double> mild = ClimateDecoder.decode(VciUsbProtocol.unhex("1101320015002400710001000000892c0101010401000100"));
        check(near(mild.get("outside_c"), 2.1), "05/12 : " + mild.get("outside_c"));
        // 07/12/2026, 8 h 04, matin de gel (air d'admission à 0 °C) : 0xFFF1 = -1,5 °C, pas 6552,1.
        Map<String, Double> frost = ClimateDecoder.decode(VciUsbProtocol.unhex("11011c00f1ff05003e00000002008b2c0103010301000100"));
        check(near(frost.get("outside_c"), -1.5), "07/12 : " + frost.get("outside_c"));
        check(near(frost.get("evaporator_c"), 0.5) && near(frost.get("climate_coolant_c"), 6.2), "07/12 autres températures : " + frost);
        check(near(frost.get("climate_speed_kmh"), 2.0) && near(frost.get("climate_battery_v"), 13.9), "vitesse et tension inchangées : " + frost);
        System.out.println("ClimateDecoderTest OK : " + mild.get("outside_c") + " °C et " + frost.get("outside_c") + " °C");
    }
}
