package dev.inkrou.casino;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class CasinoGui implements Listener {
    private static final int[] ADMIN_SLOTS = {11, 13, 15};
    private static final SignType[] ADMIN_TYPES = {SignType.BET, SignType.DECLINE, SignType.ACCEPT};
    private static final int PLAYER_SLOTS = 36;
    private static final int AMOUNT_ROW = 45;

    private final CasinoPlugin plugin;

    public CasinoGui(CasinoPlugin plugin) {
        this.plugin = plugin;
    }

    // ───────── Holders ─────────

    private abstract static class Holder implements InventoryHolder {
        Inventory inv;
        @Override
        public @NotNull Inventory getInventory() { return inv; }
    }

    private static final class AdminHolder extends Holder {}

    private static final class BetHolder extends Holder {
        final Map<Integer, UUID> slotToPlayer = new HashMap<>();
        int selected = 0;
    }

    // ───────── Предметы ─────────

    private static ItemStack named(Material m, Component name, List<Component> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(name);
        if (lore != null) meta.lore(lore);
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ADDITIONAL_TOOLTIP);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack filler() {
        return named(Material.BLACK_STAINED_GLASS_PANE, Txt.i(" ", Txt.DARK), null);
    }

    // ───────── Админ-меню ─────────

    public void openAdmin(Player p) {
        AdminHolder h = new AdminHolder();
        Inventory inv = Bukkit.createInventory(h, 27, Txt.b("✦ Казино ♠ Настройка ✦", Txt.GOLD));
        h.inv = inv;
        for (int i = 0; i < 27; i++) inv.setItem(i, filler());
        for (int i = 0; i < 3; i++) {
            SignType t = ADMIN_TYPES[i];
            inv.setItem(ADMIN_SLOTS[i], named(t.itemMaterial(), t.title(), t.description()));
        }
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.2f);
    }

    // ───────── Меню ставки ─────────

    public void openBet(Player p) {
        BetHolder h = new BetHolder();
        Inventory inv = Bukkit.createInventory(h, 54, Txt.b("♠ Кинуть ставку ♥", Txt.GOLD));
        h.inv = inv;
        render(p, h);
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.2f);
    }

    private void render(Player viewer, BetHolder h) {
        Inventory inv = h.inv;
        inv.clear();
        h.slotToPlayer.clear();
        List<Long> amounts = plugin.bets().amounts();
        if (h.selected >= amounts.size()) h.selected = 0;
        String sym = plugin.symbol();

        // игроки рядом
        double r = plugin.bets().radius();
        int slot = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (slot >= PLAYER_SLOTS) break;
            if (t.getUniqueId().equals(viewer.getUniqueId())) continue;
            if (!t.getWorld().equals(viewer.getWorld())) continue;
            if (t.getLocation().distanceSquared(viewer.getLocation()) > r * r) continue;
            if (t.isDead() || t.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            if (plugin.bets().busy(t.getUniqueId())) continue;

            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(t);
            sm.displayName(Txt.ib("♠ " + t.getName(), Txt.GOLD));
            List<Component> lore = new ArrayList<>();
            lore.add(Txt.i("Ставка: ", Txt.GRAY).append(Txt.ib(Txt.money(amounts.get(h.selected), sym), Txt.GREEN)));
            lore.add(Component.empty());
            lore.add(Txt.i("➤ Нажми, чтобы кинуть ставку", Txt.AQUA));
            sm.lore(lore);
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            h.slotToPlayer.put(slot, t.getUniqueId());
            slot++;
        }
        if (h.slotToPlayer.isEmpty()) {
            inv.setItem(22, named(Material.BARRIER, Txt.ib("Рядом никого нет", Txt.RED), List.of(
                    Txt.i("Подойди к игроку ближе чем на " + (int) r + " блоков", Txt.GRAY),
                    Txt.i("и открой меню снова.", Txt.GRAY))));
        }

        // разделитель
        for (int i = 36; i < 45; i++) inv.setItem(i, filler());
        inv.setItem(40, named(Material.GOLD_INGOT, Txt.ib("✦ Выбрана ставка ✦", Txt.GOLD), List.of(
                Txt.ib(Txt.money(amounts.get(h.selected), sym), Txt.GREEN),
                Component.empty(),
                Txt.i("Выбери сумму ниже ↓", Txt.GRAY),
                Txt.i("и нажми на игрока выше ↑", Txt.GRAY))));

        // суммы
        int start = AMOUNT_ROW + (9 - amounts.size()) / 2;
        for (int i = 0; i < amounts.size(); i++) {
            boolean sel = i == h.selected;
            boolean can = plugin.has(viewer, amounts.get(i));
            Material m = sel ? Material.EMERALD : (can ? Material.GOLD_NUGGET : Material.IRON_NUGGET);
            ItemStack it = named(m,
                    Txt.ib((sel ? "✔ " : "♦ ") + Txt.money(amounts.get(i), sym), sel ? Txt.GREEN : (can ? Txt.GOLD : Txt.RED)),
                    List.of(sel ? Txt.i("Выбрано", Txt.GREEN)
                            : (can ? Txt.i("➤ Нажми, чтобы выбрать", Txt.GRAY) : Txt.i("Не хватает средств", Txt.RED))));
            if (sel) {
                ItemMeta meta = it.getItemMeta();
                meta.addEnchant(Enchantment.UNBREAKING, 1, true);
                it.setItemMeta(meta);
            }
            inv.setItem(start + i, it);
        }
        // заполняем пустые слоты нижнего ряда
        for (int i = AMOUNT_ROW; i < 54; i++) {
            if (inv.getItem(i) == null) inv.setItem(i, filler());
        }
    }

    // ───────── Клики ─────────

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;
        e.setCancelled(true); // ничего нельзя вынуть/положить/переложить
        if (e.getClickedInventory() != top) return;
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int slot = e.getRawSlot();

        if (holder instanceof AdminHolder) {
            if (!p.hasPermission(CasinoPlugin.ADMIN_PERM)) {
                p.closeInventory();
                return;
            }
            for (int i = 0; i < 3; i++) {
                if (ADMIN_SLOTS[i] == slot) {
                    p.closeInventory();
                    plugin.signs().startPlacement(p, ADMIN_TYPES[i]);
                    p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.3f);
                    return;
                }
            }
        } else if (holder instanceof BetHolder bh) {
            List<Long> amounts = plugin.bets().amounts();
            int start = AMOUNT_ROW + (9 - amounts.size()) / 2;
            if (slot >= start && slot < start + amounts.size()) {
                bh.selected = slot - start;
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1.3f);
                render(p, bh);
                return;
            }
            UUID targetId = bh.slotToPlayer.get(slot);
            if (targetId == null) return;
            Player target = Bukkit.getPlayer(targetId);
            p.closeInventory();
            if (target == null || !target.isOnline()) {
                p.sendMessage(Txt.pre(Txt.c("Игрок уже вышел.", Txt.RED)));
                return;
            }
            if (bh.selected < 0 || bh.selected >= amounts.size()) return;
            plugin.bets().send(p, target, amounts.get(bh.selected));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}
