import com.cockpit406.diagnostic.ColdEngineAdvice;
import com.cockpit406.diagnostic.ColdEngineAdvice.Cause;
import com.cockpit406.diagnostic.ColdEngineAdvice.State;
import com.cockpit406.diagnostic.MixtureEstimate;
import com.cockpit406.diagnostic.MixtureEstimate.Kind;

/** Valeurs synthétiques, pas des relevés de voiture : vérifie les seuils demandés pour le moteur froid et le mélange. */
public final class ColdEngineAdviceTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) {
        // Limites de régime : 2 000 sous 30 °C, montée progressive jusqu'à 40 °C, 2 800 de 40 à 80 °C, aucune à 80 °C.
        check(ColdEngineAdvice.rpmLimit(10) == 2000, "10 °C");
        check(ColdEngineAdvice.rpmLimit(29.9) == 2000, "29,9 °C");
        check(ColdEngineAdvice.rpmLimit(35) == 2400, "35 °C");
        check(ColdEngineAdvice.rpmLimit(40) == 2800, "40 °C");
        check(ColdEngineAdvice.rpmLimit(79) == 2800, "79 °C");
        check(ColdEngineAdvice.rpmLimit(80) == Integer.MAX_VALUE, "80 °C");

        ColdEngineAdvice a = new ColdEngineAdvice();
        long t = 1_000_000;
        check(a.update(20.0, 900.0, 0.0, true, t) == State.COLD, "froid au ralenti : petit flocon");
        check(a.update(20.0, 2100.0, 5.0, true, t += 100) == State.WARNING && a.cause() == Cause.RPM, "2 100 tr/min à 20 °C");
        check(a.speakWarning(), "annonce à l'apparition de l'alerte");
        check(a.update(20.0, 1500.0, 5.0, true, t += 100) == State.WARNING && !a.speakWarning(), "alerte maintenue, pas de nouvelle annonce");
        check(a.update(20.0, 1500.0, 5.0, true, t += ColdEngineAdvice.WARNING_HOLD_MS) == State.COLD, "alerte retirée après 4 s");
        check(a.update(25.0, 1500.0, 40.0, true, t += 100) == State.WARNING && a.cause() == Cause.THROTTLE, "appui fort moteur froid");
        check(!a.speakWarning(), "pas de deuxième annonce avant 30 s");
        check(a.update(60.0, 2700.0, 10.0, true, t += 5000) == State.COLD, "2 700 tr/min à 60 °C : autorisé");
        check(a.update(60.0, 2900.0, 10.0, true, t += 100) == State.WARNING && a.cause() == Cause.RPM, "2 900 tr/min à 60 °C");
        check(a.update(80.0, 2000.0, 10.0, true, t += 5000) == State.WARM_MESSAGE && a.speakOk(), "température OK à 80 °C");
        check(a.update(80.0, 4000.0, 60.0, true, t += 100) == State.WARM_MESSAGE && !a.speakOk(), "moteur chaud : pas d'alerte");
        check(a.update(78.0, 3000.0, 10.0, true, t += ColdEngineAdvice.OK_MESSAGE_MS) == State.HIDDEN, "78 °C après 80 : reste chaud");
        check(a.update(74.0, 2000.0, 10.0, true, t += 100) == State.COLD, "sous 75 °C : redevient froid");
        check(a.update(74.0, 2000.0, 10.0, false, t += 100) == State.HIDDEN, "pas de lecture en direct : rien");

        ColdEngineAdvice hot = new ColdEngineAdvice();
        check(hot.update(85.0, 800.0, 0.0, true, 0) == State.HIDDEN, "départ moteur chaud : ni flocon ni message");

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
