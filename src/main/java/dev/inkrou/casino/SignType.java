package dev.inkrou.casino;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;

/** Три типа табличек казино. */
public enum SignType {
    BET(Material.OAK_SIGN, Material.OAK_WALL_SIGN,
            "✦ ♠ ♥ ♦ ♣ ✦", Txt.GOLD,
            "КИНУТЬ", "СТАВКУ", Txt.GREEN),
    DECLINE(Material.CRIMSON_SIGN, Material.CRIMSON_WALL_SIGN,
            "✖ ━━━━━━ ✖", Txt.RED,
            "ОТКАЗАТЬСЯ", "ОТ ИГРЫ", Txt.RED),
    ACCEPT(Material.WARPED_SIGN, Material.WARPED_WALL_SIGN,
            "✔ ♦ ♥ ♦ ✔", Txt.AQUA,
            "ПРИНЯТЬ", "СТАВКУ", Txt.AQUA);

    public final Material standing;
    public final Material wall;
    private final String l1;
    private final TextColor c1;
    private final String l2;
    private final String l3;
    private final TextColor c2;

    SignType(Material standing, Material wall, String l1, TextColor c1, String l2, String l3, TextColor c2) {
        this.standing = standing;
        this.wall = wall;
        this.l1 = l1;
        this.c1 = c1;
        this.l2 = l2;
        this.l3 = l3;
        this.c2 = c2;
    }

    public Component[] lines() {
        return new Component[]{
                Component.text(l1, c1),
                Component.text(l2, c2).decorate(TextDecoration.BOLD),
                Component.text(l3, c2).decorate(TextDecoration.BOLD),
                Component.text("➤ ПКМ ◀", Txt.DARK)
        };
    }

    public Component title() {
        return switch (this) {
            case BET -> Txt.ib("✦ Кинуть ставку ✦", Txt.GREEN);
            case DECLINE -> Txt.ib("✖ Отказаться от игры ✖", Txt.RED);
            case ACCEPT -> Txt.ib("✔ Принять ставку ✔", Txt.AQUA);
        };
    }

    public java.util.List<Component> description() {
        return switch (this) {
            case BET -> java.util.List.of(
                    Txt.i("♠ Выбери игрока рядом и сумму,", Txt.GRAY),
                    Txt.i("♥ и брось ему вызов на удачу!", Txt.GRAY),
                    Component.empty(),
                    Txt.i("➤ Нажми, чтобы выбрать место", Txt.GOLD));
            case DECLINE -> java.util.List.of(
                    Txt.i("♣ Не хочешь рисковать?", Txt.GRAY),
                    Txt.i("♦ Откажись от ставки без потерь.", Txt.GRAY),
                    Component.empty(),
                    Txt.i("➤ Нажми, чтобы выбрать место", Txt.GOLD));
            case ACCEPT -> java.util.List.of(
                    Txt.i("♦ Прими вызов — удача решит всё!", Txt.GRAY),
                    Txt.i("♠ Победитель забирает банк.", Txt.GRAY),
                    Component.empty(),
                    Txt.i("➤ Нажми, чтобы выбрать место", Txt.GOLD));
        };
    }

    public Material itemMaterial() {
        return standing;
    }
}
