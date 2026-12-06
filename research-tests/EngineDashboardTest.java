import com.cockpit406.diagnostic.EngineDashboard;
import com.cockpit406.diagnostic.EngineMeasures;
import com.cockpit406.diagnostic.NeedleDial;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Compteurs et cases des autres moteurs : échelle du compte-tours par calculateur, cases, rapport. */
public final class EngineDashboardTest {
    private static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }

    private static byte[] frame(int id, int length, int... pairs) {
        byte[] out = new byte[length];
        out[0] = 0x61; out[1] = (byte) id;
        for (int i = 0; i < pairs.length; i += 2) out[pairs[i]] = (byte) pairs[i + 1];
        return out;
    }

    private static Map<String, EngineMeasures.Measure> named(int profile, byte[]... frames) {
        Map<String, EngineMeasures.Measure> map = new LinkedHashMap<>();
        for (byte[] f : frames) for (EngineMeasures.Measure m : EngineMeasures.decode(profile, f)) map.put(m.name, m);
        return map;
    }

    public static void main(String[] args) {
        // Échelles des combinés réels (photos du 06/12) : HDi 0–6 000 rouge à 5 000 ; 2.0 et 2.2i 0–7 000 rouge à 6 500 ; V6 ME7.4.6 comme le MP7.0.
        NeedleDial.Instrument hdi = EngineDashboard.rpmInstrument(207);
        check(hdi.maximum == 6000 && hdi.redStart == 5000 && hdi.rpm, "HDi : " + hdi);
        check(EngineDashboard.rpmInstrument(468) == hdi && EngineDashboard.rpmInstrument(168) == hdi, "autres HDi");
        check(NeedleDial.angle(hdi, 6000) == 405 && NeedleDial.angle(hdi, 3000) == 270, "aiguille HDi à mi-course à 3 000");
        check(NeedleDial.tickLabel(hdi, 6000).equals("6") && NeedleDial.tickLabel(hdi, 5000).equals("5"), "graduations HDi");
        NeedleDial.Instrument essence = EngineDashboard.rpmInstrument(216);
        check(essence.maximum == 7000 && essence.redStart == 6500 && essence.rpm, "2.2i EW12J4 : " + essence);
        check(EngineDashboard.rpmInstrument(97) == essence, "2.0 EW10J4 : même combiné");
        check(NeedleDial.tickLabel(essence, 7000).equals("7") && NeedleDial.tickLabel(essence, 6000).equals("6"), "graduations essence");
        check(EngineDashboard.scaleNote(216).contains("0–7 000") && EngineDashboard.scaleNote(207).contains("dès 5 000"), "notes d'échelle");
        check(EngineDashboard.rpmInstrument(184) == NeedleDial.Instrument.RPM && NeedleDial.Instrument.RPM.redStart == 6400, "V6 210 ch");
        check(!NeedleDial.Instrument.SPEED.rpm && NeedleDial.tickLabel(NeedleDial.Instrument.SPEED, 130).equals("130"), "vitesse inchangée");

        // 2.2i (216) : C0 (régime ×32, batterie) + C4 (vitesse, rapport 3) → compteurs, rapport, cases converties seulement.
        Map<String, EngineMeasures.Measure> a = named(216, frame(0xc4, 24, 20, 48, 22, 3), frame(0xc0, 24, 2, 100, 3, 140));
        check(EngineDashboard.rpm(a).value == 3200, "régime 216 : " + EngineDashboard.rpm(a).value);
        check(EngineDashboard.speed(a) != null, "vitesse 216");
        check("Rapport 3eme".equals(EngineDashboard.gearCaption(216, a)), "rapport 216 : " + EngineDashboard.gearCaption(216, a));
        List<EngineMeasures.Measure> cards = EngineDashboard.cards(a.values());
        check(!cards.isEmpty() && cards.size() <= EngineDashboard.MAX_CARDS, "cases 216 : " + cards.size());
        for (EngineMeasures.Measure m : cards) check(!m.raw && !m.name.startsWith("REGIME") && !m.name.startsWith("RAPPORT"), "case brute ou en double : " + m.name);
        boolean battery = false;
        for (EngineMeasures.Measure m : cards) battery |= m.label.equals("Tension batterie") && m.text.equals("14,0 V");
        check(battery, "case batterie 216");

        // HDi (207) : rapport « 4 » ; point mort et marche arrière par le thésaurus PP2000.
        check("Rapport 4".equals(EngineDashboard.gearCaption(207, named(207, frame(0xc4, 24, 22, 4)))), "rapport HDi");
        check("Point mort".equals(EngineDashboard.gearCaption(207, named(207, frame(0xc4, 24, 22, 0)))), "point mort HDi");
        check("Marche arrière".equals(EngineDashboard.gearCaption(207, named(207, frame(0xc4, 24, 22, 7)))), "marche arrière HDi");
        check("Neutre".equals(EngineDashboard.gearCaption(216, named(216, frame(0xc4, 24, 22, 0)))), "neutre 2.2i");
        check(EngineDashboard.gearCaption(184, named(184, frame(0xc4, 24, 22, 0))) == null, "184 inconnu(e) non affiché");
        // 2.0 4.8P : libellés du rapport au thésaurus → pas de rapport dans le compteur.
        check(EngineDashboard.gearCaption(97, named(97, frame(0xc3, 24, 22, 3))) == null, "rapport 97 non affiché");
        // V6 ME7.4.6 : vitesse sous le nom VITESSE_VEHICULE.
        Map<String, EngineMeasures.Measure> v6 = named(184, frame(0xc4, 24, 22, 131), frame(0xc0, 24, 2, 20));
        check(EngineDashboard.rpm(v6).value == 800 && "Rapport 3ème".equals(EngineDashboard.gearCaption(184, v6)), "V6 184");
        check(EngineDashboard.rpm(null) == null && EngineDashboard.cards(null).isEmpty(), "aucune mesure");

        // HDi (CAL207 _TRAMEC34345 : brut × 0,99608 − 40, push -0x28) : eau convertie pour l'alerte moteur froid, pédale en %.
        Map<String, EngineMeasures.Measure> h = named(207, frame(0xc3, 24, 2, 40, 9, 70, 11, 60), frame(0xc6, 24, 10, 102));
        EngineMeasures.Measure water = EngineDashboard.coolant(h);
        check(water != null && !water.raw && Math.abs(water.value - 29.73) < 0.01 && water.text.equals("30 °C"), "eau HDi : " + (water == null ? null : water.text));
        check(Math.abs(EngineDashboard.pedal(h).value - 40.0) < 0.01, "pédale HDi : " + EngineDashboard.pedal(h).value);
        check(EngineDashboard.diesel(207) && EngineDashboard.diesel(468) && !EngineDashboard.diesel(216) && !EngineDashboard.diesel(184), "diesel ou essence");
        check(EngineDashboard.coolant(a) == null || !EngineDashboard.coolant(a).raw, "eau jamais brute");

        // HDi EDC15C2 CAL168 : compteurs, eau pour l'alerte moteur froid, cases débit injecté et pression turbo corrigée.
        Map<String, EngineMeasures.Measure> h168 = named(168, frame(0xc7, 22, 2, 50, 3, 140, 11, 60),
            frame(0xc3, 22, 9, 70, 13, 60), frame(0xc8, 22, 3, 40, 5, 30));
        check(Math.abs(EngineDashboard.rpm(h168).value - 1606.27) < 0.01 && EngineDashboard.speed(h168).value == 60, "compteurs 168");
        check(Math.abs(EngineDashboard.coolant(h168).value - 29.73) < 0.01 && EngineDashboard.pedal(h168) == null, "eau 168, pas de pédale");
        boolean debit = false, turbo = false;
        for (EngineMeasures.Measure m : EngineDashboard.cards(h168.values())) { debit |= m.name.equals("DEBITINJECTE"); turbo |= m.name.equals("PRESSIONTURBOCOR"); }
        check(debit && turbo && EngineDashboard.rpmInstrument(168) == hdi, "cases et échelle HDi 168");
        System.out.println("EngineDashboardTest OK · HDi 0–6 000 (rouge 5 000), 2.0 et 2.2i 0–7 000 (rouge 6 500), " + cards.size() + " cases sur le 2.2i");
    }
}
