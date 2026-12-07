import com.cockpit406.diagnostic.EngineCodeOrder;
import com.cockpit406.diagnostic.EngineReadSession;
import com.cockpit406.diagnostic.VciUsbProtocol;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lecteurs read:216:10 (Magneti Marelli 4MP2, 2.2i 3FZ) et read:184:10 (Bosch ME7.4.6, V6 ES9J4S XFX) :
 * session complète contre une Lexia simulée (aucun matériel), avec les vrais fichiers coupleur/programme PP2000,
 * puis ordre d'essai des lecteurs moteur d'après le VIN.
 * Usage : java LecteursMoteurKwpTest <dossier assets>
 */
public final class LecteursMoteurKwpTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static String sha(byte[] b) throws Exception { return VciUsbProtocol.hex(MessageDigest.getInstance("SHA-256").digest(b)); }

    /** Lexia simulée : enveloppe USB de PP406 ; réponses calculateur dans le répertoire KWP (1 réponse, adresse, longueur, décalage 5). */
    static final class Lexia {
        final int address; final boolean slow; final List<String> sent = new ArrayList<>(); final int programRows;
        Lexia(int address, boolean slow, int programRows) { this.address = address; this.slow = slow; this.programRows = programRows; }
        byte[] exchange(byte[] req) {
            int family = req[0] & 255, op = req[1] & 255, n = (req[2] & 255) | ((req[3] & 255) << 8);
            byte[] data = Arrays.copyOfRange(req, 20, 20 + n);
            int status = 1; byte[] out;
            if (family == 0) {
                switch (op) {
                    case 7: case 5: status = 3; out = new byte[0]; break;
                    case 18: status = 3; out = ("NOVALYS APP   \0PP406    \0V5.0.0\0@ACTIA\0" + "03.01.14\0").getBytes(StandardCharsets.US_ASCII); break;
                    case 4: out = new byte[]{(byte) programRows}; break;
                    default: out = new byte[]{0};
                }
            } else {
                sent.add(String.format("%02x%02x:%s", family, op, VciUsbProtocol.hex(data)));
                byte[] ecu;
                if (op == 1) ecu = slow ? new byte[]{(byte) 0x8f, (byte) 0xe9} : new byte[]{(byte) 0xc1, (byte) 0xef, (byte) 0x8f};
                else if (op == 2) ecu = new byte[]{(byte) 0xc2};
                else if (sent.get(sent.size() - 1).matches("....:(80)?") && sent.size() <= 3) ecu = new byte[]{0x61, (byte) 0x80, 0x01, 0x02, 0x03, 0x04, 0x05};
                else if (data.length == 2 && (data[0] & 255) == 0xff) ecu = new byte[]{0x57, 0x00};
                else {
                    ecu = new byte[26]; ecu[0] = 0x61; ecu[1] = data[0];
                    ecu[2] = 25;      // régime brut
                    ecu[6] = 8;       // temps d'injection en C0 (4MP2 : octet 6)
                    ecu[7] = 9;       // temps d'injection en C4 (4MP2 : octet 7)
                    ecu[11] = 60;     // température d'air en C4 (4MP2 et ME7.4.6 : octet 11)
                    ecu[14] = 35;     // pression d'admission en C4 (4MP2 et ME7.4.6 : octet 14)
                    ecu[20] = 48;     // vitesse en C4 (octet 20)
                }
                out = new byte[5 + ecu.length];
                out[0] = 1; out[1] = (byte) address; out[2] = (byte) ecu.length; out[3] = 0; out[4] = 5;
                System.arraycopy(ecu, 0, out, 5, ecu.length);
            }
            byte[] res = new byte[20 + out.length];
            res[10] = req[0]; res[11] = req[1]; res[12] = (byte) out.length; res[13] = (byte) (out.length >>> 8);
            res[14] = (byte) status; res[15] = (byte) 170;
            System.arraycopy(out, 0, res, 20, out.length);
            return res;
        }
    }

    static List<String> run(String dir, int id, String title, String[][] commands, int address, boolean slow, Map<String, Double> measured) throws Exception {
        byte[] coupler = Files.readAllBytes(Paths.get(dir, "reader-" + id + "-10-coupler.bin"));
        byte[] program = Files.readAllBytes(Paths.get(dir, "reader-" + id + "-10-program.bin"));
        EngineReadSession.Profile p = new EngineReadSession.Profile(id, title, true, 0, sha(coupler), sha(program)).faultPrefix(0x57);
        for (String[] c : commands) p.read(c[0], Integer.parseInt(c[1]), Integer.parseInt(c[2]), c[3]);
        Lexia lexia = new Lexia(address, slow, program.length / 45);
        final String[] identity = {null};
        EngineReadSession s = new EngineReadSession(p, coupler, program, lexia::exchange, new EngineReadSession.Listener() {
            public void record(String name, byte[] request, byte[] response) {}
            public void state(String message) {}
            public void identity(String raw) { identity[0] = raw; }
            public void values(String message) {}
            public void faults(String message) { check(message.startsWith("Aucun défaut retourné") && message.endsWith("Réponse brute : 5700"), "défauts : " + message); }
            public void measurements(int profileId, Map<String, Double> values) { measured.putAll(values); }
        }, millis -> {});
        s.run(1);
        check("618001020304 05".replace(" ", "").equals(identity[0]), "identification : " + identity[0]);
        check(s.mayTryAnotherProfile(), "session fermée proprement");
        return lexia.sent;
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        // 216 : 4MP2, initialisation 5 bauds écrite en ligne « T » dans P_INJ5B ; trames par LEC_TRM (21 Cx 80 01).
        String[][] mm4mp2 = {
            {"init", "141", "1", ""}, {"identify", "141", "4", ""}, {"faults", "141", "12", "ff00"},
            {"group1", "141", "7", "c08001"}, {"group2", "141", "7", "c18001"}, {"group3", "141", "7", "c28001"},
            {"group4", "141", "7", "c38001"}, {"group5", "141", "7", "c48001"}, {"group6", "141", "7", "c58001"},
            {"group7", "141", "7", "b0"}, {"finish", "141", "2", ""}};
        Map<String, Double> m = new LinkedHashMap<>();
        List<String> sent = run(dir, 216, "MM4MP2", mm4mp2, 0x10, true, m);
        check(sent.equals(Arrays.asList("8d01:", "8d04:", "8d04:", "8d0c:ff00", "8d07:c08001", "8d07:c18001", "8d07:c28001",
            "8d07:c38001", "8d07:c48001", "8d07:c58001", "8d07:b0", "8d02:")), "216 envoyé : " + sent);
        // 0.12.61 : la conso des essence se calcule sur l'air (pression, température, régime), plus sur le temps d'injection.
        check(m.get("rpm") == 800 && m.get("map_mbar") != null && m.get("map_mbar") > 0 && m.get("air_r_c") != null
            && !m.containsKey("injection_ms") && m.get("speed_kmh") == 50, "216 mesures : " + m);

        // 184 : ME7.4.6, initialisation rapide 81 10 F1 81 ; groupes LECTURE_PARAM (21 Cx 80 01 dans le programme).
        String[][] me746 = {
            {"init", "90", "1", "8110f18103"}, {"identify", "90", "4", "80"}, {"faults", "90", "6", "ff00"},
            {"group1", "90", "14", "c0"}, {"group2", "90", "14", "c1"}, {"group3", "90", "14", "c2"}, {"group4", "90", "14", "c3"},
            {"group5", "90", "14", "c4"}, {"group6", "90", "14", "c5"}, {"group7", "90", "14", "c9"}, {"finish", "90", "2", ""}};
        Map<String, Double> v = new LinkedHashMap<>();
        sent = run(dir, 184, "ME746", me746, 0x10, false, v);
        check(sent.size() == 12 && sent.get(0).equals("5a01:8110f18103") && sent.get(11).equals("5a02:"), "184 envoyé : " + sent);
        check(v.get("rpm") != null && v.get("map_mbar") != null && v.get("speed_kmh") == 48 * 1.25 && !v.containsKey("injection_ms"), "184 : conso par l'air : " + v);

        // Ordre d'essai d'après le VIN : seul le module moteur change, rien n'est retiré.
        List<String> cands = Arrays.asList("motor", "read:168:10", "read:72:10", "read:12:10", "read:97:10", "read:216:10", "read:184:10");
        Map<String, String> titles = new LinkedHashMap<>();
        titles.put("motor", "Bosch MP7.0"); titles.put("read:168:10", "EDC15C2"); titles.put("read:72:10", "MP7.0");
        titles.put("read:12:10", "MP7.3"); titles.put("read:97:10", "MM48P"); titles.put("read:216:10", "MM4MP2"); titles.put("read:184:10", "ME746");
        EngineCodeOrder.Titles t = titles::get;
        check(EngineCodeOrder.code("VF38C3FZ212345678").equals("3FZ") && EngineCodeOrder.code("WF0XXX") == null, "code moteur");
        check(EngineCodeOrder.order("motor", cands, "VF38C3FZ212345678", t).get(0).equals("read:216:10"), "2.2i : 4MP2 en tête");
        check(EngineCodeOrder.order("motor", cands, "VF38CXFX212345678", t).get(0).equals("read:184:10"), "V6 210 : ME746 en tête");
        check(EngineCodeOrder.order("motor", cands, "VF38CXFZ212345678", t).subList(0, 2).equals(Arrays.asList("motor", "read:72:10")), "V6 XFZ : MP7.0");
        check(EngineCodeOrder.order("motor", cands, "VF38CRFN212345678", t).get(0).equals("read:97:10"), "2.0 RFN : 4.8P");
        check(EngineCodeOrder.order("motor", cands, "VF38ERHZ212345678", t).get(0).equals("read:168:10"), "HDi RHZ : EDC15C2");
        check(EngineCodeOrder.order("motor", cands, "VF38EZZZ212345678", t).equals(cands), "code inconnu : ordre inchangé");
        check(EngineCodeOrder.order("abs", cands, "VF38C3FZ212345678", t).equals(cands), "autre module : inchangé");
        check(EngineCodeOrder.order("motor", cands, "VF38C3FZ212345678", t).size() == cands.size(), "aucun lecteur retiré");
        check(EngineCodeOrder.contradicts("motor", "read:168:10", cands, "VF38C3FZ212345678", t), "2.2i mémorisé en EDC15C2 : contredit");
        check(!EngineCodeOrder.contradicts("motor", "read:216:10", cands, "VF38C3FZ212345678", t), "2.2i en 4MP2 : gardé");
        check(!EngineCodeOrder.contradicts("motor", "read:168:10", Arrays.asList("motor", "read:168:10"), "VF38C3FZ212345678", t), "pas de 4MP2 proposé : gardé");
        check(!EngineCodeOrder.contradicts("motor", "motor", cands, "VF38CXFZ212345678", t), "V6 XFZ en MP7.0 : gardé");
        System.out.println("Lecteurs 216 et 184 : session simulée complète, 4MP2 800 tr/min · " + m.get("map_mbar") + " mbar · 50 km/h ; ME7.4.6 "
            + v.get("map_mbar") + " mbar · 60 km/h ; ordre par VIN correct");
    }
}
