import com.cockpit406.diagnostic.OfflineAccess;
import com.cockpit406.diagnostic.OfflineAccess.Result;

/** Le bon code n'est pas écrit ici : il est donné en argument (java OfflineAccessTest <code>). */
public final class OfflineAccessTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) {
        check(args.length == 1, "donner le code en argument");
        String code = args[0];
        check(OfflineAccess.matches(code), "bon code accepté");
        check(OfflineAccess.matches(" " + code + " "), "espaces autour ignorés");
        check(!OfflineAccess.matches(""), "vide refusé");
        check(!OfflineAccess.matches(null), "absent refusé");
        check(!OfflineAccess.matches("00000000"), "autre code refusé");

        OfflineAccess access = new OfflineAccess();
        long t = 1_000;
        for (int i = 1; i < OfflineAccess.MAX_TRIES; i++) check(access.attempt("1234", t += 10) == Result.REFUSED, "essai faux " + i);
        check(access.attempt("1234", t += 10) == Result.LOCKED, "5e essai faux : blocage");
        check(access.attempt(code, t += 10) == Result.LOCKED, "bon code refusé pendant le blocage");
        check(access.secondsLeft(t) > 0, "attente affichée");
        check(access.attempt(code, t + OfflineAccess.LOCK_MS) == Result.ACCEPTED, "bon code accepté après l'attente");
        System.out.println("Accès sans valise : bon code accepté, mauvais codes refusés, blocage 60 s après 5 essais.");
    }
}
