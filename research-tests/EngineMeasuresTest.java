import com.cockpit406.diagnostic.EngineFrameDecoder;
import com.cockpit406.diagnostic.EngineMeasures;

import java.util.List;
import java.util.Map;

/** Mesures nommées des autres moteurs (EngineMeasureTables, relevées dans les CAL PP2000 216, 97, 184, 207, 468). */
public final class EngineMeasuresTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static byte[] frame(int id, int length, int... pairs) {
        byte[] out = new byte[length];
        out[0] = 0x61; out[1] = (byte) id;
        for (int i = 0; i < pairs.length; i += 2) out[pairs[i]] = (byte) pairs[i + 1];
        return out;
    }

    private static EngineMeasures.Measure find(List<EngineMeasures.Measure> list, String name) {
        for (EngineMeasures.Measure m : list) if (m.name.equals(name)) return m;
        throw new AssertionError("absent : " + name + " dans " + list.size() + " mesures");
    }

    public static void main(String[] args) {
        for (int p : new int[]{216, 97, 184, 207, 468, 16, 168, 186}) check(EngineMeasures.supports(p), "pris en charge " + p);
        for (int p : new int[]{72, 13, 238, 9, 31}) check(!EngineMeasures.supports(p), "non pris en charge " + p);

        // HDi EDC15C2 CAL168 (une fonction par mesure, mesures_fonctions.py) : mêmes positions que la consommation
        // (C7 octet 2 régime × 32,125, octet 11 vitesse ; C8 octet 5 débit × 0,392) ; eau C3 octet 9 × 0,99608 − 40.
        List<EngineMeasures.Measure> c7 = EngineMeasures.decode(168, frame(0xc7, 22, 2, 25, 11, 90));
        check(Math.abs(find(c7, "REGIMEMOTEUR").value - 803.137) < 0.01 && find(c7, "VITESSEVEHICULE").value == 90, "168 C7 : " + find(c7, "REGIMEMOTEUR").value);
        Map<String, Double> conso168 = EngineFrameDecoder.decode(168, frame(0xc7, 22, 2, 25, 11, 90));
        check(Math.abs(conso168.get("rpm") - find(c7, "REGIMEMOTEUR").value) < 1e-6, "168 cohérent avec la consommation");
        EngineMeasures.Measure eau168 = find(EngineMeasures.decode(168, frame(0xc3, 22, 9, 130)), "TEMPERATUREEAU");
        check(Math.abs(eau168.value - 89.49) < 0.01 && eau168.unit.equals("°C") && !eau168.raw, "168 eau : " + eau168.text);
        List<EngineMeasures.Measure> c8 = EngineMeasures.decode(168, frame(0xc8, 22, 3, 100, 5, 51, 15, 128));
        check(Math.abs(find(c8, "PRESSIONCARBURANT").value - 784.314) < 0.01 && Math.abs(find(c8, "DEBITINJECTE").value - 20.0) < 0.01, "168 C8");
        check(Math.abs(find(c8, "CORRECTIONDEBITINJ2").value - 0.039) < 0.001, "168 : injecteur 2 à l'octet 15 (ordre propre au CAL168)");
        check(find(c8, "DEBITINJECTE").label.equals("Débit injecté") && find(c8, "PRESSIONCARBURANT").label.equals("Pression carburant"), "168 libellés PSA");
        check(EngineMeasures.decode(16, frame(0xc8, 22, 21, 10)).stream().noneMatch(m -> m.name.equals("RCOPAPEGR")), "CAL16 sans RCOPAPEGR");
        check(EngineMeasures.decode(186, frame(0xc8, 22, 21, 10)).stream().anyMatch(m -> m.name.equals("RCOPAPEGR")), "CAL186 avec RCOPAPEGR");
        check(EngineMeasures.help(168, "TEMPERATUREEAU") == null, "168 : pas d'aide PP2000 empruntée au 207");

        // 2.2i 4MP2 (CAL216 _TRAMEMC0, enregistrements 0x9a et 0xa8) : régime = brut × 32, batterie = brut / 10.
        List<EngineMeasures.Measure> a = EngineMeasures.decode(216, frame(0xc0, 24, 2, 100, 3, 140));
        check(find(a, "REGIMEMOTEUR").value == 3200 && find(a, "REGIMEMOTEUR").text.equals("3 200 tr/min".replace(' ', ' '))
            || find(a, "REGIMEMOTEUR").text.replace(' ', ' ').replace(' ', ' ').equals("3 200 tr/min"), "216 régime : " + find(a, "REGIMEMOTEUR").text);
        check(Math.abs(find(a, "TENSIONBATT").value - 14.0) < 1e-9 && find(a, "TENSIONBATT").text.equals("14,0 V"), "216 batterie : " + find(a, "TENSIONBATT").text);
        check(find(a, "REGIMEMOTEUR").label.equals("Régime moteur"), "libellé : " + find(a, "REGIMEMOTEUR").label);
        // Même trame, décodeur de consommation existant : même régime.
        Map<String, Double> conso = EngineFrameDecoder.decode(216, frame(0xc0, 24, 2, 100, 3, 140));
        check(!conso.containsKey("rpm") || conso.get("rpm") == 3200, "cohérence avec EngineFrameDecoder : " + conso);

        // 2.0 4.8P (CAL97, fiches de _TRAMEC0) : régime ×32 (position 7), temps d'injection ×0,39 (position 11), eau brut − 40 (C3).
        List<EngineMeasures.Measure> b = EngineMeasures.decode(97, frame(0xc0, 21, 2, 25, 6, 10));
        check(find(b, "REGIMEMOTEUR").value == 800 && Math.abs(find(b, "TEMPSINJECTION").value - 3.9) < 1e-6, "97 : " + find(b, "TEMPSINJECTION").value);
        List<EngineMeasures.Measure> c3 = EngineMeasures.decode(97, frame(0xc3, 24, 9, 130));
        check(find(c3, "TEMPERATUREEAU").value == 90 && find(c3, "TEMPERATUREEAU").unit.equals("°C"), "97 eau : " + find(c3, "TEMPERATUREEAU").text);

        // V6 ME7.4.6 (CAL184, enregistrement 0x9a de sa propre table) : régime ×40.
        List<EngineMeasures.Measure> v6 = EngineMeasures.decode(184, frame(0xc0, 24, 2, 20));
        check(find(v6, "REGIMEMOTEUR").value == 800, "184 régime : " + find(v6, "REGIMEMOTEUR").value);

        // HDi EDC15C2 (CAL207, conversion brut × facteur) : pression rail ×7,843 ; mise à 0 quand le régime vaut 0.
        List<EngineMeasures.Measure> h = EngineMeasures.decode(207, frame(0xc8, 22, 2, 25, 3, 100));
        check(Math.abs(find(h, "PRESSIONCARBURANT").value - 784.314) < 0.01, "207 rail : " + find(h, "PRESSIONCARBURANT").value);
        List<EngineMeasures.Measure> h0 = EngineMeasures.decode(207, frame(0xc8, 22, 2, 0, 3, 100));
        check(find(h0, "PRESSIONCARBURANT").value == 0, "207 rail moteur arrêté : " + find(h0, "PRESSIONCARBURANT").value);

        // Rapport engagé : libellés en clair de la base PP2000 (DISCVAL), seulement pour les valeurs qui en ont un.
        List<EngineMeasures.Measure> g216 = EngineMeasures.decode(216, frame(0xc4, 24, 22, 3));
        check(find(g216, "RAPPORTBOITE").text.equals("3eme") && find(g216, "RAPPORTBOITE").label.equals("Rapport de boîte de vitesses"), "216 rapport : " + find(g216, "RAPPORTBOITE").text + " / " + find(g216, "RAPPORTBOITE").label);
        // Thésaurus PP2000 (paquet Codex du 06/12) : 0 = neutre, 7 et 9 = recul sur le 4MP2 ; 0 = point mort, 7 = marche arrière sur l'EDC15C2.
        check(find(EngineMeasures.decode(216, frame(0xc4, 24, 22, 0)), "RAPPORTBOITE").text.equals("neutre"), "216 code 0 : neutre");
        check(find(EngineMeasures.decode(216, frame(0xc4, 24, 22, 9)), "RAPPORTBOITE").text.equals("recul"), "216 code 9 : recul");
        check(find(EngineMeasures.decode(207, frame(0xc4, 24, 22, 7)), "RAPPORTBV").text.equals("marche arrière"), "207 code 7 : marche arrière");
        check(find(EngineMeasures.decode(184, frame(0xc4, 24, 22, 1)), "RAPPORT_DE_BOITE").text.equals("1er / marche arrière"), "184 code 1");
        // États, unités et libellés du thésaurus ; pas de libellé discret quand la valeur est convertie (batterie 255 = invalide).
        check(find(EngineMeasures.decode(216, frame(0xc3, 24, 17, 1)), "ETATCANISTER").text.equals("active"), "216 canister actif");
        check(find(EngineMeasures.decode(207, frame(0xc7, 24, 2, 25, 13, 1)), "CONTACTFREIN").text.equals("Actif"), "207 frein");
        EngineMeasures.Measure rail = find(EngineMeasures.decode(207, frame(0xc8, 22, 2, 25, 3, 100)), "PRESSIONCARBURANT");
        check(rail.unit.equals("bar") && rail.label.equals("Pression carburant mesurée") && rail.text.equals("784 bar"), "207 rail : " + rail.text + " / " + rail.label);
        EngineMeasures.Measure debit = find(EngineMeasures.decode(207, frame(0xc8, 22, 2, 25, 12, 128)), "CORRECTIONDEBITINJ1");
        check(debit.unit.equals("mm³/coup") && Math.abs(debit.value - 0.039) < 0.001 && debit.label.equals("Correction débit injecteur 1"), "207 correction : " + debit.text);
        check(!find(EngineMeasures.decode(207, frame(0xc7, 24, 2, 25, 3, 255)), "TENSIONBATTERIE").text.contains("invalide"), "207 batterie convertie : pas de libellé discret");
        check(find(EngineMeasures.decode(216, frame(0xc0, 24, 2, 25, 8, 2)), "POSITIONPAPILLON").text.equals("mi-course"), "216 papillon");
        // Aides PP2000 (PARAIDE) : repères constructeur ; deux versions du 4MP2 (ralenti 700 ou 750 tr/min).
        check(EngineMeasures.help(207, "POSITIONPEDALE").equals("pied levé : 6.25% - pied à fond 87.5%"), "aide pédale HDi : " + EngineMeasures.help(207, "POSITIONPEDALE"));
        check(EngineMeasures.help(207, "PRESSIONCARBURANT").startsWith("ralenti à chaud : mini = 213 ; maxi = 243"), "aide rail HDi");
        check(EngineMeasures.help(216, "AVANCEALL").contains("Version 2 : ralenti 750 tr/min"), "aide avance 2.2i");
        check(EngineMeasures.help(184, "REGIMEMOTEUR").equals("au ralenti : compris entre 600 et 800 tr/min"), "aide régime V6 210");
        check(EngineMeasures.help(216, "INEXISTANT") == null, "pas d'aide inventée");
        check(find(EngineMeasures.decode(184, frame(0xc4, 24, 22, 131)), "RAPPORT_DE_BOITE").text.equals("3ème"), "184 rapport 131");
        check(find(EngineMeasures.decode(207, frame(0xc4, 24, 22, 4)), "RAPPORTBV").text.equals("4"), "207 rapport");
        check(find(EngineMeasures.decode(97, frame(0xc3, 24, 22, 3)), "RAPPORT").text.equals("3"), "97 : libellés au thésaurus, valeur seule");

        // Trame inconnue, réponse négative, trame trop courte : rien d'inventé.
        check(EngineMeasures.decode(216, frame(0xc9, 24)).isEmpty(), "trame inconnue");
        check(EngineMeasures.decode(216, new byte[]{0x7f, 0x21, 0x12}).isEmpty(), "réponse négative");
        check(EngineMeasures.decode(216, frame(0xc0, 4, 2, 100)).size() == 2, "trame courte : seulement les octets présents");

        // Libellés : nom PSA gardé tel quel dès qu'un morceau est inconnu (APP, KFU…).
        check(EngineMeasures.label("ETATAPPEVEGR").equals("ETATAPPEVEGR"), "APP inconnu");
        check(EngineMeasures.label("MOTEURPASAPAS").equals("Moteur pas à pas"), EngineMeasures.label("MOTEURPASAPAS"));
        check(EngineMeasures.label("TEMPSINJECTION").equals("Temps injection"), EngineMeasures.label("TEMPSINJECTION"));
        String text = EngineMeasures.format(216, frame(0xc0, 24, 2, 100, 3, 140));
        System.out.println("EngineMeasuresTest OK · " + text.split("\n").length + " mesures sur la trame C0 du 2.2i\n" + text);
    }
}
