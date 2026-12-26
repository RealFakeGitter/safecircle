package com.buddyapps.safecircle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Data model and parser for the official NSOPW search response. */
final class Registry {
    static final String API_URL = "https://nsopw-api.ojp.gov/nsopw/v5/v1.0/search";
    static final String NSOPW_URL = "https://www.nsopw.gov/search-public-sex-offender-registries";
    static final String NSOPW_HOME = "https://www.nsopw.gov/";
    static final int MAX_RESULTS = 1000;
    static final double EARTH_MI = 3958.7613;

    private Registry() {}

    static final class Loc {
        String type = "";
        String name = "";
        String street = "";
        String city = "";
        String county = "";
        String state = "";
        String zip = "";
        double lat = Double.NaN;
        double lng = Double.NaN;

        boolean hasGeo() {
            return !Double.isNaN(lat) && !Double.isNaN(lng)
                    && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180;
        }

        String typeLabel() {
            return Registry.typeLabel(type);
        }

        boolean isResidence() {
            return "Residence".equals(typeLabel());
        }

        String cityState() {
            StringBuilder sb = new StringBuilder();
            if (!city.isEmpty()) sb.append(titleCase(city));
            if (!state.isEmpty()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(state);
            }
            return sb.toString();
        }

        String line1() {
            return titleCaseAddress(street);
        }

