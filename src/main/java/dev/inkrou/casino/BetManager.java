package dev.inkrou.casino;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Вся логика ставок. Деньги отправителя замораживаются (снимаются) в момент отправки,
 * деньги принимающего — в момент принятия. Победитель получает весь банк.
 * Всё выполняется в главном потоке, ставка удаляется из памяти ДО выплаты — дюп невозможен.
 */
public final class BetManager implements Listener {
    public record Bet(UUID sender, UUID target, long amount, long expiresAt) {}

    private final CasinoPlugin plugin;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Bet> byTarget = new HashMap<>();
    private final Map<UUID, Bet> bySender = new HashMap<>();
    private final File pendingFile;

    public BetManager(CasinoPlugin plugin) {
        this.plugin = plugin;
        this.pendingFile = new File(plugin.getDataFolder(), "pending.yml");
    }

    // ───────── Конфиг ─────────

    public double radius() {
        return Math.max(1.0, plugin.getConfig().getDouble("radius", 6.0));
    }

    public List<Long> amounts() {
        Set<Long> set = new LinkedHashSet<>();
        for (long l : plugin.getConfig().getLongList("bet-amounts")) {
            if (l > 0) set.add(l);
            if (set.size() >= 9) break;
        }
        if (set.isEmpty()) set.add(100L);
        return new ArrayList<>(set);
    }

    private long expireMillis() {
        return Math.max(5, plugin.getConfig().getLong("expire-seconds", 60)) * 1000L;
    }

    private double commission() {
        return Math.min(100, Math.max(0, plugin.getConfig().getDouble("commission-percent", 0)));
    }

    // ───────── Состояние ─────────

    /** Игрок занят: либо кинул ставку, либо ему кинули. */
    public boolean busy(UUID id) {
        return byTarget.containsKey(id) || bySender.containsKey(id);
    }

    public boolean hasIncoming(UUID id) {
        return byTarget.containsKey(id);
    }

    // ───────── Кинуть ставку ─────────

    public void send(Player sender, Player target, long amount) {
        if (!plugin.economyReady()) {
            sender.sendMessage(Txt.pre(Txt.c("Экономика сейчас недоступна.", Txt.RED)));
            return;
        }
        if (sender.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(Txt.pre(Txt.c("Нельзя кинуть ставку самому себе.", Txt.RED)));
            return;
        }
        if (!target.isOnline() || !sender.isOnline()) return;
        if (!amounts().contains(amount)) {
            sender.sendMessage(Txt.pre(Txt.c("Недопустимая сумма ставки.", Txt.RED)));
            return;
        }
        if (busy(sender.getUniqueId())) {
            sender.sendMessage(Txt.pre(Txt.c("У тебя уже есть активная ставка. Дождись результата.", Txt.RED)));
            return;
        }
        if (busy(target.getUniqueId())) {
            sender.sendMessage(Txt.pre(Txt.c(target.getName(), Txt.GOLD)
                    .append(Txt.c(" уже участвует в ставке. Попробуй позже.", Txt.RED))));
            return;
        }
        if (!sender.getWorld().equals(target.getWorld())
                || sender.getLocation().distanceSquared(target.getLocation()) > radius() * radius()) {
            sender.sendMessage(Txt.pre(Txt.c("Игрок слишком далеко — он должен быть в радиусе "
                    + (int) radius() + " блоков.", Txt.RED)));
            return;
        }
        if (!plugin.has(sender, amount)) {
            sender.sendMessage(Txt.pre(Txt.c("Недостаточно средств для такой ставки.", Txt.RED)));
            return;
        }
        // Замораживаем деньги отправителя. Если не получилось — ставки нет.
        if (!plugin.withdraw(sender, amount)) {
            sender.sendMessage(Txt.pre(Txt.c("Не удалось списать средства.", Txt.RED)));
            return;
        }
        Bet bet = new Bet(sender.getUniqueId(), target.getUniqueId(), amount,
                System.currentTimeMillis() + expireMillis());
        bySender.put(bet.sender(), bet);
        byTarget.put(bet.target(), bet);
        savePending();

        String m = Txt.money(amount, plugin.symbol());
        sender.sendMessage(Txt.pre(Txt.c("Ты кинул ", Txt.GRAY)
                .append(Txt.b(target.getName(), Txt.GOLD))
                .append(Txt.c(" ставку на ", Txt.GRAY))
                .append(Txt.b(m, Txt.GREEN))));
        sender.playSound(sender.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);

        target.sendMessage(Txt.pre(Txt.b(sender.getName(), Txt.GOLD)
                .append(Txt.c(" вам кинул ставку на ", Txt.GRAY))
                .append(Txt.b(m, Txt.GREEN))));
        target.sendMessage(Txt.pre(Txt.c("♠ Подойди к табличке: ", Txt.GRAY)
                .append(Txt.b("✔ ПРИНЯТЬ", Txt.AQUA))
                .append(Txt.c(" или ", Txt.GRAY))
                .append(Txt.b("✖ ОТКАЗАТЬСЯ", Txt.RED))
                .append(Txt.c(" (" + (expireMillis() / 1000) + " сек.)", Txt.DARK))));
        target.playSound(target.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1f, 1.4f);
    }

