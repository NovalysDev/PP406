import com.cockpit406.diagnostic.ColdEngineAdvice;
import com.cockpit406.diagnostic.ColdEngineAdvice.Cause;
import com.cockpit406.diagnostic.ColdEngineAdvice.State;
import com.cockpit406.diagnostic.MixtureEstimate;
import com.cockpit406.diagnostic.MixtureEstimate.Kind;

/** Valeurs synthétiques, pas des relevés de voiture : vérifie les seuils demandés pour le moteur froid et le mélange. */
public final class ColdEngineAdviceTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) {
        // Limites de régime (règle du 06/12, chaud à 70 °C depuis le 07/12) : 2 000 sous 40 °C, 2 800 de 40 à 70 °C, aucune à 70 °C.
        check(ColdEngineAdvice.rpmLimit(10) == 2000, "10 °C");
        check(ColdEngineAdvice.rpmLimit(29.9) == 2000, "29,9 °C");
        check(ColdEngineAdvice.rpmLimit(35) == 2000, "35 °C : encore 2 000");
        check(ColdEngineAdvice.rpmLimit(39.9) == 2000, "39,9 °C : encore 2 000");
        check(ColdEngineAdvice.rpmLimit(40) == 2800, "40 °C");
        check(ColdEngineAdvice.rpmLimit(69.9) == 2800, "69,9 °C");
        check(ColdEngineAdvice.rpmLimit(70) == Integer.MAX_VALUE, "70 °C");

        ColdEngineAdvice a = new ColdEngineAdvice();
        long t = 1_000_000;
        check(a.update(20.0, 900.0, 0.0, true, t) == State.COLD, "froid au ralenti : petit flocon");
        check(a.update(20.0, 2100.0, 5.0, true, t += 100) == State.WARNING && a.cause() == Cause.RPM, "2 100 tr/min à 20 °C");
        check(a.warningStarted(), "son à l'apparition de l'alerte");
        check(a.update(20.0, 1500.0, 5.0, true, t += 100) == State.WARNING && !a.warningStarted(), "alerte maintenue, pas de deuxième son");
        check(a.update(20.0, 1500.0, 5.0, true, t += ColdEngineAdvice.WARNING_HOLD_MS) == State.COLD, "alerte retirée après 4 s");
        check(a.update(25.0, 1500.0, 40.0, true, t += 100) == State.WARNING && a.cause() == Cause.THROTTLE, "appui fort moteur froid");
        check(a.warningStarted(), "le son à chaque dépassement");
        check(a.update(36.0, 2120.0, 10.0, true, t += 5000) == State.WARNING && a.cause() == Cause.RPM, "2 120 tr/min à 36 °C : alerte");
        check(a.update(60.0, 2700.0, 10.0, true, t += 5000) == State.COLD, "2 700 tr/min à 60 °C : autorisé");
        check(a.update(60.0, 2900.0, 10.0, true, t += 100) == State.WARNING && a.cause() == Cause.RPM, "2 900 tr/min à 60 °C");
        check(a.update(69.0, 2900.0, 10.0, true, t += 5000) == State.WARNING, "69 °C : encore froid");
        check(a.update(70.0, 2000.0, 10.0, true, t += 5000) == State.WARM_MESSAGE, "température OK à 70 °C");
        check(a.warmStarted(), "même son quand le moteur devient chaud");
        check(a.update(70.0, 4000.0, 60.0, true, t += 100) == State.WARM_MESSAGE && !a.warningStarted() && !a.warmStarted(), "moteur chaud : pas d'alerte, pas de deuxième son");
        check(a.update(67.0, 3000.0, 10.0, true, t += ColdEngineAdvice.OK_MESSAGE_MS) == State.HIDDEN, "67 °C après 70 : reste chaud");
        check(a.update(64.0, 2000.0, 10.0, true, t += 100) == State.COLD, "sous 65 °C : redevient froid");
        check(a.update(64.0, 2000.0, 10.0, false, t += 100) == State.HIDDEN, "pas de lecture en direct : rien");

        // Pédale appuyée fort pour partir fort, régime sous la limite : même alerte (seuil 30°, relevés du 05/12).
        ColdEngineAdvice pedal = new ColdEngineAdvice();
        long p = 0;
        check(pedal.update(41.0, 1400.0, 29.6, true, p) == State.COLD, "départ normal à 29,6° : pas d'alerte");
        check(pedal.update(55.0, 1600.0, 33.9, true, p += 700) == State.WARNING && pedal.cause() == Cause.THROTTLE, "33,9° à 1 600 tr/min : alerte");
        check(pedal.warningStarted(), "son aussi pour la pédale");
        check(pedal.update(25.0, 1000.0, 30.0, true, p += ColdEngineAdvice.WARNING_HOLD_MS + 1) == State.WARNING, "30° à 25 °C : alerte");

        ColdEngineAdvice hot = new ColdEngineAdvice();
        check(hot.update(85.0, 800.0, 0.0, true, 0) == State.HIDDEN, "départ moteur chaud : ni flocon ni message");

