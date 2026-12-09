package com.cockpit406.diagnostic;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Mode débogage de la latence (08/12/2026) : où passe le temps entre la LEXIA et l'écran.
 *
 * Mesures, toutes prises sur le téléphone ou la tablette :
 *  - réponse LEXIA : aller-retour d'une requête USB, calculateur compris ;
 *  - relances « LEXIA occupée » : chaque relance coûte une attente (20 ms en câble, 5 ms dans la passerelle) ;
 *  - passerelle Bluetooth : part USB (mesurée dans la passerelle) et part Bluetooth (le reste) ;
 *  - écriture du journal de session faite pendant et juste après chaque requête ;
 *  - requêtes par seconde ;
 *  - délai entre deux valeurs de régime (groupe 2 du MP7.0) ;
 *  - traitement : réponse reçue → écran recalculé (attente du fil d'affichage + calcul) ;
 *  - à l'écran : réponse reçue → image suivante de l'écran.
 * Les temps sont donnés par l'appelant (System.nanoTime) pour que la classe se teste sans appareil.
 */
public final class LatencyMonitor {
    /** Nombre de mesures gardées pour la moyenne et le maximum. */
    static final int KEEP = 20;
    /** Fenêtre du calcul des requêtes par seconde. */
    static final long WINDOW_NS = 5_000_000_000L;
    /** Sans requête depuis ce délai, le débit affiché tombe à zéro. */
    static final long IDLE_NS = 2_000_000_000L;
    /** Attente entre deux questions « prête ? » à la LEXIA occupée : 20 ms en câble direct (VciUsbProtocol). */
    static final long BUSY_POLL_MS = 20;

    static final class Stats {
        private final ArrayDeque<Long> recent = new ArrayDeque<>();
        long last = -1;
        void add(long value) { if (value < 0) return; last = value; recent.addLast(value); while (recent.size() > KEEP) recent.removeFirst(); }
        boolean empty() { return recent.isEmpty(); }
        long average() { if (recent.isEmpty()) return -1; long sum = 0; for (long v : recent) sum += v; return sum / recent.size(); }
        double mean() { if (recent.isEmpty()) return -1; double sum = 0; for (long v : recent) sum += v; return sum / recent.size(); }
        long max() { long m = -1; for (long v : recent) m = Math.max(m, v); return m; }
        void clear() { recent.clear(); last = -1; }
    }

    private final Stats response = new Stats(), busy = new Stats(), journal = new Stats(), rpmInterval = new Stats(), processing = new Stats(), screen = new Stats(),
        gatewayUsb = new Stats();
    /** Liaison de la session : câble USB ou passerelle Bluetooth (08/12/2026), et relance « occupée » correspondante. */
    private boolean bluetooth;
    private long pollMs = BUSY_POLL_MS;
    private final ArrayDeque<Long> requests = new ArrayDeque<>();
    private long lastRpmAt = -1, pendingJournal;
    private int[] groups = new int[0];
    private long pauseMs;

    /** Nouvelle session moteur : on repart de zéro. */
    public synchronized void reset() {
        response.clear(); busy.clear(); journal.clear(); rpmInterval.clear(); processing.clear(); screen.clear(); gatewayUsb.clear(); requests.clear();
        lastRpmAt = -1; pendingJournal = 0;
    }

    /** Groupes lus à chaque tour et pause programmée après chacun. */
    public synchronized void loop(int[] groups, long pauseMs) { this.groups = groups.clone(); this.pauseMs = pauseMs; }

    /** Session par la passerelle Bluetooth (relance « occupée » faite par la passerelle) ou par le câble USB. */
    public synchronized void via(boolean bluetooth, long pollMs) { this.bluetooth = bluetooth; this.pollMs = pollMs; }

    /** Temps passé côté USB dans la passerelle pour la requête qui vient de finir (ns) ; ignoré en câble direct (-1). */
    public synchronized void gateway(long usbNanos) { if (usbNanos >= 0) gatewayUsb.add(usbNanos); }

    /** Temps passé à écrire une ligne du journal de session ; rattaché à la requête qui se termine ensuite. */
    public synchronized void journal(long nanos) { if (nanos > 0) pendingJournal += nanos; }

    /** Une requête vient de recevoir sa réponse : aller-retour USB, LEXIA et calculateur ; busyPolls = relances « occupée ». */
    public synchronized void exchanged(long startNs, long endNs, int busyPolls) {
        response.add(endNs - startNs);
        busy.add(Math.max(0, busyPolls));
        journal.add(pendingJournal);
        pendingJournal = 0;
        requests.addLast(endNs);
        while (!requests.isEmpty() && endNs - requests.peekFirst() > WINDOW_NS) requests.removeFirst();
    }

    /** Une nouvelle valeur de régime vient d'arriver. */
    public synchronized void rpm(long receivedNs) {
        if (lastRpmAt >= 0) rpmInterval.add(receivedNs - lastRpmAt);
        lastRpmAt = receivedNs;
    }

    /** Réponse reçue → écran recalculé. */
    public synchronized void processed(long receivedNs, long doneNs) { processing.add(doneNs - receivedNs); }

    /** Réponse reçue → image suivante de l'écran. */
    public synchronized void onScreen(long receivedNs, long frameNs) { screen.add(frameNs - receivedNs); }

    /** Requêtes par seconde sur les 5 dernières secondes ; 0 sans échange depuis 2 s. */
    public synchronized double requestsPerSecond(long nowNs) {
        while (!requests.isEmpty() && nowNs - requests.peekFirst() > WINDOW_NS) requests.removeFirst();
        if (requests.size() < 2 || nowNs - requests.peekLast() > IDLE_NS) return 0;
        double span = (requests.peekLast() - requests.peekFirst()) / 1e9;
        return span <= 0 ? 0 : (requests.size() - 1) / span;
    }

    public synchronized long responseAverageMs() { return ms(response.average()); }
    public synchronized long rpmIntervalAverageMs() { return ms(rpmInterval.average()); }
    public synchronized long processingAverageMs() { return ms(processing.average()); }
    public synchronized long screenAverageMs() { return ms(screen.average()); }
    /** Relances « LEXIA occupée » par requête, en moyenne ; -1 sans mesure. */
    public synchronized double busyPollsAverage() { return busy.mean(); }

    private static long ms(long nanos) { return nanos < 0 ? -1 : Math.round(nanos / 1e6); }
    private static String shown(long ms) { return ms < 0 ? "—" : ms + " ms"; }
    private static String tenths(double ms) { return ms < 0 ? "—" : String.format(Locale.FRANCE, "%.1f ms", ms); }

    /** Texte affiché quand le mode débogage est allumé. */
    public synchronized String text(long nowNs) {
        StringBuilder out = new StringBuilder(bluetooth ? "DÉBOGAGE LATENCE · passerelle Bluetooth\n" : "DÉBOGAGE LATENCE · câble USB\n");
        out.append("Réponse LEXIA : ").append(shown(ms(response.last)))
           .append(" · moy. ").append(shown(ms(response.average()))).append(" · max ").append(shown(ms(response.max()))).append('\n');
        if (bluetooth && !gatewayUsb.empty()) {
            long usb = ms(gatewayUsb.average()), total = ms(response.average());
            out.append("  dont USB dans la passerelle : ").append(shown(usb)).append(" · Bluetooth : ").append(shown(Math.max(0, total - usb))).append('\n');
        }
        double polls = busy.mean();
        out.append(polls < 0 ? "  LEXIA occupée : —\n"
            : String.format(Locale.FRANCE, "  LEXIA occupée : %.1f relance par requête (%d ms chacune)%n", polls, pollMs));
        double journalMs = journal.mean() < 0 ? -1 : journal.mean() / 1e6;
        out.append("  Journal écrit : ").append(tenths(journalMs)).append(" par requête\n");
        out.append(String.format(Locale.FRANCE, "Requêtes : %.1f par seconde%n", requestsPerSecond(nowNs)));
        out.append("Régime rafraîchi toutes les ").append(shown(ms(rpmInterval.average())))
           .append(" · max ").append(shown(ms(rpmInterval.max()))).append('\n');
        out.append("Traitement : ").append(shown(ms(processing.average())))
           .append(" · jusqu’à l’écran : ").append(shown(ms(screen.average()))).append('\n');
        out.append(breakdown());
        return out.toString();
    }

    /**
     * Partage du délai entre deux régimes : à chaque tour, chaque groupe coûte une réponse LEXIA puis la pause programmée.
     * « Autres » = le reste (lectures annexes, file d'attente) ; rien n'est estimé au-delà de ces mesures.
     */
    private String breakdown() {
        StringBuilder g = new StringBuilder();
        for (int i = 0; i < groups.length; i++) { if (i > 0) g.append(", "); g.append(groups[i]); }
        String cycle = "Tour : groupe" + (groups.length > 1 ? "s " : " ") + g + " · pause " + pauseMs + " ms après chacun";
        long[] parts = parts();
        if (parts == null) return cycle;
        String[] names = {"l’attente de la LEXIA (USB + calculateur)", "les pauses programmées par PP406", "le reste (lectures annexes, file d’attente)"};
        int worst = 0;
        for (int i = 1; i < 3; i++) if (parts[i] > parts[worst]) worst = i;
        return cycle + "\nSur " + parts[3] + " ms entre deux régimes : " + parts[0] + " ms d’attente LEXIA, "
            + parts[1] + " ms de pauses, " + parts[2] + " ms autres\n→ Le plus long : " + names[worst];
    }

    /** {attente LEXIA, pauses, autres, intervalle} en ms pour un tour, ou null sans mesure. */
    synchronized long[] parts() {
        long interval = ms(rpmInterval.average()), answer = ms(response.average());
        if (interval <= 0 || answer < 0 || groups.length == 0) return null;
        long lexia = Math.min(answer * groups.length, interval);
        long pauses = Math.min(pauseMs * groups.length, interval - lexia);
        return new long[]{lexia, pauses, interval - lexia - pauses, interval};
    }

    /** Résumé pour le journal de session (comparaison USB / Bluetooth). */
    public synchronized Object[] journalFields(long nowNs) {
        double polls = busy.mean(), journalMs = journal.mean() < 0 ? -1 : journal.mean() / 1e6;
        return new Object[]{"response_ms", ms(response.average()), "response_max_ms", ms(response.max()),
            "busy_polls", Math.round(polls * 10) / 10.0, "journal_ms", Math.round(journalMs * 10) / 10.0,
            "requests_per_s", Math.round(requestsPerSecond(nowNs) * 10) / 10.0,
            "rpm_interval_ms", ms(rpmInterval.average()), "rpm_interval_max_ms", ms(rpmInterval.max()),
            "processing_ms", ms(processing.average()), "screen_ms", ms(screen.average()), "pause_ms", pauseMs,
            "via", bluetooth ? "bluetooth" : "usb", "gateway_usb_ms", ms(gatewayUsb.average()), "poll_ms", pollMs};
    }
}
