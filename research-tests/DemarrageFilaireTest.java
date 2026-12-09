import com.cockpit406.diagnostic.Mp70Session;
import com.cockpit406.diagnostic.OtherEcuSession;
import com.cockpit406.diagnostic.VciUsbProtocol;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/**
 * Démarrages ratés au câble relevés sur la tablette (07 et 08/12/2026), rejoués réponse par réponse :
 * - la clim répond « identify : état Lexia 213 » : la lecture moteur doit continuer (avant : tout s'arrêtait) ;
 * - liaison USB perdue pendant la clim : on s'arrête comme avant ;
 * - contact coupé (0,60 V sur la prise diagnostic) : la clim est sautée sans rien initialiser et le moteur attend
 *   le contact au lieu d'échouer sur « init : état Lexia 129 ».
 * Usage : java DemarrageFilaireTest <dossier assets>
 */
public final class DemarrageFilaireTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    private static final String VERSION = "4e4f56414c595320415050202020005050343036202020200056352e302e30004041435449410030332e30312e313400";

    /** Répond dans l'ordre du journal ; l'enveloppe est reconstruite à partir de la demande. */
    private static final class Script implements Mp70Session.Transport {
        final Deque<Object[]> replies = new ArrayDeque<>();
        final List<String> sent = new ArrayList<>();
        Script add(int status, String data) { replies.add(new Object[] {status, data}); return this; }
        Script lost() { replies.add(new Object[] {-1, null}); return this; }
        public byte[] exchange(byte[] body) throws IOException {
            sent.add(VciUsbProtocol.hex(java.util.Arrays.copyOf(body, 2)));
            Object[] reply = replies.poll();
            if (reply == null) throw new AssertionError("demande en trop : " + VciUsbProtocol.hex(body));
            if ((Integer) reply[0] < 0) throw new IOException("Pas de réponse USB (câble, alimentation ou délai)");
            byte[] data = VciUsbProtocol.unhex((String) reply[1]);
            byte[] response = new byte[20 + data.length];
            response[10] = body[0]; response[11] = body[1];
            response[12] = (byte) data.length; response[13] = (byte) (data.length >>> 8);
            response[14] = (byte) (int) (Integer) reply[0]; response[15] = (byte) 0xAA;
            System.arraycopy(data, 0, response, 20, data.length);
            return response;
        }
    }

    private static Script climateStart(String supply) {
        return new Script().add(1, "303431333237").add(1, VERSION).add(1, "3936333833302020432f")
            .add(3, "").add(3, VERSION).add(3, "").add(3, VERSION).add(1, supply);
    }

    private static OtherEcuSession climate(Script script, String dir) throws IOException {
        return new OtherEcuSession("climate", script, new OtherEcuSession.Listener() {
            public void record(String name, byte[] q, byte[] r, int status, byte[] d) {}
            public void state(String text) {}
            public void identified(String reference, String raw) {}
            public void values(String text) {}
            public void faults(String text) {}
        }, Files.readAllBytes(Paths.get(dir, "climate-coupler.bin")), Files.readAllBytes(Paths.get(dir, "climate-program.bin")), ms -> {});
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];

        // 1. 08/12/2026 06:55:59 : init de la clim accepté, identify refusé (213).
        Script mute = climateStart("0e47").add(3, "").add(1, "50")
            .add(1, "55863bddee9630231877000069160003000058b0390103ff01c3419079ad8ee8c5").add(213, "")
            .add(212, ""); // fin de session de courtoisie, clim toujours muette
        OtherEcuSession reader = climate(mute, dir);
        try { reader.readClimateSnapshot(() -> false); throw new AssertionError("la clim muette doit échouer"); }
        catch (IOException e) { check(e.getMessage().contains("213"), "état 213 : " + e.getMessage()); }
        check(!reader.mayTryAnotherProfile(), "session clim ouverte");
        check(reader.linkIntact(), "réponses Lexia complètes : liaison intacte");
        int before = mute.sent.size();
        reader.finishQuietly();
        check(mute.sent.size() == before + 1, "une seule fin de session envoyée");
        check(reader.linkIntact() && mute.replies.isEmpty(), "fin de session refusée sans casser la liaison");
        reader.finishQuietly();
        check(mute.sent.size() == before + 1, "pas de deuxième fin de session");

        // 2. Plus de réponse USB pendant la clim : on ne continue pas.
        Script lost = climateStart("0e47").add(3, "").add(1, "50")
            .add(1, "55863bddee9630231877000069160003000058b0390103ff01c3419079ad8ee8c5").lost();
        OtherEcuSession broken = climate(lost, dir);
        try { broken.readClimateSnapshot(() -> false); throw new AssertionError("liaison perdue"); }
        catch (IOException expected) {}
        check(!broken.linkIntact(), "liaison perdue reconnue");
        int sentBefore = lost.sent.size();
        broken.finishQuietly();
        check(lost.sent.size() == sentBefore, "rien envoyé sur une liaison perdue");

        // 3. 08/12/2026 07:11:01 : contact coupé, 0,60 V. Rien n'est initialisé côté clim.
        Script off = climateStart("003c");
        OtherEcuSession noIgnition = climate(off, dir);
        try { noIgnition.readClimateSnapshot(() -> false); throw new AssertionError("contact coupé"); }
        catch (OtherEcuSession.NoIgnition e) { check(e.getMessage().contains("0,6 V"), "tension affichée : " + e.getMessage()); }
        check(noIgnition.mayTryAnotherProfile(), "clim sautée proprement");
        check(off.replies.isEmpty() && off.sent.size() == 8, "ni table ni init envoyées : " + off.sent);

        // 4. Moteur : contact coupé (0,60 puis 0,75 V), puis contact mis (12,77 V) : la lecture démarre toute seule.
        Script motor = new Script().add(1, "303431333237").add(1, VERSION).add(1, "3936333833302020432f")
            .add(3, "").add(3, VERSION).add(3, "").add(3, VERSION).add(1, "0000")
            .add(1, "003c").add(1, "004b").add(1, "0c4d")
            .add(3, "").add(1, "38")
            .add(1, "55863bd8ee00962789028001030261204407026120440704220002a9")
            .add(1, "ee00962789028001030261204407026120440704220002")
            .add(1, "336d09").add(1, "3c6d092013b6")
            .add(1, "110200b2af02010024b2b24f5132e4000000160000000000")
            .add(1, "336d09").add(1, "0f");
        List<String> states = new ArrayList<>();
        int[] values = {0};
        Mp70Session session = new Mp70Session(motor, new Mp70Session.Listener() {
            public void record(String name, byte[] request, byte[] response, int status, byte[] data) {}
            public void state(String message) { states.add(message); }
            public void values(int group, String raw, Map<String, Double> decoded) { values[0]++; }
            public void faults(List<String> codes) {}
        }, Files.readAllBytes(Paths.get(dir, "mp70-coupler.bin")), Files.readAllBytes(Paths.get(dir, "mp70-program.bin")), ms -> {});
        session.setMeasurementGroups(new int[] {2});
        session.run(1);
        check(motor.replies.isEmpty(), "toute la séquence rejouée");
        check(values[0] == 1, "valeurs reçues après le contact");
        long waits = states.stream().filter(s -> s.startsWith("Contact coupé : mets le contact")).count();
        check(waits == 2, "deux attentes du contact : " + states);
        check(states.stream().anyMatch(s -> s.contains("0,8 V")), "tension relue pendant l'attente : " + states);

        // 5. Contact jamais mis : arrêt clair après 10 minutes, sans init ni fin de session envoyées.
        Script never = new Script().add(1, "303431333237").add(1, VERSION).add(1, "3936333833302020432f")
            .add(3, "").add(3, VERSION).add(3, "").add(3, VERSION).add(1, "0000");
        for (int i = 0; i <= Mp70Session.IGNITION_WAIT_MS / 1000; i++) never.add(1, "003c");
        Mp70Session idle = new Mp70Session(never, new Mp70Session.Listener() {
            public void record(String name, byte[] request, byte[] response, int status, byte[] data) {}
            public void state(String message) {}
            public void values(int group, String raw, Map<String, Double> decoded) {}
            public void faults(List<String> codes) {}
        }, Files.readAllBytes(Paths.get(dir, "mp70-coupler.bin")), Files.readAllBytes(Paths.get(dir, "mp70-program.bin")), ms -> {});
        try { idle.run(1); throw new AssertionError("contact jamais mis"); }
        catch (IOException e) { check(e.getMessage().startsWith("Contact toujours coupé après 10 minutes"), e.getMessage()); }
        check(never.replies.isEmpty(), "seule la tension a été relue");
        check(never.sent.stream().noneMatch(s -> s.startsWith("2a")), "rien envoyé au calculateur moteur");

        System.out.println("DemarrageFilaireTest OK");
    }
}
