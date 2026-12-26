package com.buddyapps.safecircle;

import java.util.ArrayList;

/** Offense and conviction details summarized from one official state registry record page. */
final class RecordSummary {
    static final int MAX_ITEMS = 12;

    String sourceName = "";
    String sourceHost = "";
    String sourceUrl = "";
    /** Optional registry classification, e.g. "Tier 3", "Lifetime", "Level 2". */
    String classification = "";
    String note = "";
    /** False when this registry could not be summarized (bot check, script-only page, unknown layout). */
    boolean supported = true;
    String reason = "";
    int totalItems = 0;
    final ArrayList<Item> items = new ArrayList<>();

    boolean hasItems() {
        return supported && !items.isEmpty();
    }

    static final class Item {
        String title = "";
        String code = "";
        /** Optional subheading used when a registry splits offenses into sections. */
        String group = "";
        final ArrayList<String[]> rows = new ArrayList<>();

        void add(String label, String value) {
            if (label == null || value == null) return;
            label = label.trim();
            value = value.trim();
            if (label.isEmpty() || value.isEmpty()) return;
            for (String[] r : rows) {
                if (r[0].equalsIgnoreCase(label) && r[1].equalsIgnoreCase(value)) return;
            }
            rows.add(new String[]{label, value});
        }
    }

    /** Keeps the first MAX_ITEMS entries and records how many were listed in total. */
    void finishItems() {
        int total = 0;
        for (Item it : items) {
            if (!it.title.isEmpty() || !it.code.isEmpty() || !it.rows.isEmpty()) total++;
        }
        totalItems = total;
        int kept = 0;
        for (int i = 0; i < items.size(); i++) {
            Item it = items.get(i);
            if (it.title.isEmpty() && it.code.isEmpty() && it.rows.isEmpty()) {
                items.remove(i);
                i--;
                continue;
            }
            kept++;
            if (kept > MAX_ITEMS) {
                items.remove(i);
                i--;
            }
        }
        if (totalItems > items.size()) {
            String more = "+" + (totalItems - items.size()) + " more listed at the official record";
            note = (note == null || note.isEmpty()) ? more : note + " " + more;
        }
    }
}
