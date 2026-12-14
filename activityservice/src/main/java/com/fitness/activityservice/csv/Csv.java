package com.fitness.activityservice.csv;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC 4180 CSV: fields containing a comma, quote or line break are wrapped in
 * double quotes, and a quote inside is doubled ({@code "} becomes {@code ""}).
 *
 * <p>Hand-written on purpose - it is twenty lines - and it shows why {@code line.split(",")}
 * is wrong: a quoted field may contain commas.
 */
public final class Csv {

    private Csv() {
    }

    public static String escape(Object value) {
        if (value == null) {
            return "";
        }
        String text = value.toString();
        // Formula injection: a cell starting with = + - @ is executed by spreadsheet apps.
        if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0 && !isNumeric(text)) {
            text = "'" + text;
        }
        boolean needsQuotes = text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r");
        return needsQuotes ? "\"" + text.replace("\"", "\"\"") + "\"" : text;
    }

    public static String line(Object... values) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(escape(values[i]));
        }
        return out.toString();
    }

    /** Splits one line, honouring quoted fields. Multi-line quoted fields are not supported. */
    public static List<String> parse(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(field.toString().trim());
                field.setLength(0);
            } else {
                field.append(c);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Unterminated quoted field");
        }
        fields.add(field.toString().trim());
        return fields;
    }

    private static boolean isNumeric(String text) {
        try {
            Double.parseDouble(text);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
}
