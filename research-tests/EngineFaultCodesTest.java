import com.cockpit406.diagnostic.EngineFaultCodes;
import com.cockpit406.diagnostic.FaultReport;

/** Défauts moteur KWP (réponse 57) des profils 216, 184, 97, 205, 422, 238, 374, 356 : tables relevées dans les CAL PP2000. */
public final class EngineFaultCodesTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static byte[] b(int... v) { byte[] out = new byte[v.length]; for (int i = 0; i < v.length; i++) out[i] = (byte) v[i]; return out; }

    public static void main(String[] args) {
        for (int p : new int[]{216, 184, 97, 205, 422, 238, 374, 356, 16, 168, 186, 207, 468}) check(EngineFaultCodes.supports(p), "pris en charge : " + p);
        for (int p : new int[]{72, 13, 12, 258, 473}) check(!EngineFaultCodes.supports(p), "non pris en charge : " + p);
        check(EngineFaultCodes.edc15(207) && EngineFaultCodes.edc15(168) && !EngineFaultCodes.edc15(216), "famille EDC15C2");

        // EDC15C2 CAL207 : un défaut par bit d'état. 0190 statut 81 → bit 0 « C » (entrée 4Z), bit 7 « E » (entrée 4Y).
        String d = EngineFaultCodes.format(207, b(0x57, 0x01, 0x01, 0x90, 0x81));
        check(d.startsWith("P0190\nCaractérisation C (bit 0) · statut 81 · code PSA 4ZC s’il est présent, LZC s’il est mémorisé"), "207 bit 0 : " + d);
        check(d.contains("P0190\nCaractérisation E (bit 7) · statut 81 · code PSA 4YE s’il est présent, LYE s’il est mémorisé"), "207 bit 7 : " + d);
        check(!d.contains("Seulement pour la variante"), "207 sans variantes");
        FaultReport hdi = new FaultReport("motor", "Moteur", "EDC15C2", 1L, d, "");
        check(hdi.entries.size() == 2 && hdi.entries.get(1).code.equals("P0190"), "relevé HDi : " + hdi.entries.size());
        String x = EngineFaultCodes.format(468, b(0x57, 0x01, 0x16, 0x14, 0x01));
        check(x.startsWith("P1614\nStatut 01 · le CAL et la base PP2000 ne donnent pas le même code PSA : non traduit"), "468 contradictoire : " + x);

        // EDC15C2 CAL168 : un seul défaut par enregistrement ; 0190 bit 2 dépend de la variante (CEF « C », CFI et CFV « L »).
        String w = EngineFaultCodes.format(168, b(0x57, 0x01, 0x01, 0x90, 0x04));
        check(w.contains("Caractérisation C (bit 2) · statut 04 · code PSA 50C") && w.contains("Seulement pour la variante CEF du calculateur"), "168 CEF : " + w);
        check(w.contains("Caractérisation L (bit 2) · statut 04 · code PSA 50L") && w.contains("Seulement pour la variante CFI, CFV du calculateur"), "168 CFI/CFV : " + w);
        String c = EngineFaultCodes.format(16, b(0x57, 0x02, 0x03, 0x40, 0x03, 0x03, 0x40, 0x00));
        check(c.startsWith("P0340\nCaractérisation I (bit 1) · statut 03 · code PSA 17I s’il est présent, I7I s’il est mémorisé"), "16 premier bit : " + c);
        check(!c.split("\n\n")[0].contains("variante") && c.contains("P0340\nStatut 00 : aucun bit d’état"), "16 commun et statut 00 : " + c);

        // Format OBD : deux bits de tête.
        check(EngineFaultCodes.obd(0x01, 0x12).equals("P0112") && EngineFaultCodes.obd(0x14, 0x61).equals("P1461")
            && EngineFaultCodes.obd(0x41, 0x23).equals("C0123") && EngineFaultCodes.obd(0xc1, 0x00).equals("U0100"), "codes OBD");

        // Aucun défaut : 57 00 seulement.
        check("Aucun défaut retourné par le calculateur.".equals(EngineFaultCodes.format(216, b(0x57, 0x00))), "liste vide");
        // Réponses non conformes : rien n'est conclu (null → texte brut habituel).
        check(EngineFaultCodes.format(216, b(0x57, 0x01, 0x01, 0x12)) == null, "enregistrement tronqué");
        check(EngineFaultCodes.format(216, b(0x7f, 0x17, 0x12)) == null, "réponse négative");
        check(EngineFaultCodes.format(72, b(0x57, 0x00)) == null, "profil non pris en charge");

        // 4MP2 : 0112 → 02C permanent (statut ≥ 0x28) / H2C fugitif ; pas de libellé en clair dans la base pour 216.
        String t = EngineFaultCodes.format(216, b(0x57, 0x02, 0x01, 0x12, 0x2a, 0x01, 0x17, 0x08));
        check(t.startsWith("P0112\nPermanent · statut 2A · code PSA 02C\nLibellé PP2000 non disponible"), "216 permanent : " + t);
        check(t.contains("P0117\nFugitif · statut 08 · code PSA H3C"), "216 fugitif : " + t);
        check(!t.contains("Liste incomplète"), "liste complète");

        // 4.8P : libellé PP2000 du même calculateur, en première ligne (aperçu du relevé).
        String u = EngineFaultCodes.format(97, b(0x57, 0x01, 0x01, 0x12, 0x60));
        check(u.startsWith("P0112\nSIGNAL CAPTEUR TEMPERATURE D'AIR ADMISSION CC-\nPermanent · statut 60 · code PSA 02C"), "97 : " + u);
        String f = EngineFaultCodes.format(97, b(0x57, 0x01, 0x01, 0x12, 0x20));
        check(f.contains("Fugitif · statut 20 · code PSA H2C") && f.contains("SIGNAL CAPTEUR TEMPERATURE D'AIR ADMISSION CC-"), "97 fugitif : " + f);

        // Code inconnu de la table : affiché quand même (PP2000 le cache), et liste annoncée plus longue que reçue.
        String v = EngineFaultCodes.format(216, b(0x57, 0x03, 0x3f, 0xff, 0x30));
        check(v.contains("P3FFF") && v.contains("code absent de la table PP2000") && v.contains("Liste incomplète : 3 défaut(s) annoncé(s), 1 reçu(s)"), "inconnu : " + v);

        // IDE Sirius 81 du 2.0 HPi (238) : libellé de la base pour ce calculateur ; 0568 contradictoire CAL/base, non traduit.
        String h = EngineFaultCodes.format(238, b(0x57, 0x02, 0x01, 0x12, 0x40, 0x05, 0x68, 0x40));
        check(h.startsWith("P0112\nDEFAUT SIGNAL THERMISTANCE AIR ADMISSION CC-\nPermanent · statut 40 · code PSA 02C"), "238 : " + h);
        check(h.contains("P0568\nPermanent · statut 40 · le CAL et la base PP2000 ne donnent pas le même code PSA : non traduit\nSources PP2000 contradictoires"), "238 contradictoire : " + h);

        // Le relevé PP406 reconnaît chaque défaut (code, aperçu, contexte brut) et garde la réponse brute en note.
        FaultReport r = new FaultReport("motor", "Moteur", "MM48P", 1L, u + "\n\nRéponse brute : 57010112 60".replace(" ", ""), "");
        check(r.entries.size() == 1 && r.entries.get(0).code.equals("P0112") && r.entries.get(0).preview().startsWith("SIGNAL CAPTEUR")
            && r.entries.get(0).context.contains("011260") && r.notes.size() == 1, "relevé : " + r.entries.size() + " " + r.notes);
        System.out.println("EngineFaultCodesTest OK · " + t.split("\n")[0] + " / " + u.split("\n")[1]);
    }
}
