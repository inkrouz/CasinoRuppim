package dev.inkrou.casino;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.Locale;

/** Утилиты для красивого текста. */
public final class Txt {
    public static final TextColor GOLD = TextColor.color(0xFFD700);
    public static final TextColor GREEN = TextColor.color(0x55FF7F);
    public static final TextColor RED = TextColor.color(0xFF5555);
    public static final TextColor GRAY = TextColor.color(0xAAAAAA);
    public static final TextColor DARK = TextColor.color(0x555555);
    public static final TextColor WHITE = TextColor.color(0xFFFFFF);
    public static final TextColor AQUA = TextColor.color(0x55FFFF);
    public static final TextColor PURPLE = TextColor.color(0xC77DFF);

    public static final Component PREFIX = Component.text("✦ ", GOLD)
            .append(Component.text("Казино", GOLD).decorate(TextDecoration.BOLD))
            .append(Component.text(" ➤ ", DARK));

    private Txt() {}

    public static Component c(String s, TextColor color) {
        return Component.text(s, color);
    }

    public static Component b(String s, TextColor color) {
        return Component.text(s, color).decorate(TextDecoration.BOLD);
    }

    /** Текст для предметов (без курсива). */
    public static Component i(String s, TextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false);
    }

    public static Component ib(String s, TextColor color) {
        return Component.text(s, color).decoration(TextDecoration.ITALIC, false).decorate(TextDecoration.BOLD);
    }

    public static Component pre(Component body) {
        return PREFIX.append(body);
    }

    public static String money(long amount, String symbol) {
        String s = String.format(Locale.US, "%,d", amount).replace(',', ' ');
        return s + " " + symbol;
    }
}
