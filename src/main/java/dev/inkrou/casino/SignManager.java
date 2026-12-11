package dev.inkrou.casino;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.block.sign.Side;
import org.bukkit.block.sign.SignSide;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Установка, хранение и защита табличек казино. */
public final class SignManager implements Listener {
    private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.EAST, BlockFace.SOUTH, BlockFace.WEST};

    private final CasinoPlugin plugin;
    private final File file;
    private final Map<String, SignType> signs = new HashMap<>();
    private final Map<UUID, SignType> placing = new HashMap<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();

    public SignManager(CasinoPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "signs.yml");
    }

    // ───────── Хранение ─────────

    private static String key(Block b) {
        return b.getWorld().getUID() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    public void load() {
        signs.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String s : y.getStringList("signs")) {
            try {
                int i = s.lastIndexOf(';');
                signs.put(s.substring(0, i), SignType.valueOf(s.substring(i + 1)));
            } catch (Exception ignored) {
                plugin.getLogger().warning("Битая запись таблички: " + s);
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        List<String> list = new ArrayList<>();
        signs.forEach((k, v) -> list.add(k + ";" + v.name()));
        y.set("signs", list);
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Не удалось сохранить signs.yml: " + e.getMessage());
        }
    }

    public SignType typeAt(Block b) {
        SignType t = signs.get(key(b));
        if (t == null) return null;
        if (!b.getType().name().endsWith("_SIGN")) { // блок уже не табличка
            signs.remove(key(b));
            save();
            return null;
        }
        return t;
    }

    /** Блок — табличка казино или на нём держится табличка казино. */
    private boolean isProtected(Block b) {
        if (signs.isEmpty()) return false;
        if (signs.containsKey(key(b))) return true;
        for (BlockFace f : SIDES) {
            Block r = b.getRelative(f);
            if (signs.containsKey(key(r)) && r.getBlockData() instanceof WallSign ws && ws.getFacing() == f) return true;
        }
        Block up = b.getRelative(BlockFace.UP);
        return signs.containsKey(key(up)) && up.getBlockData() instanceof org.bukkit.block.data.type.Sign;
    }

    // ───────── Режим установки ─────────

    public void startPlacement(Player p, SignType type) {
        placing.put(p.getUniqueId(), type);
        p.sendMessage(Txt.pre(Txt.c("Выбрано: ", Txt.GRAY).append(type.title())));
        p.sendMessage(Txt.pre(Txt.c("➤ Нажми ", Txt.GRAY).append(Txt.b("ПКМ", Txt.GOLD))
                .append(Txt.c(" по блоку, куда поставить табличку. ", Txt.GRAY))
                .append(Txt.c("/casino cancel — отмена", Txt.DARK))));
    }

    public boolean cancelPlacement(Player p) {
        return placing.remove(p.getUniqueId()) != null;
    }

    private void place(Player p, PlayerInteractEvent e) {
        SignType type = placing.get(p.getUniqueId());
        if (type == null) return;
        if (!p.hasPermission(CasinoPlugin.ADMIN_PERM)) {
            placing.remove(p.getUniqueId());
            return;
        }
        Block clicked = e.getClickedBlock();
        BlockFace face = e.getBlockFace();
        if (clicked == null) return;
        if (face == BlockFace.DOWN || (face != BlockFace.UP && !isSide(face))) {
            p.sendMessage(Txt.pre(Txt.c("Нельзя ставить табличку на нижнюю грань.", Txt.RED)));
            return;
        }
        if (isProtected(clicked)) {
            p.sendMessage(Txt.pre(Txt.c("Здесь уже стоит табличка казино.", Txt.RED)));
            return;
        }
        if (!clicked.getType().isSolid()) {
            p.sendMessage(Txt.pre(Txt.c("Табличку можно поставить только на твёрдый блок.", Txt.RED)));
            return;
        }
        Block target = clicked.getRelative(face);
        if (!(target.getType().isAir() || (target.isReplaceable() && !target.isLiquid()))) {
            p.sendMessage(Txt.pre(Txt.c("Это место занято.", Txt.RED)));
            return;
        }

        BlockData data;
        if (face == BlockFace.UP) {
            org.bukkit.block.data.type.Sign sd = (org.bukkit.block.data.type.Sign) Bukkit.createBlockData(type.standing);
            sd.setRotation(p.getFacing().getOppositeFace());
            data = sd;
        } else {
            WallSign ws = (WallSign) Bukkit.createBlockData(type.wall);
            ws.setFacing(face);
            data = ws;
        }
        target.setBlockData(data, false);

        if (target.getState() instanceof org.bukkit.block.Sign sign) {
            for (Side side : Side.values()) {
                SignSide ss = sign.getSide(side);
                var lines = type.lines();
                for (int i = 0; i < 4; i++) ss.line(i, lines[i]);
                ss.setGlowingText(true);
            }
            sign.setWaxed(true); // защита от правки
            sign.update(true, false);
        }
        signs.put(key(target), type);
        save();
        placing.remove(p.getUniqueId());
        p.sendMessage(Txt.pre(Txt.c("Табличка установлена ✔ ", Txt.GREEN).append(type.title())));
    }

    private static boolean isSide(BlockFace f) {
        return f == BlockFace.NORTH || f == BlockFace.SOUTH || f == BlockFace.EAST || f == BlockFace.WEST;
    }

    // ───────── Взаимодействие ─────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (b == null) return;
        Player p = e.getPlayer();

        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && placing.containsKey(p.getUniqueId())) {
            e.setUseInteractedBlock(Event.Result.DENY);
            e.setUseItemInHand(Event.Result.DENY);
            place(p, e);
            return;
        }

        SignType type = typeAt(b);
        if (type == null) return;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return; // ЛКМ — только ломание (обрабатывается ниже)
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);

        long now = System.currentTimeMillis();
        Long last = cooldown.get(p.getUniqueId());
        if (last != null && now - last < 600) return;
        cooldown.put(p.getUniqueId(), now);

        if (!plugin.economyReady()) {
            p.sendMessage(Txt.pre(Txt.c("Экономика сейчас недоступна.", Txt.RED)));
            return;
        }
        switch (type) {
            case BET -> {
                if (plugin.bets().busy(p.getUniqueId())) {
                    p.sendMessage(Txt.pre(Txt.c(plugin.bets().hasIncoming(p.getUniqueId())
                            ? "Тебе уже кинули ставку — прими её или откажись."
                            : "У тебя уже есть активная ставка. Дождись результата.", Txt.RED)));
                    return;
                }
                plugin.gui().openBet(p);
            }
            case ACCEPT -> plugin.bets().accept(p);
            case DECLINE -> plugin.bets().decline(p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        placing.remove(e.getPlayer().getUniqueId());
        cooldown.remove(e.getPlayer().getUniqueId());
    }

    // ───────── Защита ─────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        Player p = e.getPlayer();
        if (signs.containsKey(key(b))) {
            if (p.hasPermission(CasinoPlugin.ADMIN_PERM)) {
                signs.remove(key(b));
                save();
                e.setDropItems(false);
                p.sendMessage(Txt.pre(Txt.c("Табличка казино удалена.", Txt.GRAY)));
            } else {
                e.setCancelled(true);
            }
            return;
        }
        if (isProtected(b)) {
            e.setCancelled(true);
            if (p.hasPermission(CasinoPlugin.ADMIN_PERM)) {
                p.sendMessage(Txt.pre(Txt.c("Сначала сломай табличку казино.", Txt.RED)));
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::isProtected);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::isProtected);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBurn(BlockBurnEvent e) {
        if (isProtected(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlow(BlockFromToEvent e) {
        if (isProtected(e.getToBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) if (isProtected(b)) { e.setCancelled(true); return; }
        if (isProtected(e.getBlock().getRelative(e.getDirection()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) if (isProtected(b)) { e.setCancelled(true); return; }
    }
}
