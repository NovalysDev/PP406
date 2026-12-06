import com.cockpit406.diagnostic.EcuFaults;
import java.util.Arrays;
import java.util.Collections;

/**
 * MP7.0 : code 6D09 lu sur la 406 du créateur le 05/12/2026 (réponse 33 6D 09), absent de la table.
 * COMMVEH.DLL Defaut_PSA2_LEXIA (0x45399a) ne garde que les bits 0x3F du premier octet : 6D09 se lit comme 2D09.
 */
public final class Mp70FaultKeyTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    public static void main(String[] args) {
        String ref = "0261204407";
        String exact = EcuFaults.motor(ref, Collections.singletonList("2d09"));
        check(exact.equals("2D09\ndéfaut fugitif : Tension batterie - cohérence"), "2D09 inchangé : " + exact);
        String lu = EcuFaults.motor(ref, Collections.singletonList("6d09"));
        check(lu.startsWith("6D09\ndéfaut fugitif : Tension batterie - cohérence\nLu 6D09, décodé comme 2D09"), "6D09 : " + lu);
        check(EcuFaults.motorLabels(ref, "6D09").equals(Collections.singletonList("défaut fugitif : Tension batterie - cohérence")), "libellés 6D09");
        // Bits d'état 0x30 à 0 ou 3 : PP2000 n'affiche rien, PP406 ne devine pas.
        check(EcuFaults.motor(ref, Collections.singletonList("0d09")).contains("Description non confirmée"), "état 0 : non décodé");
        check(EcuFaults.motor(ref, Collections.singletonList("fd09")).contains("Description non confirmée"), "état 3 : non décodé");
        // Codes déjà connus : aucun changement.
        String connus = EcuFaults.motor(ref, Arrays.asList("110b", "210b"));
        check(connus.contains("110B\ndéfaut permanent : fonction thermistance air d'admission - court-circuit à la masse")
            && connus.contains("210B\ndéfaut fugitif") && !connus.contains("décodé comme"), "connus : " + connus);
        check(EcuFaults.motor("0000000000", Collections.singletonList("6d09")).contains("Description indisponible"), "autre référence");
        System.out.println("Mp70FaultKeyTest OK · " + lu.split("\n")[1]);
    }
}
