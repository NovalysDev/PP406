package com.cockpit406.diagnostic;

import java.util.LinkedHashMap;
import java.util.Map;

/** CAL5 129..134 + COMMVEH Buf@get(int*,offset): little-endian words.
 * Temperatures are signed (two's complement) since 0.12.62: the Valeo frame read on 07/12/2026 at 8 h 04,
 * a frosty morning with 0 °C intake air on the MP7.0, carried 0xFFF1 for the outside temperature, i.e. -1.5 °C;
 * read unsigned it showed 6552.1 °C. Not yet compared with the car's own outside display.
 */
public final class ClimateDecoder {
    public static final String[][] SIGNALS={
        {"outside_c","Température extérieure","°C","1"},
        {"evaporator_c","Température évaporateur","°C","1"},
        {"climate_coolant_c","Température d’eau · clim","°C","1"},
        {"sunlight_raw","Ensoleillement","unité calculateur","0"},
        {"climate_speed_kmh","Vitesse · climatisation","km/h","0"},
        {"climate_battery_v","Tension · climatisation","V","1"}
    };
    public static Map<String,Double> decode(byte[] data){
        if(data==null||data.length!=24||data[0]!=0x11||data[1]!=1)throw new IllegalArgumentException("Groupe Valeo 1 non reconnu");
        Map<String,Double> values=new LinkedHashMap<>();
        values.put("outside_c",signedWord(data,4)/10.0);
        values.put("evaporator_c",signedWord(data,6)/10.0);
        values.put("climate_coolant_c",signedWord(data,8)/10.0);
        values.put("sunlight_raw",(double)word(data,10));
        values.put("climate_speed_kmh",(double)word(data,12));
        values.put("climate_battery_v",(data[14]&255)/10.0);
        return values;
    }
    private static int word(byte[] b,int offset){return (b[offset]&255)|((b[offset+1]&255)<<8);}
    /** Températures : sous zéro en complément à deux (0xFFF1 = -15 = -1,5 °C). */
    private static int signedWord(byte[] b,int offset){return (short)word(b,offset);}
    private ClimateDecoder(){}
}
