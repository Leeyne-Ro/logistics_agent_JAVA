package com.leeyne.logistics.util;

import java.util.Locale;

public final class StoreDisplayCode {
    private static final String PREFIX = "FAFUST10389085405";

    private StoreDisplayCode() {
    }

    public static String format(long id) {
        return PREFIX + String.format(Locale.ROOT, "%04d", id);
    }

    public static Long parse(String code) {
        if (code == null || !code.startsWith(PREFIX)) {
            return null;
        }

        String suffix = code.substring(PREFIX.length());
        if (suffix.length() < 4 || suffix.length() > 19) {
            return null;
        }

        try {
            long id = Long.parseLong(suffix);
            if (id > 0 && format(id).equals(code)) {
                return id;
            }
        } catch (NumberFormatException e) {
            return null;
        }

        return null;
    }
}