        // HDi (moteur qui tourne moins haut) : 1 600 sous 40 °C, 2 200 de 40 à 70 °C ; pédale à 37 % (course PP2000 6,25–87,5 %) au lieu du papillon.
        check(ColdEngineAdvice.rpmLimit(20, true) == 1600 && ColdEngineAdvice.rpmLimit(39.9, true) == 1600, "HDi sous 40 °C");
        check(ColdEngineAdvice.rpmLimit(40, true) == 2200 && ColdEngineAdvice.rpmLimit(69.9, true) == 2200, "HDi de 40 à 70 °C");
        check(ColdEngineAdvice.rpmLimit(70, true) == Integer.MAX_VALUE && ColdEngineAdvice.rpmLimit(20, false) == 2000, "HDi chaud, essence inchangé");
        ColdEngineAdvice hdi = new ColdEngineAdvice();
        long h = 0;
        check(hdi.update(20.0, 1500.0, null, 10.0, true, true, h) == State.COLD && hdi.diesel(), "HDi 1 500 tr/min à 20 °C : autorisé");
        check(hdi.update(20.0, 1700.0, null, 10.0, true, true, h += 100) == State.WARNING && hdi.cause() == Cause.RPM, "HDi 1 700 tr/min à 20 °C : alerte (l'essence aurait laissé passer)");
        check(hdi.rpmLimit() == 1600, "limite affichée HDi");
        check(hdi.update(50.0, 2100.0, null, 20.0, true, true, h += ColdEngineAdvice.WARNING_HOLD_MS + 1) == State.COLD, "HDi 2 100 à 50 °C : autorisé");
        check(hdi.update(50.0, 2300.0, null, 20.0, true, true, h += 100) == State.WARNING && hdi.cause() == Cause.RPM, "HDi 2 300 à 50 °C : alerte");
        check(hdi.update(50.0, 1400.0, null, 45.0, true, true, h += ColdEngineAdvice.WARNING_HOLD_MS + 1) == State.WARNING && hdi.cause() == Cause.PEDAL, "HDi pédale 45 % : alerte");
        check(hdi.update(50.0, 1400.0, null, 30.0, true, false, h += 100) == State.HIDDEN, "HDi sans lecture en direct : rien");
        check(hdi.diesel() && hdi.rpmLimit() == 2200, "seuils HDi gardés pendant une coupure");
        check(hdi.update(85.0, 1400.0, null, 30.0, true, true, h += 100) == State.WARM_MESSAGE, "HDi chaud après froid : Température OK");
        ColdEngineAdvice change = new ColdEngineAdvice();
        change.update(20.0, 900.0, null, 0.0, true, true, 0);
        check(change.update(85.0, 900.0, 0.0, true, 100) == State.HIDDEN && !change.diesel(), "autre voiture déjà chaude : pas de « Température OK » hérité");

        // Mélange : bascules autour de 450 mV = équilibré ; bas en décélération = pauvre pied levé ; haut en charge = riche.
        MixtureEstimate m = new MixtureEstimate();
        long s = 5_000_000;
        int[] regulating = {120, 780, 90, 820, 150, 760};
        for (int i = 0; i < regulating.length; i++) m.add(s + i * 350L, regulating[i]);
        check(m.evaluate(s + 2000, 85.0, 800.0, 0.0, true) == Kind.BALANCED, "équilibré");
        MixtureEstimate decel = new MixtureEstimate();
        for (int i = 0; i < 8; i++) decel.add(s + i * 350L, 8);
        check(decel.evaluate(s + 3000, 85.0, 2500.0, 0.0, true) == Kind.LEAN_DECEL, "pied levé");
        check(decel.evaluate(s + 3000, 85.0, 2500.0, 12.0, true) == Kind.LEAN, "pauvre en roulant");
        MixtureEstimate load = new MixtureEstimate();
        for (int i = 0; i < 8; i++) load.add(s + i * 350L, 880);
        check(load.evaluate(s + 3000, 85.0, 3000.0, 60.0, true) == Kind.RICH_LOAD, "riche en accélération");
        check(load.evaluate(s + 3000, 85.0, 3000.0, 10.0, true) == Kind.RICH, "riche sans accélérer");
        check(load.evaluate(s + 3000, 85.0, 3000.0, 10.0, false) == Kind.NONE, "pas de lecture en direct");
        check(load.evaluate(s + 20_000, 85.0, 3000.0, 10.0, true) == Kind.NONE, "mesures trop anciennes");
        MixtureEstimate cold = new MixtureEstimate();
        for (int i = 0; i < 8; i++) cold.add(s + i * 350L, 450);
        check(cold.evaluate(s + 3000, 30.0, 1000.0, 2.0, true) == Kind.WARMING, "sonde en chauffe");
        System.out.println("Moteur froid et mélange : valeurs synthétiques conformes aux seuils demandés ; non testé sur la voiture.");
    }
}
