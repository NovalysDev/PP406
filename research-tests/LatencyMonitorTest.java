import com.cockpit406.diagnostic.LatencyMonitor;
import com.cockpit406.diagnostic.StartupChecklist;

/**
 * Mode débogage de la latence (08/12/2026) : moyennes, requêtes par seconde, délai entre deux régimes, partage du tour ;
 * et position touchée dans la liste du contrôle au démarrage.
 */
public final class LatencyMonitorTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    private static final long MS = 1_000_000L;

    public static void main(String[] args) {
        LatencyMonitor m = new LatencyMonitor();
        check(m.text(0).contains("Réponse LEXIA : —"), "rien avant la première requête");
        m.loop(new int[]{2, 0}, 50);
        // Un tour : groupe 2 (40 ms, 1 relance), pause 50, groupe 0 (40 ms), pause 50 → régime toutes les 180 ms.
        long t = 1_000 * MS;
        for (int lap = 0; lap < 10; lap++) {
            m.journal(2 * MS);
            m.exchanged(t, t + 40 * MS, 1); t += 40 * MS; m.rpm(t); m.processed(t, t + 3 * MS); m.onScreen(t, t + 12 * MS);
            t += 50 * MS;
            m.exchanged(t, t + 40 * MS, 1); t += 40 * MS;
            t += 50 * MS;
        }
        check(m.responseAverageMs() == 40, "réponse moyenne 40 ms : " + m.responseAverageMs());
        check(m.rpmIntervalAverageMs() == 180, "régime toutes les 180 ms : " + m.rpmIntervalAverageMs());
        check(m.processingAverageMs() == 3 && m.screenAverageMs() == 12, "traitement 3 ms, écran 12 ms");
        check(Math.abs(m.busyPollsAverage() - 1) < 1e-9, "une relance par requête");
        double rate = m.requestsPerSecond(t - 50 * MS);
        check(rate > 10.5 && rate < 11.5, "≈ 11 requêtes par seconde : " + rate);
        check(m.requestsPerSecond(t + 3_000 * MS) == 0, "0 requête par seconde après 2 s sans échange");
        String text = m.text(t - 50 * MS);
        check(text.contains("Réponse LEXIA : 40 ms · moy. 40 ms · max 40 ms"), "ligne réponse :\n" + text);
        check(text.contains("Régime rafraîchi toutes les 180 ms"), "ligne régime :\n" + text);
        check(text.contains("Journal écrit : 1,0 ms par requête"), "journal 2 ms sur deux requêtes :\n" + text);
        check(text.contains("Sur 180 ms entre deux régimes : 80 ms d’attente LEXIA, 100 ms de pauses, 0 ms autres"), "partage du tour :\n" + text);
        check(text.contains("Le plus long : les pauses programmées par PP406"), "poste le plus long :\n" + text);
        Object[] fields = m.journalFields(t);
        check(fields.length % 2 == 0 && fields[0].equals("response_ms") && fields[1].equals(40L), "champs du journal");
        m.reset();
        check(m.responseAverageMs() == -1 && m.rpmIntervalAverageMs() == -1, "remise à zéro à chaque session");
        check(m.text(0).startsWith("DÉBOGAGE LATENCE · câble USB"), "câble USB par défaut");

        // Passerelle Bluetooth : 40 ms par requête dont 30 ms d'USB dans la passerelle, relance de 5 ms.
        m.via(true, 5);
        t = 50_000 * MS;
        for (int i = 0; i < 4; i++) { m.exchanged(t, t + 40 * MS, 2); m.gateway(30_000_000L); t += 100 * MS; }
        m.gateway(-1);
        String bt = m.text(t);
        check(bt.startsWith("DÉBOGAGE LATENCE · passerelle Bluetooth"), "titre passerelle :\n" + bt);
        check(bt.contains("dont USB dans la passerelle : 30 ms · Bluetooth : 10 ms"), "part USB / Bluetooth :\n" + bt);
        check(bt.contains("2,0 relance par requête (5 ms chacune)"), "relance de la passerelle :\n" + bt);
        Object[] btFields = m.journalFields(t);
        boolean via = false;
        for (int i = 0; i + 1 < btFields.length; i += 2) if (btFields[i].equals("via") && btFields[i + 1].equals("bluetooth")) via = true;
        check(via, "journal : via bluetooth");

        // Liste du contrôle : pad 4, lignes de 20 → ligne 0 de 30 à 50 (base à 47), ligne 1 de 50 à 70.
        check(Math.floor(StartupChecklist.linePosition(31, 4, 20)) == 0, "haut de la ligne 0");
        check(Math.floor(StartupChecklist.linePosition(47, 4, 20)) == 0, "ligne de base de la ligne 0");
        check(Math.floor(StartupChecklist.linePosition(55, 4, 20)) == 1, "ligne 1");
        check(StartupChecklist.linePosition(20, 4, 20) < 0, "titre : aucune ligne");
        System.out.println("LatencyMonitorTest OK");
    }
}
