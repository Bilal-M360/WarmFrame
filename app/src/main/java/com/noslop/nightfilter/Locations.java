package com.noslop.nightfilter;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns what you type (UK postcode, town/city, or "lat, lon") into coordinates.
 * UK postcodes and towns are looked up in a small built-in table, fully offline.
 * Only if that fails does it ask Android's own geocoder (a system service; the app
 * itself still has no location or internet permission).
 * Town-level accuracy is plenty: 20 miles shifts sunset by about a minute.
 */
final class Locations {

    static final class Place {
        final String label;
        final double lat, lon;
        Place(String label, double lat, double lon) { this.label = label; this.lat = lat; this.lon = lon; }
    }

    // Postcode area, main town, latitude, longitude
    private static final String TABLE =
            "AB,Aberdeen,57.15,-2.09;AL,St Albans,51.75,-0.34;B,Birmingham,52.48,-1.90;BA,Bath,51.38,-2.36;" +
            "BB,Blackburn,53.75,-2.48;BD,Bradford,53.79,-1.75;BH,Bournemouth,50.72,-1.88;BL,Bolton,53.58,-2.43;" +
            "BN,Brighton,50.82,-0.14;BR,Bromley,51.41,0.01;BS,Bristol,51.45,-2.59;BT,Belfast,54.60,-5.93;" +
            "CA,Carlisle,54.89,-2.93;CB,Cambridge,52.21,0.12;CF,Cardiff,51.48,-3.18;CH,Chester,53.19,-2.89;" +
            "CM,Chelmsford,51.74,0.47;CO,Colchester,51.89,0.90;CR,Croydon,51.37,-0.10;CT,Canterbury,51.28,1.08;" +
            "CV,Coventry,52.41,-1.51;CW,Crewe,53.10,-2.44;DA,Dartford,51.45,0.22;DD,Dundee,56.46,-2.97;" +
            "DE,Derby,52.92,-1.48;DG,Dumfries,55.07,-3.61;DH,Durham,54.78,-1.57;DL,Darlington,54.52,-1.55;" +
            "DN,Doncaster,53.52,-1.13;DT,Dorchester,50.71,-2.44;DY,Dudley,52.51,-2.08;E,London,51.53,-0.03;" +
            "EC,London,51.52,-0.09;EH,Edinburgh,55.95,-3.19;EN,Enfield,51.65,-0.08;EX,Exeter,50.72,-3.53;" +
            "FK,Falkirk,56.00,-3.78;FY,Blackpool,53.82,-3.05;G,Glasgow,55.86,-4.25;GL,Gloucester,51.86,-2.24;" +
            "GU,Guildford,51.24,-0.57;GY,Guernsey,49.45,-2.54;HA,Harrow,51.58,-0.34;HD,Huddersfield,53.65,-1.78;" +
            "HG,Harrogate,53.99,-1.54;HP,Hemel Hempstead,51.75,-0.47;HR,Hereford,52.06,-2.72;HS,Stornoway,58.21,-6.39;" +
            "HU,Hull,53.74,-0.33;HX,Halifax,53.72,-1.86;IG,Ilford,51.56,0.07;IM,Douglas,54.15,-4.48;" +
            "IP,Ipswich,52.06,1.16;IV,Inverness,57.48,-4.22;JE,Jersey,49.19,-2.11;KA,Kilmarnock,55.61,-4.50;" +
            "KT,Kingston upon Thames,51.41,-0.30;KW,Kirkwall,58.98,-2.96;KY,Kirkcaldy,56.11,-3.16;L,Liverpool,53.41,-2.98;" +
            "LA,Lancaster,54.05,-2.80;LD,Llandrindod Wells,52.24,-3.38;LE,Leicester,52.64,-1.13;LL,Llandudno,53.32,-3.83;" +
            "LN,Lincoln,53.23,-0.54;LS,Leeds,53.80,-1.55;LU,Luton,51.88,-0.42;M,Manchester,53.48,-2.24;" +
            "ME,Rochester,51.39,0.50;MK,Milton Keynes,52.04,-0.76;ML,Motherwell,55.79,-3.99;N,London,51.57,-0.11;" +
            "NE,Newcastle,54.98,-1.61;NG,Nottingham,52.95,-1.15;NN,Northampton,52.24,-0.90;NP,Newport,51.58,-3.00;" +
            "NR,Norwich,52.63,1.30;NW,London,51.55,-0.17;OL,Oldham,53.54,-2.12;OX,Oxford,51.75,-1.26;" +
            "PA,Paisley,55.85,-4.42;PE,Peterborough,52.57,-0.24;PH,Perth,56.40,-3.43;PL,Plymouth,50.38,-4.14;" +
            "PO,Portsmouth,50.82,-1.09;PR,Preston,53.76,-2.70;RG,Reading,51.45,-0.97;RH,Redhill,51.24,-0.17;" +
            "RM,Romford,51.58,0.18;S,Sheffield,53.38,-1.47;SA,Swansea,51.62,-3.94;SE,London,51.48,-0.06;" +
            "SG,Stevenage,51.90,-0.20;SK,Stockport,53.41,-2.16;SL,Slough,51.51,-0.59;SM,Sutton,51.36,-0.19;" +
            "SN,Swindon,51.56,-1.78;SO,Southampton,50.91,-1.40;SP,Salisbury,51.07,-1.79;SR,Sunderland,54.91,-1.38;" +
            "SS,Southend-on-Sea,51.54,0.71;ST,Stoke-on-Trent,53.00,-2.18;SW,London,51.46,-0.17;SY,Shrewsbury,52.71,-2.75;" +
            "TA,Taunton,51.02,-3.10;TD,Galashiels,55.62,-2.81;TF,Telford,52.68,-2.45;TN,Tonbridge,51.20,0.27;" +
            "TQ,Torquay,50.46,-3.53;TR,Truro,50.26,-5.05;TS,Middlesbrough,54.57,-1.23;TW,Twickenham,51.45,-0.33;" +
            "UB,Southall,51.51,-0.38;W,London,51.51,-0.20;WA,Warrington,53.39,-2.59;WC,London,51.52,-0.12;" +
            "WD,Watford,51.66,-0.40;WF,Wakefield,53.68,-1.50;WN,Wigan,53.55,-2.63;WR,Worcester,52.19,-2.22;" +
            "WS,Walsall,52.59,-1.98;WV,Wolverhampton,52.59,-2.13;YO,York,53.96,-1.08;ZE,Lerwick,60.15,-1.15";