    // ───────── Принять ставку ─────────

    public void accept(Player p) {
        Bet bet = byTarget.get(p.getUniqueId());
        if (bet == null) {
            p.sendMessage(Txt.pre(Txt.c("Тебе никто не кидал ставку.", Txt.RED)));
            return;
        }
        Player other = Bukkit.getPlayer(bet.sender());
        if (other == null || !other.isOnline()) {
            cancel(bet, "Соперник вышел из игры");
            return;
        }
        if (!plugin.has(p, bet.amount())) {
            p.sendMessage(Txt.pre(Txt.c("У тебя недостаточно средств, чтобы принять эту ставку.", Txt.RED)));
            return;
        }
        if (!plugin.withdraw(p, bet.amount())) {
            p.sendMessage(Txt.pre(Txt.c("Не удалось списать средства.", Txt.RED)));
            return;
        }
        // Ставка закрывается ДО выплаты — повторно принять/отменить её уже невозможно.
        remove(bet);

        boolean acceptorWins = random.nextBoolean();
        Player winner = acceptorWins ? p : other;
        Player loser = acceptorWins ? other : p;

        long pot = bet.amount() * 2;
        long fee = (long) Math.floor(pot * commission() / 100.0);
        long payout = pot - fee;
        long profit = payout - bet.amount();

        plugin.depositSafe(winner.getUniqueId(), payout, "выигрыш", 0);

        showResult(winner, true, profit);
        showResult(loser, false, bet.amount());
    }