        String line2() {
            StringBuilder sb = new StringBuilder();
            if (!city.isEmpty()) sb.append(titleCase(city));
            if (!state.isEmpty()) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(state);
            }
            if (!zip.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(zip);
            }
            return sb.toString();
        }
    }

    static final class Person {
        String given = "";
        String middle = "";
        String sur = "";
        String suffix = "";
        String gender = "";
        String jur = "";
        String uri = "";
        String imageUri = "";
        String dob = "";
        int age = -1;
        boolean absconder = false;
        int aliasCount = 0;
        ArrayList<String> aliases = new ArrayList<>();
        ArrayList<Loc> locations = new ArrayList<>();
        double nearestMi = Double.MAX_VALUE;
        Loc nearestLoc;

        String displayName() {
            StringBuilder sb = new StringBuilder();
            for (String p : new String[]{given, middle, sur, suffix}) {
                if (p != null && !p.isEmpty()) {
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(titleCase(p));
                }
            }
            if (sb.length() == 0) return "Name not listed";
            return sb.toString();
        }

        String genderLabel() {
            String g = gender == null ? "" : gender.trim().toLowerCase(Locale.US);
            if (g.equals("m") || g.equals("male")) return "Male";
            if (g.equals("f") || g.equals("female")) return "Female";
            if (g.isEmpty()) return "Gender not listed";
            return Character.toUpperCase(g.charAt(0)) + g.substring(1);
        }

        String ageLabel() {
            return age > 0 ? "Age " + age : "Age not listed";
        }

        /** "1964-11-08T00:00:00" -> "Nov 8, 1964"; returns "" when no date of birth is listed. */
        String dobLabel() {
            String raw = dob == null ? "" : dob.trim();
            if (raw.length() < 10) return "";
            try {
                String date = raw.substring(0, 10);
                java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
                in.setLenient(false);
                java.util.Date d = in.parse(date);
                if (d == null) return "";
                return new java.text.SimpleDateFormat("MMM d, yyyy", Locale.US).format(d);
            } catch (Exception e) {
                return "";
            }
        }

        Loc primaryLocation() {
            if (nearestLoc != null) return nearestLoc;
            for (Loc l : locations) {
                if (l.isResidence()) return l;
            }
            return locations.isEmpty() ? null : locations.get(0);
        }

        String locationSummary() {
            Loc l = primaryLocation();
            if (l == null) return "No location listed";
            String cs = l.cityState();
            int n = locations.size();
            if (cs.isEmpty()) {
                return n > 1 ? n + " registered locations" : "Location not listed";
            }
            return n > 1 ? cs + "  ·  +" + (n - 1) + " more" : cs;
        }

        boolean hasGeo() {
            for (Loc l : locations) if (l.hasGeo()) return true;
            return false;
        }

        String key() {
            if (uri != null && !uri.isEmpty()) return uri;
            Loc l = primaryLocation();
            return displayName() + "|" + jur + "|" + (l == null ? "" : l.line2());
        }

        JSONObject toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("given", given);
                o.put("middle", middle);
                o.put("sur", sur);
                o.put("suffix", suffix);
                o.put("gender", gender);
                o.put("jur", jur);
                o.put("uri", uri);
                o.put("imageUri", imageUri);
                o.put("dob", dob);
                o.put("age", age);
                o.put("absconder", absconder);
                o.put("aliasCount", aliasCount);
                JSONArray al = new JSONArray();
                for (String a : aliases) al.put(a);
                o.put("aliases", al);
                JSONArray ls = new JSONArray();
                for (Loc l : locations) {
                    JSONObject x = new JSONObject();
                    x.put("type", l.type);
                    x.put("name", l.name);
                    x.put("street", l.street);
                    x.put("city", l.city);
                    x.put("county", l.county);
                    x.put("state", l.state);
                    x.put("zip", l.zip);
                    if (!Double.isNaN(l.lat)) x.put("lat", l.lat);
                    if (!Double.isNaN(l.lng)) x.put("lng", l.lng);
                    ls.put(x);
                }
                o.put("locations", ls);
                return o;
            } catch (Exception e) {
                return new JSONObject();
            }
        }

        static Person fromJson(JSONObject o) {
            Person p = new Person();
            if (o == null) return p;
            p.given = o.optString("given", "");
            p.middle = o.optString("middle", "");
            p.sur = o.optString("sur", "");
            p.suffix = o.optString("suffix", "");
            p.gender = o.optString("gender", "");
            p.jur = o.optString("jur", "");
            p.uri = normalizeUri(o.optString("uri", ""));
            p.imageUri = PhotoLoader.normalizeUrl(o.optString("imageUri", ""));
            p.dob = o.optString("dob", "");
            p.age = o.optInt("age", -1);
            p.absconder = o.optBoolean("absconder", false);
            p.aliasCount = o.optInt("aliasCount", 0);
            JSONArray al = o.optJSONArray("aliases");
            if (al != null) {
                for (int i = 0; i < al.length(); i++) p.aliases.add(al.optString(i, ""));
            }
            JSONArray ls = o.optJSONArray("locations");
            if (ls != null) {
                for (int i = 0; i < ls.length(); i++) {
                    JSONObject x = ls.optJSONObject(i);
                    if (x == null) continue;
                    Loc l = new Loc();
                    l.type = x.optString("type", "");
                    l.name = x.optString("name", "");
                    l.street = x.optString("street", "");
                    l.city = x.optString("city", "");
                    l.county = x.optString("county", "");
                    l.state = x.optString("state", "");
                    l.zip = x.optString("zip", "");
                    if (x.has("lat") && !x.isNull("lat")) l.lat = x.optDouble("lat", Double.NaN);
                    if (x.has("lng") && !x.isNull("lng")) l.lng = x.optDouble("lng", Double.NaN);
                    p.locations.add(l);
                }
            }
            return p;
        }
    }

    static final class Result {
        final ArrayList<Person> people = new ArrayList<>();
        String warningText = "";
        boolean hasTooMany = false;
        boolean hasNoGeo = false;
        boolean truncated = false;
    }

    static Result parseSearch(String body, Double centerLat, Double centerLng) throws Exception {
        Result result = new Result();
        JSONObject root = new JSONObject(body);
        int status = root.optInt("statusCode", 200);
        if (status != 200) {
            throw new IllegalStateException(errorForStatus(status));
        }

        JSONArray js = root.optJSONArray("jurisdictionStatus");
        LinkedHashMap<String, List<String>> groups = new LinkedHashMap<>();
        if (js != null) {
            for (int i = 0; i < js.length(); i++) {
                JSONObject j = js.optJSONObject(i);
                if (j == null) continue;
                int code = j.optInt("statusCode", 200);
                if (code == 200) continue;
                String name = clean(j.optString("jurisdictionName", ""));
                if (name.isEmpty()) name = j.optString("jurisdictionId", "Unknown registry");
                if (code == 511) result.hasTooMany = true;
                if (code == 560) result.hasNoGeo = true;
                String key = String.valueOf(code);
                List<String> list = groups.get(key);
                if (list == null) {
                    list = new ArrayList<>();
                    groups.put(key, list);
                }
                if (!list.contains(name)) list.add(name);
            }
        }
        if (!groups.isEmpty()) {
            StringBuilder w = new StringBuilder();
            for (Map.Entry<String, List<String>> e : groups.entrySet()) {
                int code = 0;
                try { code = Integer.parseInt(e.getKey()); } catch (Exception ignored) {}
                if (w.length() > 0) w.append("\n\n");
                w.append(groupMessage(code, e.getValue()));
            }
            result.warningText = w.toString();
        }

        JSONArray offenders = root.optJSONArray("offenders");
        int n = offenders == null ? 0 : offenders.length();
        for (int i = 0; i < n; i++) {
            JSONObject o = offenders.optJSONObject(i);
            if (o == null) continue;
            if (result.people.size() >= MAX_RESULTS) {
                result.truncated = true;
                break;
            }
            Person p = parsePerson(o);
            if (centerLat != null && centerLng != null) {
                for (Loc l : p.locations) {
                    if (!l.hasGeo()) continue;
                    double d = haversineMi(centerLat, centerLng, l.lat, l.lng);
                    if (d < p.nearestMi) {
                        p.nearestMi = d;
                        p.nearestLoc = l;
                    }
                }
            }
            result.people.add(p);
        }

        if (centerLat != null && centerLng != null) {
            Collections.sort(result.people, new Comparator<Person>() {
                @Override public int compare(Person a, Person b) {
                    int c = Double.compare(a.nearestMi, b.nearestMi);
                    if (c != 0) return c;
                    return a.displayName().compareToIgnoreCase(b.displayName());
                }
            });
        } else {
            Collections.sort(result.people, new Comparator<Person>() {
                @Override public int compare(Person a, Person b) {
                    int c = a.sur.compareToIgnoreCase(b.sur);
                    if (c != 0) return c;
                    c = a.given.compareToIgnoreCase(b.given);
                    if (c != 0) return c;
                    return a.jur.compareToIgnoreCase(b.jur);
                }
            });
        }
        if (result.truncated) {
            String note = "Showing the first " + MAX_RESULTS + " results. Add a city or state to narrow the search.";
            result.warningText = result.warningText.isEmpty() ? note : result.warningText + "\n\n" + note;
        }
        return result;
    }

    private static Person parsePerson(JSONObject o) {
        Person p = new Person();
        JSONObject nm = o.optJSONObject("name");
        if (nm != null) {
            p.given = clean(nm.optString("givenName", ""));
            p.middle = clean(nm.optString("middleName", ""));
            p.sur = clean(nm.optString("surName", ""));
            p.suffix = clean(nm.optString("suffix", ""));
        }
        p.gender = clean(o.optString("gender", ""));
        p.jur = clean(o.optString("jurisdictionId", ""));
        p.uri = normalizeUri(clean(o.optString("offenderUri", "")));
        p.imageUri = PhotoLoader.normalizeUrl(clean(o.optString("imageUri", "")));
        p.dob = clean(o.optString("dob", ""));
        p.absconder = o.optBoolean("absconder", false);
        if (o.has("age") && !o.isNull("age")) p.age = o.optInt("age", -1);

        LinkedHashSet<String> aliases = new LinkedHashSet<>();
        JSONArray al = o.optJSONArray("aliases");
        if (al != null) {
            for (int i = 0; i < al.length(); i++) {
                JSONObject a = al.optJSONObject(i);
                if (a == null) continue;
                String s = joinName(clean(a.optString("givenName", "")), clean(a.optString("middleName", "")),
                        clean(a.optString("surName", "")), clean(a.optString("suffix", "")));
                if (!s.isEmpty() && !s.equalsIgnoreCase(p.displayName())) aliases.add(titleCase(s));
            }
        }
        p.aliasCount = aliases.size();
        for (String a : aliases) {
            if (p.aliases.size() >= 12) break;
            p.aliases.add(a);
        }

        JSONArray ls = o.optJSONArray("locations");
        if (ls != null) {
            for (int i = 0; i < ls.length(); i++) {
                JSONObject x = ls.optJSONObject(i);
                if (x == null) continue;
                Loc l = new Loc();
                l.type = clean(x.optString("type", ""));
                l.name = clean(x.optString("name", ""));
                l.street = clean(x.optString("streetAddress", ""));
                l.city = clean(x.optString("city", ""));
                l.county = clean(x.optString("county", ""));
                l.state = clean(x.optString("state", ""));
                l.zip = clean(x.optString("zipCode", ""));
                if (x.has("latitude") && !x.isNull("latitude")) l.lat = x.optDouble("latitude", Double.NaN);
                if (x.has("longitude") && !x.isNull("longitude")) l.lng = x.optDouble("longitude", Double.NaN);
                // Keep entries that say something useful.
                if (!l.street.isEmpty() || !l.city.isEmpty() || !l.state.isEmpty() || l.hasGeo()) {
                    p.locations.add(l);
                }
            }
        }
        return p;
    }

    private static String groupMessage(int code, List<String> names) {
        String who = joinLimited(names, 6);
        switch (code) {
            case 511:
                return "Too many records to return: " + who + ". Narrow the search with a city or state, or try a smaller radius.";
            case 560:
                return "No map coordinates available: " + who + ".";
            case 507:
                return "Registry temporarily unavailable: " + who + ". Try again later or check that registry directly.";
            case 504:
                return "Registry timed out: " + who + ". Try again later.";
            case 500:
                return "Registry returned an error: " + who + ".";
            default:
                return "Registry issue (" + code + "): " + who + ".";
        }
    }

    static String errorForStatus(int code) {
        switch (code) {
            case 100: return "The registry rejected an empty search.";
            case 103: return "Enter both a first and last name.";
            case 109: return "The search contained characters the registry does not accept.";
            case 111: return "One of the fields is too long (50 characters maximum).";
            case 115: return "That state or territory filter was not accepted. Try All states.";
            case 429: return "NSOPW asked us to slow down. Wait about a minute and try again.";
            default: return "The registry returned an error (" + code + ").";
        }
    }

    private static String joinLimited(List<String> names, int max) {
        StringBuilder sb = new StringBuilder();
        int n = Math.min(max, names.size());
        for (int i = 0; i < n; i++) {
            if (i > 0) sb.append(", ");
            sb.append(names.get(i));
        }
        if (names.size() > max) sb.append(" and ").append(names.size() - max).append(" more");
        return sb.toString();
    }

    static String joinName(String given, String middle, String sur, String suffix) {
        StringBuilder sb = new StringBuilder();
        for (String part : new String[]{given, middle, sur, suffix}) {
            if (part != null && !part.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(part);
            }
        }
        return sb.toString();
    }

    static String clean(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.equalsIgnoreCase("null") || s.equalsIgnoreCase("undefined")) return "";
        return s;
    }

    /** Registries whose record pages only work over plain http (no valid https endpoint). */
    private static final String[] HTTP_ONLY_HOSTS = {
            "nvsexoffenders.gov", "kspsor.state.ky.us", "sor.csosa.net"
    };

    /**
     * Tidies an official record link from NSOPW: decodes stray HTML entities, trims it, encodes
     * spaces, and upgrades legacy http:// links to https:// except for the few registries that
     * only serve http (those hosts are allowed in res/xml/network_security_config.xml).
     */
    static String normalizeUri(String raw) {
        if (raw == null) return "";
        String u = raw.replace("&amp;", "&").replace("&#38;", "&").replace("&#x26;", "&").trim();
        if (u.startsWith("http://")) {
            String host = RecordParser.hostOf(u);
            boolean keepHttp = false;
            for (String h : HTTP_ONLY_HOSTS) {
                if (RecordParser.isHost(host, h)) {
                    keepHttp = true;
                    break;
                }
            }
            if (!keepHttp) u = "https://" + u.substring(7);
        }
        if (u.indexOf(' ') >= 0) u = u.replace(" ", "%20");
        return u;
    }

    static String titleCase(String s) {
        if (s == null || s.isEmpty()) return "";
        s = s.trim();
        // Keep already mixed-case names (e.g. "McAllen") readable; uppercase registry data is common.
        boolean hasLower = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLowerCase(c)) { hasLower = true; break; }
        }
        if (hasLower) return s;
        StringBuilder sb = new StringBuilder();
        boolean cap = true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) {
                sb.append(cap ? Character.toUpperCase(c) : Character.toLowerCase(c));
                cap = false;
            } else {
                sb.append(c);
                if (c != '\'' && c != '-') cap = true;
            }
        }
        return sb.toString();
    }

    /** Addresses are left close to how the registry publishes them, with state abbreviations intact. */
    static String titleCaseAddress(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.isEmpty()) return "";
        if (s.equalsIgnoreCase("ABSCONDED") || s.equalsIgnoreCase("TRANSIENT") || s.equalsIgnoreCase("HOMELESS")
                || s.equalsIgnoreCase("UNKNOWN") || s.equalsIgnoreCase("N/A")) {
            return titleCase(s);
        }
        return titleCase(s);
    }

    static String typeLabel(String t) {
        if (t == null) return "Registered location";
        String s = t.trim().toLowerCase(Locale.US);
        if (s.isEmpty()) return "Registered location";
        if (s.equals("r") || s.contains("resid") || s.equals("primary") || s.equals("home")) return "Residence";
        if (s.equals("e") || s.contains("employ") || s.contains("work")) return "Employment";
        if (s.equals("s") || s.contains("school") || s.contains("college") || s.contains("campus")) return "School";
        if (s.contains("abscond")) return "Absconded";
        if (s.equals("v") || s.contains("volunteer")) return "Volunteer";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static double haversineMi(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return EARTH_MI * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a)));
    }

    static String distanceLabel(double mi) {
        if (mi < 0.1) return "<0.1 mi";
        if (mi < 10) return String.format(Locale.US, "%.1f mi", mi);
        return Math.round(mi) + " mi";
    }

    static String radiusLabel(double mi) {
        if (Math.abs(mi - Math.round(mi)) < 0.01) return Math.round(mi) + " mi";
        return String.format(Locale.US, "%.1f mi", mi);
    }

    static final String[] STATE_NAMES = {
            "All states, territories & tribal", "Alabama", "Alaska", "Arizona", "Arkansas", "California",
            "Colorado", "Connecticut", "Delaware", "District of Columbia", "Florida", "Georgia", "Hawaii",
            "Idaho", "Illinois", "Indiana", "Iowa", "Kansas", "Kentucky", "Louisiana", "Maine", "Maryland",
            "Massachusetts", "Michigan", "Minnesota", "Mississippi", "Missouri", "Montana", "Nebraska",
            "Nevada", "New Hampshire", "New Jersey", "New Mexico", "New York", "North Carolina", "North Dakota",
            "Ohio", "Oklahoma", "Oregon", "Pennsylvania", "Rhode Island", "South Carolina", "South Dakota",
            "Tennessee", "Texas", "Utah", "Vermont", "Virginia", "Washington", "West Virginia", "Wisconsin",
            "Wyoming", "American Samoa", "Guam", "Northern Mariana Islands", "Puerto Rico", "U.S. Virgin Islands"
    };

    static final String[] STATE_CODES = {
            "", "AL", "AK", "AZ", "AR", "CA", "CO", "CT", "DE", "DC", "FL", "GA", "HI", "ID", "IL", "IN", "IA",
            "KS", "KY", "LA", "ME", "MD", "MA", "MI", "MN", "MS", "MO", "MT", "NE", "NV", "NH", "NJ", "NM", "NY",
            "NC", "ND", "OH", "OK", "OR", "PA", "RI", "SC", "SD", "TN", "TX", "UT", "VT", "VA", "WA", "WV", "WI",
            "WY", "AMERICANSAMOA", "GU", "CNMI", "PR", "USVI"
    };

    static String stateName(String code) {
        if (code == null) return "";
        for (int i = 0; i < STATE_CODES.length; i++) {
            if (STATE_CODES[i].equalsIgnoreCase(code)) return STATE_NAMES[i];
        }
        return code;
    }
}
