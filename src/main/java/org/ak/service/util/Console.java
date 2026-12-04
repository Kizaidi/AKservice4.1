package org.ak.service.util;

import java.util.Locale;

public final class Console {
    private static final int WIDTH = 78;

    private Console() {}

    public static void header(String title) {
        System.out.println();
        System.out.println("╔" + "═".repeat(WIDTH) + "╗");
        System.out.printf("║ %-76s ║%n", center(title, 76));
        System.out.println("╚" + "═".repeat(WIDTH) + "╝");
    }

    public static void section(String title) {
        System.out.println();
        System.out.println("┌" + "─".repeat(WIDTH) + "┐");
        System.out.printf("│ %-76s │%n", title);
        System.out.println("└" + "─".repeat(WIDTH) + "┘");
    }

    public static void ok(String format, Object... args) {
        System.out.printf(Locale.US, "  ✔ " + format + "%n", args);
    }

    public static void info(String format, Object... args) {
        System.out.printf(Locale.US, "  • " + format + "%n", args);
    }

    public static void warn(String format, Object... args) {
        System.out.printf(Locale.US, "  ⚠ " + format + "%n", args);
    }

    public static void error(String format, Object... args) {
        System.out.printf(Locale.US, "  ✖ " + format + "%n", args);
    }

    public static void row(String format, Object... args) {
        System.out.printf(Locale.US, "    " + format + "%n", args);
    }

    public static void kv(String key, Object value) {
        System.out.printf(Locale.US, "  %-32s : %s%n", key, value);
    }

    public static void separator() {
        System.out.println("  " + "─".repeat(WIDTH - 2));
    }

    public static void blank() {
        System.out.println();
    }

    private static String center(String s, int width) {
        if (s.length() >= width) return s;
        int pad = (width - s.length()) / 2;
        return " ".repeat(pad) + s + " ".repeat(width - s.length() - pad);
    }
}