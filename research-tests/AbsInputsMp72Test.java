import com.cockpit406.diagnostic.ExtendedValues;
import com.cockpit406.diagnostic.Mp72Decoder;

import java.io.IOException;
import java.util.Map;

/** ABS 5 / 5.3 : vitesses de roue et entrées (pédale, relais) ; MP7.2 de la 306 : tension sonde de la trame C2. */
public final class AbsInputsMp72Test {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    private static boolean rejects(String module, String group, byte[] data) {
        try { ExtendedValues.decode(module, group, data); return false; } catch (IOException e) { return true; }
    }

    public static void main(String[] args) throws IOException {
        // ABS 5.3 (CAL107 TRAME025800) : LECTURE_ENTREE 11 02, octet 2 = pédale, octet 5 = relais électrovannes.
        String on = ExtendedValues.decode("abs53", "group2", bytes(0x11, 0x02, 0x01, 0x00, 0x00, 0x01));
        check(on.contains("État pédale de frein : appuyée") && on.contains("Relais électrovannes : 12 V"), "ABS 5.3 actif : " + on);
        String off = ExtendedValues.decode("abs53", "group2", bytes(0x11, 0x02, 0x00, 0xff, 0xff, 0x00, 0x7f));
        check(off.contains("État pédale de frein : repos") && off.contains("Relais électrovannes : non alimenté"), "ABS 5.3 repos : " + off);
        check(ExtendedValues.decode("abs53", "group2", bytes(0x11, 0x02, 0x80, 0, 0, 0)).contains("appuyée"), "tout octet non nul");
        // ABS 5 (CAL4 _PEDALEFREIN58 / _ETATRELAIS149) : mêmes octets, pas de libellé PP2000 emprunté.
        String abs5 = ExtendedValues.decode("abs5", "group2", bytes(0x11, 0x02, 0x00, 0x00, 0x00, 0x04));
        check(abs5.contains("Pédale de frein : 0") && abs5.contains("État relais : 1") && !abs5.contains("électrovannes"), "ABS 5 : " + abs5);
        check(rejects("abs53", "group2", bytes(0x11, 0x02, 0x01, 0x00, 0x00)), "trop courte");
        check(rejects("abs53", "group2", bytes(0x11, 0x01, 0x01, 0x00, 0x00, 0x01)), "autre groupe");
        check(rejects("abs5", "group2", bytes(0x7f, 0x02, 0x01, 0x00, 0x00, 0x01)), "autre en-tête");

        // Vitesses de roue inchangées : ABS 5 (CAL4 51..54, octet haut testé puis −28, ÷16), ABS 5.3 (CAL107, seuil 21).
        byte[] wheels = bytes(0x11, 0x01, 0x40, 0x01, 0x2c, 0x01, 0x10, 0x00, 0x2c, 0x01);
        String w5 = ExtendedValues.decode("abs5", "group1", wheels);
        check(w5.contains("Avant gauche : 17,00 km/h") && w5.contains("Arrière droite : 0,00 km/h") && w5.contains("Arrière gauche : 18,25 km/h"), "vitesses ABS 5 : " + w5);
        String w53 = ExtendedValues.decode("abs53", "group1", wheels);
        check(w53.contains("Avant gauche : 18,75 km/h") && w53.contains("Arrière gauche : 20,00 km/h"), "vitesses ABS 5.3 : " + w53);

        // MP7.2 CAL13 _TENSIONSONDE : trame C2, octet 7 × 4,902 mV.
        Map<String, Double> c2 = Mp72Decoder.decode(bytes(0x61, 0xc2, 0, 0, 0, 0, 0, 102));
        check(c2.size() == 1 && Math.abs(c2.get("oxygen_mv") - 500.004) < 0.001, "sonde MP7.2 : " + c2);
        boolean listed = false;
        for (String[] s : Mp72Decoder.SIGNALS) listed |= s[0].equals("oxygen_mv") && s[1].equals("Tension sonde") && s[2].equals("mV");
        check(listed, "carte tension sonde");
        try { Mp72Decoder.decode(bytes(0x61, 0xc2, 0, 0, 0, 0, 0)); check(false, "C2 courte acceptée"); } catch (IllegalArgumentException expected) { }
        try { Mp72Decoder.decode(bytes(0x61, 0xc1, 0, 0, 0, 0, 0, 0)); check(false, "C1 acceptée"); } catch (IllegalArgumentException expected) { }
        Map<String, Double> c0 = Mp72Decoder.decode(bytes(0x61, 0xc0, 20, 200, 0, 0, 0, 0, 0, 0, 0, 0, 0, 160, 0, 100, 200, 30));
        check(c0.get("rpm") == 800 && Math.abs(c0.get("coolant_r_c") - 72) < 1e-9 && Math.abs(c0.get("map_mbar") - 886) < 1e-9, "C0 inchangée : " + c0);
        System.out.println("AbsInputsMp72Test OK · pédale et relais ABS 5/5.3, vitesses de roue, tension sonde MP7.2");
    }
}
