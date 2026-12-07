import com.cockpit406.diagnostic.FaultExplanations;
import com.cockpit406.diagnostic.FaultExplanations.Explanation;

/** Explications en clair des défauts (0.12.61) : libellés réels lus sur la 406 du propriétaire et quelques autres. */
public final class FaultExplanationsTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static Explanation show(String module, String description) {
        Explanation e = FaultExplanations.explain(module, description);
        System.out.println("— " + module + " · " + description.replace('\n', ' ') + "\n  " + e.brief);
        return e;
    }

    public static void main(String[] args) {
        // 6D09 lu le 07/12/2026 au matin sur la 406 (MP7.0), tel qu'affiché par PP406.
        Explanation battery = show("motor", "défaut fugitif : Tension batterie - cohérence\nLu 6D09, décodé comme 2D09 : PP2000 ignore les bits 0x40 et 0x80 du premier octet.");
        String full = battery.full();
        check(battery.known && battery.brief.startsWith("Tension batterie") && battery.brief.contains("apparu puis disparu"), "batterie : " + battery.brief);
        check(full.contains("Peut-on rouler ?") && full.contains("À vérifier") && full.contains("Fugitif") && full.contains("13,5 à 14,5 V"), "batterie complet : " + full);
        check(!full.contains("0x40"), "la remarque de décodage n'est pas prise pour le libellé");

        Explanation airbag = show("airbag", "défaut permanent allumeur module conducteur circuit ouvert");
        check(airbag.known && airbag.brief.startsWith("Airbag conducteur") && airbag.full().contains("contacteur tournant") && airbag.full().contains("ohmmètre"), "airbag conducteur");
        Explanation lamp = show("airbag", "défaut permanent témoin d'alerte coussin gonflable circuit ouvert ou court-circuit à la masse");
        check(lamp.known && lamp.brief.contains("Témoin airbag") && lamp.brief.contains("fil coupé ou court-circuit"), "témoin airbag : " + lamp.brief);
        Explanation blower = show("climate", "Défaut fugitif\nCOMMANDE PULSEUR");
        check(blower.known && blower.brief.startsWith("Pulseur") && blower.full().contains("désembuage"), "pulseur");
        Explanation coolantClimate = show("climate", "défaut permanent\nTHERMISTANCE EAU CO/court-circuit au positif");
        check(coolantClimate.brief.contains("chauffage") && coolantClimate.brief.contains("fil coupé ou court-circuit"), "eau climatisation : " + coolantClimate.brief);
        Explanation coolant = show("motor", "défaut permanent : fonction thermistance eau moteur - court-circuit à la masse");
        check(coolant.brief.startsWith("Sonde de température d’eau") && coolant.brief.contains("court-circuit, présent"), "eau moteur : " + coolant.brief);
        Explanation rich = show("motor", "défaut permanent : fonction auto-adaptation régulation de richesse - butée haute (/)");
        check(rich.brief.contains("butée haute") && rich.full().contains("prise d’air"), "richesse butée haute");
        Explanation injectors = show("motor", "défaut permanent : fonction commande injecteurs 1/5 - circuit ouvert");
        check(injectors.brief.startsWith("Injecteurs") && injectors.full().contains("catalyseur"), "injecteurs");
        Explanation coil = show("motor", "défaut permanent : fonction commande bobine 2/6 - circuit ouvert ou court-circuit à la masse");
        check(coil.brief.startsWith("Bobines"), "bobines : " + coil.brief);
        Explanation shunt = show("motor", "défaut permanent : calculateur / - shunt allumage");
        check(shunt.brief.startsWith("Étage d’allumage"), "shunt : " + shunt.brief);
        Explanation wheel = show("abs5", "défaut permanent : Capteur de roue avant gauche cohérence");
        check(wheel.brief.startsWith("Capteur de vitesse de roue") && wheel.full().contains("sans ABS"), "ABS roue");
        Explanation throttle = show("motor", "DEFAUT PAPILLON MOTORISE SIGNAL 1 cohérence");
        check(throttle.brief.startsWith("Boîtier papillon motorisé"), "papillon motorisé : " + throttle.brief);
        Explanation unknown = show("motor", "Description non confirmée pour ce code et ce profil.");
        check(!unknown.known && unknown.brief.contains("non identifié"), "code inconnu : pas d'explication inventée");
        Explanation other = show("seat", "défaut permanent : XYZ inconnu");
        check(!other.known && other.brief.startsWith("Organe du siège"), "organe non reconnu : " + other.brief);
        check(battery.full().contains("pas une notice Peugeot"), "source indiquée");
        System.out.println("FaultExplanationsTest OK");
    }
}
