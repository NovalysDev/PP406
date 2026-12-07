import com.cockpit406.diagnostic.StartupChecklist;

/** Sans calculateur identifié : « … » pendant 20 s, puis « N/C » ; l'identification reprend le contrôle normal. */
public final class StartupChecklistSearchTest {
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    public static void main(String[] args) {
        StartupChecklist c = new StartupChecklist();
        check(!c.searching(0) && !c.notConnected(0), "rien avant la recherche");
        c.search(1000);
        check(c.searching(1000) && c.searching(20999) && c.animating(5000), "recherche animée pendant 20 s");
        check(c.title(5000).equals("Recherche des capteurs…"), "titre recherche");
        check(!c.searching(21000) && c.notConnected(21000) && !c.animating(21000), "N/C après 20 s");
        check(c.title(21000).equals("Contrôle · non connecté"), "titre non connecté");
        c.begin();
        check(!c.searching(22000) && !c.notConnected(22000) && c.started(), "calculateur identifié : contrôle normal");
        c.reset(); c.search(30000);
        check(c.searching(31000), "nouvelle session : la recherche recommence");
        System.out.println("StartupChecklistSearchTest OK");
    }
}