    private void showResult(Player p, boolean win, long sum) {
        String m = Txt.money(sum, plugin.symbol());
        TextColor col = win ? Txt.GREEN : Txt.RED;
        String head = win ? "Ты выиграл!" : "Ты проиграл!";
        String sub = (win ? "+" : "-") + m;

        p.sendMessage(Component.empty());
        p.sendMessage(Txt.pre(Txt.b("♠ " + head + " ♠", col)));
        p.sendMessage(Txt.pre(Txt.b(sub, win ? Txt.GOLD : Txt.GRAY)));
        p.sendMessage(Component.empty());

        p.showTitle(Title.title(
                Txt.b(head, col),
                Txt.b(sub, win ? Txt.GOLD : Txt.GRAY),
                Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(700))));
        p.playSound(p.getLocation(), win ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ENTITY_VILLAGER_NO, 1f, 1f);
    }

    // ───────── Отказаться ─────────

    public void decline(Player p) {
        Bet bet = byTarget.get(p.getUniqueId());
        if (bet == null) {
            p.sendMessage(Txt.pre(Txt.c("Тебе никто не кидал ставку.", Txt.RED)));
            return;
        }
        remove(bet);
        plugin.depositSafe(bet.sender(), bet.amount(), "отказ от ставки", 0);
        String m = Txt.money(bet.amount(), plugin.symbol());
        p.sendMessage(Txt.pre(Txt.c("Ты отказался от ставки на ", Txt.GRAY).append(Txt.b(m, Txt.GOLD))
                .append(Txt.c(" ✖", Txt.RED))));
        Player s = Bukkit.getPlayer(bet.sender());
        if (s != null) {
            s.sendMessage(Txt.pre(Txt.b(p.getName(), Txt.GOLD)
                    .append(Txt.c(" отказался от твоей ставки. Деньги возвращены: ", Txt.GRAY))
                    .append(Txt.b(m, Txt.GREEN))));
        }
    }

    // ───────── Отмена / возвраты ─────────

    /** Отмена ставки с возвратом денег отправителю. */
    private void cancel(Bet bet, String reason) {
        if (!remove(bet)) return;
        plugin.depositSafe(bet.sender(), bet.amount(), reason, 0);
        String m = Txt.money(bet.amount(), plugin.symbol());
        Component msg = Txt.pre(Txt.c(reason + ". Ставка отменена, возвращено: ", Txt.GRAY).append(Txt.b(m, Txt.GREEN)));
        Player s = Bukkit.getPlayer(bet.sender());
        if (s != null) s.sendMessage(msg);
        Player t = Bukkit.getPlayer(bet.target());
        if (t != null) t.sendMessage(Txt.pre(Txt.c("Ставка отменена: " + reason + ".", Txt.GRAY)));
    }

    /** true — если ставка действительно была активна и удалена. */
    private boolean remove(Bet bet) {
        boolean a = bySender.remove(bet.sender(), bet);
        boolean b = byTarget.remove(bet.target(), bet);
        if (a || b) savePending();
        return a || b;
    }

    public void startExpiryTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Bet bet : new ArrayList<>(bySender.values())) {
                if (now >= bet.expiresAt()) cancel(bet, "Время ставки вышло");
            }
        }, 20L, 20L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        Bet a = bySender.get(id);
        if (a != null) cancel(a, "Игрок " + e.getPlayer().getName() + " вышел из игры");
        Bet b = byTarget.get(id);
        if (b != null) cancel(b, "Игрок " + e.getPlayer().getName() + " вышел из игры");
    }

    /** Возврат всех активных ставок (выключение плагина). */
    public void refundAll(String reason) {
        for (Bet bet : new ArrayList<>(bySender.values())) {
            if (remove(bet)) {
                if (plugin.economyReady()) plugin.deposit(Bukkit.getOfflinePlayer(bet.sender()), bet.amount());
            }
        }
        savePending();
    }

    // ───────── Сохранение незавершённых ставок (защита от потери денег при краше) ─────────

    private void savePending() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> list = new ArrayList<>();
        for (Bet b : bySender.values()) list.add(b.sender() + ";" + b.amount());
        y.set("pending", list);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(pendingFile);
        } catch (IOException ex) {
            plugin.getLogger().warning("Не удалось сохранить pending.yml: " + ex.getMessage());
        }
    }

    /** На старте возвращаем всё, что осталось после аварийного завершения. */
    public void refundLeftovers() {
        if (!pendingFile.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(pendingFile);
        List<String> list = y.getStringList("pending");
        // сначала очищаем файл, потом возвращаем — исключает двойную выплату
        YamlConfiguration empty = new YamlConfiguration();
        empty.set("pending", new ArrayList<String>());
        try {
            empty.save(pendingFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Не удалось очистить pending.yml, возврат пропущен: " + ex.getMessage());
            return;
        }
        for (String s : list) {
            try {
                String[] parts = s.split(";");
                plugin.depositSafe(UUID.fromString(parts[0]), Long.parseLong(parts[1]), "возврат после краша", 0);
                plugin.getLogger().info("Возвращена зависшая ставка " + parts[1] + " игроку " + parts[0]);
            } catch (Exception ex) {
                plugin.getLogger().warning("Битая запись pending: " + s);
            }
        }
    }
}