    private static final Pattern COORDS = Pattern.compile("^\\s*(-?\\d+(?:\\.\\d+)?)\\s*[, ]\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");
    private static final Pattern POSTCODE = Pattern.compile("^([A-Z]{1,2})[0-9]");

    private Locations() {}

    /** Offline lookup. Returns null if not recognised. */
    static Place resolveOffline(String input) {
        if (input == null) return null;
        String s = input.trim();
        if (s.isEmpty()) return null;

        Matcher m = COORDS.matcher(s);
        if (m.matches()) {
            double lat = Double.parseDouble(m.group(1));
            double lon = Double.parseDouble(m.group(2));
            if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                return new Place(String.format(Locale.UK, "%.2f, %.2f", lat, lon), lat, lon);
            }
            return null;
        }

        String upper = s.toUpperCase(Locale.UK).replace(" ", "");
        Matcher pc = POSTCODE.matcher(upper);
        String[] rows = TABLE.split(";");
        if (pc.find()) {
            String area = pc.group(1);
            for (String row : rows) {
                String[] f = row.split(",");
                if (f[0].equals(area)) {
                    return new Place(f[1] + " (" + s.toUpperCase(Locale.UK) + ")",
                            Double.parseDouble(f[2]), Double.parseDouble(f[3]));
                }
            }
        }
        for (String row : rows) {
            String[] f = row.split(",");
            if (f[1].equalsIgnoreCase(s)) {
                return new Place(f[1], Double.parseDouble(f[2]), Double.parseDouble(f[3]));
            }
        }
        return null;
    }

    /** Fallback via Android's built-in geocoder. Blocking: call off the main thread. */
    @SuppressWarnings("deprecation")
    static Place resolveWithGeocoder(Context c, String input) {
        try {
            if (!Geocoder.isPresent()) return null;
            List<Address> list = new Geocoder(c, Locale.UK).getFromLocationName(input, 1);
            if (list == null || list.isEmpty()) return null;
            Address a = list.get(0);
            String label = a.getLocality() != null ? a.getLocality() : input.trim();
            return new Place(label, a.getLatitude(), a.getLongitude());
        } catch (Exception e) {
            return null;
        }
    }
}
