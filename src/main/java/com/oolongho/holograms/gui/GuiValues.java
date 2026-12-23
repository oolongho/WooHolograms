package com.oolongho.holograms.gui;

import java.util.Arrays;

final class GuiValues {
    private GuiValues() {}

    static int page(int requested, int size, int limit) {
        return Math.clamp(requested, 0, Math.max(0, (size - 1) / limit));
    }

    static int integer(String text, int min, int max) {
        int value = Integer.parseInt(text.trim());
        if (value < min || value > max) throw new IllegalArgumentException();
        return value;
    }

    static double number(String text, double min, double max) {
        double value = Double.parseDouble(text);
        if (!Double.isFinite(value) || value < min || value > max) throw new IllegalArgumentException();
        return value;
    }

    static double[] vector(String text, int length, double min, double max) {
        String[] parts = text.trim().split("[\\s,]+");
        if (parts.length != length) throw new IllegalArgumentException();
        return Arrays.stream(parts).mapToDouble(part -> number(part, min, max)).toArray();
    }

    static int color(String text) {
        if (text.matches("#[0-9a-fA-F]{6}")) return Integer.parseInt(text.substring(1), 16);
        if (text.equalsIgnoreCase("reset")) return -1;
        var named = net.kyori.adventure.text.format.NamedTextColor.NAMES.value(text.toLowerCase(java.util.Locale.ROOT));
        if (named == null) throw new IllegalArgumentException();
        return named.value();
    }

    static String shortText(String text) {
        if (text == null) return "—";
        return text.length() > 54 && text.codePointCount(0, text.length()) > 54
                ? text.substring(0, text.offsetByCodePoints(0, 53)) + "…" : text;
    }
}
