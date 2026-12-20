package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Bedrock (Geyser/Floodgate). У Bedrock немає ItemDisplay, тому меблів не видно (лише бар'єр).
 * Bedrock-гравцям (і тільки їм) на місці бар'єра надсилається підставний стан jigsaw;
 * мапінг Geyser custom_mappings/questglyphs_blocks.json малює його моделлю столу, шкатулки чи станції.
 * На сервері там і далі бар'єр, тож кліки й ламання працюють як завжди.
 */
final class Bedrock implements Listener {

    /** Модель меблі -> стан jigsaw (так само в tools/build_bedrock.py). */
    static final Map<String, String> FAKE = Map.ofEntries(
            Map.entry("glyph_table", "down_east"),
            Map.entry("casket", "down_north"),
            Map.entry("casket_charged", "down_south"),
            Map.entry("casket_radiant", "down_west"),
            Map.entry("concentrator", "up_east"),
            Map.entry("infuser", "up_north"),
            Map.entry("lightning_catcher", "up_south"),
            // Ритуальний Вівтар 2×2: чотири чверті моделі, по одній на блок (origin, +X, +Z, +X+Z)
            Map.entry("ritual_altar_00", "west_up"),
            Map.entry("ritual_altar_10", "east_up"),
            Map.entry("ritual_altar_01", "north_up"),
            Map.entry("ritual_altar_11", "south_up"));

    private final QuestGlyphs pl;
    private final Set<UUID> tracked = new HashSet<>();

    Bedrock(QuestGlyphs pl) {
        this.pl = pl;
    }

    void start() {
        for (World w : Bukkit.getWorlds()) {
            for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                track(d);
            }
        }
        Bukkit.getScheduler().runTaskTimer(pl, this::refreshAll, 40L, 40L);
    }

    private boolean enabled() {
        return pl.getConfig().getBoolean("bedrock.enabled", true);
    }

    boolean isBedrock(Player p) {
        if (!enabled()) {
            return false;
        }
        // Floodgate видає Bedrock-гравцям UUID, що починається з 00000000-0000-0000
        if (p.getUniqueId().getMostSignificantBits() == 0L) {
            return true;
        }
        String prefix = pl.getConfig().getString("bedrock.name-prefix", ".");
        return prefix != null && !prefix.isEmpty() && p.getName().startsWith(prefix);
    }

    void track(Entity en) {
        if (en instanceof ItemDisplay d && pl.furniture.kindOf(d) != null) {
            tracked.add(d.getUniqueId());
        }
    }

    void untrack(Entity en) {
        tracked.remove(en.getUniqueId());
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            track(en);
        }
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            tracked.remove(en.getUniqueId());
        }
    }

    private static BlockData jigsaw(String state) {
        try {
            return state == null ? null : Bukkit.createBlockData("minecraft:jigsaw[orientation=" + state + "]");
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private BlockData fakeOf(ItemDisplay d) {
        ItemStack it = d.getItemStack();
        String model = it != null && it.hasItemMeta() && it.getItemMeta().getItemModel() != null
                ? it.getItemMeta().getItemModel().getKey() : null;
        String state = model == null ? null : FAKE.get(model);
        if (state == null) {
            Furniture.Kind k = pl.furniture.kindOf(d);
            state = k == null ? null : FAKE.get(k.id);
        }
        if (state == null) {
            return null;
        }
        try {
            return Bukkit.createBlockData("minecraft:jigsaw[orientation=" + state + "]");
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void send(Player p, ItemDisplay d) {
        Furniture.Kind kind = pl.furniture.kindOf(d);
        if (kind != null && kind.big()) {
            String[] q = {"00", "10", "01", "11"};
            List<Block> foot = pl.furniture.footprint(d, kind);
            for (int i = 0; i < foot.size() && i < q.length; i++) {
                BlockData fake = jigsaw(FAKE.get(kind.id + "_" + q[i]));
                if (fake != null && foot.get(i).getType() == pl.furniture.base()) {
                    p.sendBlockChange(foot.get(i).getLocation(), fake);
                }
            }
            return;
        }
        Block b = Furniture.blockOf(d);
        if (b.getType() != pl.furniture.base()) {
            return;
        }
        BlockData fake = fakeOf(d);
        if (fake != null) {
            p.sendBlockChange(b.getLocation(), fake);
        }
    }

    /** Модель меблі змінилась (шкатулка наповнилась): одразу показати Bedrock-гравцям поруч. */
    void update(ItemDisplay d) {
        track(d);
        for (Player p : d.getWorld().getPlayers()) {
            if (isBedrock(p) && p.getLocation().distanceSquared(d.getLocation()) < 96 * 96) {
                send(p, d);
            }
        }
    }

    private void refresh(Player p) {
        if (!p.isOnline() || !isBedrock(p)) {
            return;
        }
        Location at = p.getLocation();
        for (UUID id : new ArrayList<>(tracked)) {
            Entity en = Bukkit.getEntity(id);
            if (!(en instanceof ItemDisplay d) || !d.isValid()) {
                tracked.remove(id);
                continue;
            }
            if (d.getWorld().equals(at.getWorld()) && d.getLocation().distanceSquared(at) < 64 * 64) {
                send(p, d);
            }
        }
    }

    private void refreshAll() {
        if (!enabled()) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            refresh(p);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> refresh(p), 40L);
    }

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> refresh(p), 20L);
    }

    /** Після кліку сервер шле клієнту справжній блок (бар'єр): повертаємо підставний. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onClick(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !isBedrock(e.getPlayer())) {
            return;
        }
        ItemDisplay d = pl.furniture.displayAt(b);
        if (d != null) {
            Player p = e.getPlayer();
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (d.isValid()) {
                    send(p, d);
                }
            }, 2L);
        }
    }
}
