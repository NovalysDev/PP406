package com.cockpit406.diagnostic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Affichage miroir par la passerelle PP406-LEXIA (08/12/2026) : « que l'affichage soit le même l'un comme l'autre,
 * un seul contrôle avec le premier connecté ». L'appareil qui commande la LEXIA envoie ce qu'il reçoit du moteur ;
 * la passerelle le relaie tel quel à l'autre appareil, qui l'affiche sans rien demander à la voiture.
 *
 * Messages texte courts (UTF-8) :
 *   I|référence           calculateur moteur identifié
 *   V|groupe|clé=valeur;… un échantillon décodé (mêmes clés que Mp70Decoder)
 *   F|code␟code…          défauts moteur lus (séparés par le caractère 0x1F)
 *   E                     lecture arrêtée sur l'appareil qui commande
 */
public final class GatewayMirror {
    public static final char IDENTIFIED = 'I', VALUES = 'V', FAULTS = 'F', ENDED = 'E';
    private static final char SEPARATOR = '\u001F';

    private GatewayMirror() {}

    public static String identified(String reference) { return "I|" + (reference == null ? "" : reference.replace('\n', ' ')); }

    public static String values(int group, Map<String, Double> decoded) {
        StringBuilder out = new StringBuilder(160).append("V|").append(group).append('|');
        boolean first = true;
        if (decoded != null) for (Map.Entry<String, Double> e : decoded.entrySet()) {
            String key = e.getKey(); Double value = e.getValue();
            if (key == null || key.equals("group") || value == null || value.isNaN() || value.isInfinite()
                || key.indexOf('=') >= 0 || key.indexOf(';') >= 0 || key.indexOf('|') >= 0) continue;
            if (!first) out.append(';');
            out.append(key).append('=').append(value.doubleValue());
            first = false;
        }
        return out.toString();
    }

    public static String faults(List<String> codes) {
        StringBuilder out = new StringBuilder("F|");
        if (codes != null) for (int i = 0; i < codes.size(); i++) {
            if (i > 0) out.append(SEPARATOR);
            String code = codes.get(i);
            out.append(code == null ? "" : code.replace(SEPARATOR, ' '));
        }
        return out.toString();
    }

    public static String ended() { return "E"; }

    /** Message reçu, décodé ; null s'il est illisible. */
    public static final class Frame {
        public final char kind;
        public final int group;
        public final String text;
        public final Map<String, Double> values;
        public final List<String> items;
        Frame(char kind, int group, String text, Map<String, Double> values, List<String> items) {
            this.kind = kind; this.group = group; this.text = text; this.values = values; this.items = items;
        }
    }

    public static Frame parse(String message) {
        if (message == null || message.isEmpty()) return null;
        char kind = message.charAt(0);
        if (kind == ENDED) return new Frame(kind, -1, "", Collections.<String, Double>emptyMap(), Collections.<String>emptyList());
        if (message.length() < 2 || message.charAt(1) != '|') return null;
        String body = message.substring(2);
        if (kind == IDENTIFIED) return new Frame(kind, -1, body, Collections.<String, Double>emptyMap(), Collections.<String>emptyList());
        if (kind == FAULTS) {
            List<String> codes = new ArrayList<>();
            if (!body.isEmpty()) for (String code : body.split(String.valueOf(SEPARATOR), -1)) codes.add(code);
            return new Frame(kind, -1, "", Collections.<String, Double>emptyMap(), codes);
        }
        if (kind == VALUES) {
            int bar = body.indexOf('|');
            if (bar <= 0) return null;
            int group;
            try { group = Integer.parseInt(body.substring(0, bar)); } catch (NumberFormatException e) { return null; }
            Map<String, Double> values = new LinkedHashMap<>();
            String list = body.substring(bar + 1);
            if (!list.isEmpty()) for (String pair : list.split(";")) {
                int eq = pair.indexOf('=');
                if (eq <= 0) continue;
                try { values.put(pair.substring(0, eq), Double.parseDouble(pair.substring(eq + 1))); }
                catch (NumberFormatException ignored) {}
            }
            return new Frame(kind, group, "", values, Collections.<String>emptyList());
        }
        return null;
    }
}
