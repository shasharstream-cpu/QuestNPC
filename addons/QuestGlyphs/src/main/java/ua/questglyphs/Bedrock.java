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
            // стани jigsaw скінчились, structure_block зайняв QuestTP: Стіл Заклинача - на repeating_command_block
            Map.entry("spell_table", "struct:down"),
            // Ритуальний Вівтар 2×2: чотири чверті моделі, по одній на блок (origin, +X, +Z, +X+Z)
            Map.entry("ritual_altar_00", "west_up"),
            Map.entry("ritual_altar_10", "east_up"),
            Map.entry("ritual_altar_01", "north_up"),
            Map.entry("ritual_altar_11", "south_up"));

    private final QuestGlyphs pl;
    private final Set<UUID> tracked = new HashSet<>();
    /** Підставні блоки грона для Bedrock: рідкісні стани нитки-розтяжки (верх, низ, верх світний, низ світний). */
    private static final BlockData[] CLUSTER = new BlockData[4];

    static {
        String[][] ens = {{"true", "true", "true"}, {"false", "true", "true"}, {"true", "false", "true"}, {"true", "true", "false"}};
        for (int i = 0; i < 4; i++) {
            CLUSTER[i] = Bukkit.createBlockData("minecraft:tripwire[attached=true,disarmed=true,east=" + ens[i][0] + ",north="
                    + ens[i][1] + ",powered=true,south=" + ens[i][2] + ",west=true]");
        }
    }

    /** Грона гліцинії (ItemDisplay) і де вони висять: Bedrock-гравцям там підставні блоки CLUSTER. */
    private final Map<UUID, Location> clusters = new java.util.HashMap<>();
    private boolean scanned;
    /** Предмети на Столі Заклинача й Вівтарі (ItemDisplay) -> їхній двійник-предмет, видимий лише Bedrock-гравцям. */
    private final Map<UUID, UUID> mirrors = new java.util.HashMap<>();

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
        if (en instanceof ItemDisplay d && d.getPersistentDataContainer().has(pl.keys.mirror, org.bukkit.persistence.PersistentDataType.BYTE)) {
            mirrors.putIfAbsent(d.getUniqueId(), null);
            return;
        }
        if (en instanceof ItemDisplay d && pl.furniture.kindOf(d) != null) {
            tracked.add(d.getUniqueId());
        } else if (en instanceof ItemDisplay d && pl.magic != null && pl.magic.wisteria != null && pl.magic.wisteria.isCluster(d)) {
            clusters.put(d.getUniqueId(), d.getLocation());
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

    /** Нове грона чи меблі з'явились у світі (виросло дерево, поставили стіл). */
    @EventHandler
    public void onAdd(com.destroystokyo.paper.event.entity.EntityAddToWorldEvent e) {
        track(e.getEntity());
        if (mirrors.containsKey(e.getEntity().getUniqueId())) {
            Bukkit.getScheduler().runTask(pl, this::syncMirrors);
            Bukkit.getScheduler().runTaskLater(pl, this::syncMirrors, 3L);
        }
    }

    @EventHandler
    public void onRemove(com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent e) {
        if (mirrors.containsKey(e.getEntity().getUniqueId())) {
            Bukkit.getScheduler().runTask(pl, this::syncMirrors);
        }
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            tracked.remove(en.getUniqueId());
            clusters.remove(en.getUniqueId());
        }
    }

    private static BlockData jigsaw(String state) {
        try {
            if (state == null) {
                return null;
            }
            return state.startsWith("struct:")
                    ? Bukkit.createBlockData("minecraft:repeating_command_block[conditional=true,facing=" + state.substring(7) + "]")
                    : Bukkit.createBlockData("minecraft:jigsaw[orientation=" + state + "]");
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
        return jigsaw(state);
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
        for (UUID id : new ArrayList<>(clusters.keySet())) {
            Location l = clusters.get(id);
            if (l == null || !at.getWorld().equals(l.getWorld()) || l.distanceSquared(at) > 48 * 48) {
                continue;
            }
            if (Bukkit.getEntity(id) instanceof ItemDisplay d && d.isValid()) {
                sendCluster(p, d);
            }
        }
    }

    /** Верхній і нижній блок грона (звичайне чи світне), лише в повітрі. */
    private void sendCluster(Player p, ItemDisplay d) {
        Block upper = d.getLocation().getBlock();
        Block lower = upper.getRelative(0, -1, 0);
        boolean glow = d.getBrightness() != null;
        if (upper.getType().isAir()) {
            p.sendBlockChange(upper.getLocation(), CLUSTER[glow ? 2 : 0]);
        }
        if (lower.getType().isAir()) {
            p.sendBlockChange(lower.getLocation(), CLUSTER[glow ? 3 : 1]);
        }
    }

    /** Зрізане грона зникло: Bedrock-гравцям повернути справжні блоки на його місці. */
    private void dropGoneClusters() {
        for (Map.Entry<UUID, Location> e : new ArrayList<>(clusters.entrySet())) {
            Location l = e.getValue();
            if (l.getWorld() == null || !l.getWorld().isChunkLoaded(l.getBlockX() >> 4, l.getBlockZ() >> 4)) {
                continue;
            }
            Entity en = Bukkit.getEntity(e.getKey());
            if (en != null && en.isValid()) {
                continue;
            }
            clusters.remove(e.getKey());
            Block upper = l.getBlock();
            for (Player p : l.getWorld().getPlayers()) {
                if (isBedrock(p) && p.getLocation().distanceSquared(l) < 96 * 96) {
                    p.sendBlockChange(upper.getLocation(), upper.getBlockData());
                    p.sendBlockChange(upper.getRelative(0, -1, 0).getLocation(), upper.getRelative(0, -1, 0).getBlockData());
                }
            }
        }
    }

    /** Двійники-предмети для дисплеїв на столі й вівтарі: створити, показати Bedrock-гравцям, прибрати зниклі. */
    private void syncMirrors() {
        for (Map.Entry<UUID, UUID> e : new ArrayList<>(mirrors.entrySet())) {
            Entity disp = Bukkit.getEntity(e.getKey());
            Entity twin = e.getValue() == null ? null : Bukkit.getEntity(e.getValue());
            if (!(disp instanceof ItemDisplay d) || !d.isValid()) {
                // дисплей прибрали (зняли предмет зі столу) або його чанк вивантажився
                if (twin != null) {
                    twin.remove();
                }
                mirrors.remove(e.getKey());
                continue;
            }
            if (twin == null || !twin.isValid()) {
                ItemStack show = d.getItemStack();
                if (show == null || show.isEmpty()) {
                    continue;
                }
                org.bukkit.entity.Item it = d.getWorld().dropItem(d.getLocation().add(0, -0.25, 0), show.clone(), x -> {
                    x.setVisibleByDefault(false);
                    x.setGravity(false);
                    x.setVelocity(new org.bukkit.util.Vector());
                    x.setCanPlayerPickup(false);
                    x.setCanMobPickup(false);
                    x.setUnlimitedLifetime(true);
                    x.setInvulnerable(true);
                    x.setPersistent(false);
                });
                mirrors.put(e.getKey(), it.getUniqueId());
                twin = it;
            }
            // предмет при появі отримує поштовх: прибиваємо його на місце над столом
            Location want = d.getLocation().add(0, -0.25, 0);
            if (twin.getLocation().distanceSquared(want) > 0.01) {
                twin.teleport(want);
            }
            twin.setVelocity(new org.bukkit.util.Vector());
            for (Player p : d.getWorld().getPlayers()) {
                if (isBedrock(p) && !p.canSee(twin)) {
                    p.showEntity(pl, twin);
                }
            }
        }
    }

    /** Для /glyphs bedrock: скільки меблів і грон відстежується і що надіслано гравцю зараз. */
    List<String> debug(Player p) {
        List<String> out = new ArrayList<>();
        out.add("&dBedrock: &7гравець " + p.getName() + " - " + (isBedrock(p) ? "&aBedrock" : "&cне Bedrock")
                + "&7, увімкнено: " + enabled());
        int near = 0;
        double best = Double.MAX_VALUE;
        for (Location l : clusters.values()) {
            if (p.getWorld().equals(l.getWorld())) {
                double d = l.distance(p.getLocation());
                best = Math.min(best, d);
                if (d < 48) {
                    near++;
                }
            }
        }
        out.add("&7Меблів: &f" + tracked.size() + "&7, грон: &f" + clusters.size() + "&7, поруч (48): &f" + near
                + (best < Double.MAX_VALUE ? "&7, найближче: &f" + (int) best + " бл." : ""));
        if (isBedrock(p)) {
            refresh(p);
            out.add("&7Підставні блоки надіслано заново.");
        }
        return out;
    }

    private void refreshAll() {
        if (!enabled()) {
            return;
        }
        if (!scanned && pl.magic != null && pl.magic.wisteria != null) {
            // грона, що вже стояли при старті (магія вмикається після Bedrock)
            scanned = true;
            for (World w : Bukkit.getWorlds()) {
                for (ItemDisplay d : w.getEntitiesByClass(ItemDisplay.class)) {
                    track(d);
                }
            }
        }
        dropGoneClusters();
        syncMirrors();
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
