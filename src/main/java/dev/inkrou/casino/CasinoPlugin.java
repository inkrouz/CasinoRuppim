package dev.inkrou.casino;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class CasinoPlugin extends JavaPlugin implements TabExecutor {
    public static final String ADMIN_PERM = "casino.admin";

    private Economy economy;
    private BetManager bets;
    private SignManager signs;
    private CasinoGui gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        bets = new BetManager(this);
        signs = new SignManager(this);
        gui = new CasinoGui(this);
        signs.load();

        getServer().getPluginManager().registerEvents(signs, this);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(bets, this);
        var cmd = getCommand("casino");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }

        // Экономика регистрируется после загрузки всех плагинов — подключаемся на первом тике.
        getServer().getScheduler().runTask(this, () -> {
            if (!hookEconomy()) {
                getLogger().severe("Экономика (LumiEconomy через Vault) не найдена! Ставки отключены.");
                return;
            }
            bets.refundLeftovers();
            bets.startExpiryTask();
        });
    }

    @Override
    public void onDisable() {
        if (bets != null) bets.refundAll("Сервер перезагружается");
    }

    private boolean hookEconomy() {
        List<RegisteredServiceProvider<Economy>> regs =
                new ArrayList<>(getServer().getServicesManager().getRegistrations(Economy.class));
        if (regs.isEmpty()) return false;
        for (RegisteredServiceProvider<Economy> r : regs) {
            if (r.getPlugin().getName().equalsIgnoreCase("LumiEconomy")) {
                economy = r.getProvider();
                getLogger().info("Подключена экономика: LumiEconomy");
                return true;
            }
        }
        economy = regs.get(0).getProvider();
        getLogger().info("LumiEconomy не найден как провайдер Vault, использую: " + economy.getName());
        return true;
    }

    // ───────── Экономика ─────────

    public boolean economyReady() {
        return economy != null;
    }

    public boolean has(OfflinePlayer p, double amount) {
        return economy != null && economy.has(p, amount);
    }

    public boolean withdraw(OfflinePlayer p, double amount) {
        if (economy == null || amount <= 0) return false;
        EconomyResponse r = economy.withdrawPlayer(p, amount);
        return r != null && r.transactionSuccess();
    }

    public boolean deposit(OfflinePlayer p, double amount) {
        if (economy == null || amount <= 0) return false;
        EconomyResponse r = economy.depositPlayer(p, amount);
        return r != null && r.transactionSuccess();
    }

    /** Возврат/выплата с повторными попытками, чтобы деньги никогда не терялись. */
    public void depositSafe(UUID uuid, double amount, String reason, int attempt) {
        OfflinePlayer op = Bukkit.getOfflinePlayer(uuid);
        if (deposit(op, amount)) return;
        if (attempt >= 5 || !isEnabled()) {
            getLogger().severe("НЕ УДАЛОСЬ выдать " + amount + " игроку " + uuid + " (" + reason + "). Выдайте вручную!");
            return;
        }
        getServer().getScheduler().runTaskLater(this, () -> depositSafe(uuid, amount, reason, attempt + 1), 40L);
    }

    public String symbol() {
        return getConfig().getString("currency-symbol", "$");
    }

    public BetManager bets() { return bets; }
    public SignManager signs() { return signs; }
    public CasinoGui gui() { return gui; }

    // ───────── Команда ─────────

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(ADMIN_PERM)) {
            sender.sendMessage(Txt.pre(Txt.c("У тебя нет прав на эту команду.", Txt.RED)));
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "set" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage("Только для игроков.");
                    return true;
                }
                gui.openAdmin(p);
            }
            case "cancel" -> {
                if (sender instanceof Player p && signs.cancelPlacement(p)) {
                    p.sendMessage(Txt.pre(Txt.c("Установка таблички отменена.", Txt.GRAY)));
                } else {
                    sender.sendMessage(Txt.pre(Txt.c("Ты сейчас ничего не ставишь.", Txt.GRAY)));
                }
            }
            case "reload" -> {
                reloadConfig();
                sender.sendMessage(Txt.pre(Txt.c("Конфиг перезагружен ✔", Txt.GREEN)));
            }
            default -> {
                sender.sendMessage(Txt.pre(Txt.c("♠ /casino set ", Txt.GOLD).append(Txt.c("— меню установки табличек", Txt.GRAY))));
                sender.sendMessage(Txt.pre(Txt.c("♥ /casino cancel ", Txt.GOLD).append(Txt.c("— отмена установки", Txt.GRAY))));
                sender.sendMessage(Txt.pre(Txt.c("♦ /casino reload ", Txt.GOLD).append(Txt.c("— перезагрузить конфиг", Txt.GRAY))));
            }
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(ADMIN_PERM) || args.length != 1) return List.of();
        List<String> out = new ArrayList<>();
        for (String s : List.of("set", "cancel", "reload")) {
            if (s.startsWith(args[0].toLowerCase())) out.add(s);
        }
        return out;
    }
}
