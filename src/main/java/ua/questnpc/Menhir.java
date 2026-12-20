package ua.questnpc;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * v0.24.0: Менгір відродження. Гравець клацає ПКМ по блоку-менгіру з платою в руці (типово 1 діамант)
 * і наступні N хвилин (типово 5) після смерті відроджується біля менгіра, не втрачаючи речей і досвіду.
 * Повторна плата біля того самого менгіра додає час.
 */
final class Menhir implements Listener {

    static final class Stone {
        String id;
        Location loc;
        int minutes = 5;
        Material cost = Material.DIAMOND;
        int amount = 1;
        /** Менгір з моделлю: два бар'єри (loc і loc+1) і ItemDisplay з моделлю questnpc:menhir. */
        boolean model;
        UUID display;
        /** 0.25: чекпоїнти менгіра. Прив'язаний гравець, проходячи поруч, відроджується вже біля останнього з них. */
        List<Location> cps = new ArrayList<>();
    }

    /** Стан jigsaw, який Bedrock-гравцям малюється моделлю менгіра (мапінг Geyser з пака QuestGlyphs). */
    private static final String BEDROCK_FAKE = "minecraft:jigsaw[orientation=up_west]";

    private record Bind(String stone, long until) {
    }

    private final QuestNPC pl;
    private final File file;
    final Map<String, Stone> stones = new LinkedHashMap<>();
    private final Map<UUID, Bind> binds = new HashMap<>();
    /** Гравці, чия смерть була «збережена» менгіром: при відродженні їх треба поставити біля нього. */
    private final Map<UUID, String> pending = new HashMap<>();
    private final Map<UUID, Long> hinted = new HashMap<>();
    private final Set<UUID> warned = new HashSet<>();
    /** Останній чекпоїнт, якого торкнувся прив'язаний гравець (лише для його поточного менгіра). */
    private final Map<UUID, Location> cpOf = new HashMap<>();
    private boolean dirty;
    private long tick;

    Menhir(QuestNPC plugin) {
        this.pl = plugin;
        this.file = new File(plugin.getDataFolder(), "menhirs.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickAll, 40L, 20L);
        hookGraves();
    }

    /**
     * AxGraves за замовчуванням забирає речі в могилу навіть при keepInventory (override-keep-inventory).
     * Тому для гравця, якого тримає менгір, скасовуємо його GravePreSpawnEvent: речі лишаються в інвентарі.
     * Підключення через рефлексію, без залежності при компіляції.
     */
    @SuppressWarnings("unchecked")
    private void hookGraves() {
        if (Bukkit.getPluginManager().getPlugin("AxGraves") == null) {
            return;
        }
        try {
            Class<?> c = Class.forName("com.artillexstudios.axgraves.api.events.GravePreSpawnEvent", true,
                Bukkit.getPluginManager().getPlugin("AxGraves").getClass().getClassLoader());
            java.lang.reflect.Method getPlayer = c.getMethod("getPlayer");
            Bukkit.getPluginManager().registerEvent((Class<? extends org.bukkit.event.Event>) c, this, EventPriority.HIGHEST, (l, ev) -> {
                if (!c.isInstance(ev) || !(ev instanceof org.bukkit.event.Cancellable cancel)) {
                    return;
                }
                try {
                    Object o = getPlayer.invoke(ev);
                    if (o instanceof Player p && pending.containsKey(p.getUniqueId())) {
                        cancel.setCancelled(true);
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }, pl, false);
            pl.getLogger().info("Менгір: AxGraves знайдено, могила не створюється, поки гравця тримає менгір.");
        } catch (ReflectiveOperationException | ClassCastException ex) {
            pl.getLogger().warning("Менгір: не вдалося підключитися до AxGraves (" + ex.getMessage() + "). Речі можуть потрапити в могилу.");
        }
    }

    void stop() {
        save();
    }

    // ============================================================ збереження

    private void load() {
        stones.clear();
        binds.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection cs = y.getConfigurationSection("menhirs");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                Location l = s == null ? null : s.getLocation("loc");
                if (l == null || l.getWorld() == null) {
                    continue;
                }
                Stone st = new Stone();
                st.id = id;
                st.loc = l;
                st.minutes = Math.max(1, s.getInt("minutes", 5));
                Material m = Material.matchMaterial(s.getString("cost", "DIAMOND"));
                st.cost = m == null || !m.isItem() ? Material.DIAMOND : m;
                st.amount = Math.max(1, s.getInt("amount", 1));
                st.model = s.getBoolean("model", false);
                try {
                    String du = s.getString("display");
                    st.display = du == null ? null : UUID.fromString(du);
                } catch (IllegalArgumentException ignored) {
                }
                for (Object o : s.getList("checkpoints", List.of())) {
                    if (o instanceof Location cl && cl.getWorld() != null) {
                        st.cps.add(cl);
                    }
                }
                stones.put(id, st);
            }
        }
        ConfigurationSection bs = y.getConfigurationSection("binds");
        long now = System.currentTimeMillis();
        if (bs != null) {
            for (String k : bs.getKeys(false)) {
                try {
                    String stone = bs.getString(k + ".stone", "");
                    long until = bs.getLong(k + ".until", 0L);
                    if (until > now && stones.containsKey(stone)) {
                        binds.put(UUID.fromString(k), new Bind(stone, until));
                        Location cl = bs.getLocation(k + ".cp");
                        if (cl != null && cl.getWorld() != null) {
                            cpOf.put(UUID.fromString(k), cl);
                        }
                    }
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Stone st : stones.values()) {
            String b = "menhirs." + st.id + ".";
            y.set(b + "loc", st.loc);
            y.set(b + "minutes", st.minutes);
            y.set(b + "cost", st.cost.name());
            y.set(b + "amount", st.amount);
            if (st.model) {
                y.set(b + "model", true);
                y.set(b + "display", st.display == null ? null : st.display.toString());
            }
            if (!st.cps.isEmpty()) {
                y.set(b + "checkpoints", st.cps);
            }
        }
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Bind> e : binds.entrySet()) {
            if (e.getValue().until() > now) {
                y.set("binds." + e.getKey() + ".stone", e.getValue().stone());
                y.set("binds." + e.getKey() + ".until", e.getValue().until());
                Location cl = cpOf.get(e.getKey());
                if (cl != null) {
                    y.set("binds." + e.getKey() + ".cp", cl);
                }
            }
        }
        try {
            y.save(file);
            dirty = false;
        } catch (IOException ex) {
            pl.getLogger().warning("Не вдалося зберегти menhirs.yml: " + ex.getMessage());
        }
    }

    // ============================================================ пошук

    private static boolean same(Location a, Location b) {
        return a.getWorld() != null && a.getWorld().equals(b.getWorld())
            && a.getBlockX() == b.getBlockX() && a.getBlockY() == b.getBlockY() && a.getBlockZ() == b.getBlockZ();
    }

    Stone at(Block b) {
        if (b == null) {
            return null;
        }
        Location l = b.getLocation();
        for (Stone st : stones.values()) {
            if (same(st.loc, l) || (st.model && same(st.loc.clone().add(0, 1, 0), l))) {
                return st;
            }
        }
        return null;
    }

    private Stone nearest(Location l, double max) {
        Stone best = null;
        double bd = max * max;
        for (Stone st : stones.values()) {
            if (!st.loc.getWorld().equals(l.getWorld())) {
                continue;
            }
            double d = st.loc.clone().add(0.5, 0.5, 0.5).distanceSquared(l);
            if (d <= bd) {
                bd = d;
                best = st;
            }
        }
        return best;
    }

    private Bind active(Player p) {
        Bind b = binds.get(p.getUniqueId());
        if (b == null) {
            return null;
        }
        if (b.until() <= System.currentTimeMillis() || !stones.containsKey(b.stone())) {
            binds.remove(p.getUniqueId());
            dirty = true;
            return null;
        }
        return b;
    }

    private static String costName(Stone st) {
        String n = st.cost == Material.DIAMOND ? "діамант" : st.cost.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return st.amount + " × " + n;
    }

    private static String left(long ms) {
        return QuestNPC.fmtDuration(Math.max(1L, (ms + 999L) / 1000L));
    }

    /** Безпечне місце над менгіром (або поруч), щоб гравець не застряг у блоці. */
    private static Location spawnSpot(Stone st) {
        Block base = st.loc.getBlock();
        int[][] offs = {{0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
        for (int dy = st.model ? 0 : 1; dy <= 3; dy++) {
            for (int[] o : offs) {
                if (st.model && o[0] == 0 && o[1] == 0) {
                    continue;
                }
                Block feet = base.getRelative(o[0], dy, o[1]);
                Block head = feet.getRelative(0, 1, 0);
                Block floor = feet.getRelative(0, -1, 0);
                if (feet.isPassable() && head.isPassable() && !feet.isLiquid() && (floor.getType().isSolid() || floor.equals(base))) {
                    return feet.getLocation().add(0.5, 0.0, 0.5);
                }
            }
        }
        return base.getLocation().add(0.5, 1.0, 0.5);
    }

    // ============================================================ гравці

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Stone st = at(e.getClickedBlock());
        if (st == null) {
            return;
        }
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (st.model && isBedrock(p)) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                try {
                    p.sendBlockChange(st.loc, Bukkit.createBlockData(BEDROCK_FAKE));
                } catch (IllegalArgumentException ignored) {
                }
            }, 2L);
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        Bind cur = active(p);
        if (hand.getType() != st.cost || hand.getAmount() < st.amount) {
            if (cur != null && cur.stone().equals(st.id)) {
                p.sendMessage(pl.text("&5Менгір тримає тебе ще &f" + left(cur.until() - System.currentTimeMillis())
                    + "&5. Дай ще &f" + costName(st) + "&5, щоб додати " + st.minutes + " хв."));
            } else {
                p.sendMessage(pl.text("&5&lМенгір відродження. &7Дай йому &f" + costName(st) + "&7 (ПКМ з ним у руці), і наступні &f"
                    + st.minutes + " хв&7 після смерті ти повернешся сюди з усіма речами."));
            }
            p.playSound(st.loc, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.6f, 0.8f);
            return;
        }
        if (!hand.isSimilar(new ItemStack(st.cost))) {
            p.sendMessage(pl.text("&cМенгір приймає лише звичайний " + costName(st) + "."));
            return;
        }
        hand.setAmount(hand.getAmount() - st.amount);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
        long now = System.currentTimeMillis();
        long base = cur != null && cur.stone().equals(st.id) ? cur.until() : now;
        long until = base + st.minutes * 60_000L;
        binds.put(p.getUniqueId(), new Bind(st.id, until));
        if (cur == null || !cur.stone().equals(st.id)) {
            cpOf.remove(p.getUniqueId());
        }
        warned.remove(p.getUniqueId());
        dirty = true;
        Location c = st.loc.clone().add(0.5, st.model ? 1.9 : 1.2, 0.5);
        p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, c, 40, 0.3, 0.6, 0.3, 0.2);
        p.getWorld().spawnParticle(Particle.ENCHANT, c, 60, 0.5, 0.8, 0.5, 0.6);
        p.playSound(st.loc, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 1f);
        p.playSound(st.loc, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 0.7f);
        if (cur != null && !cur.stone().equals(st.id)) {
            p.sendMessage(pl.text("&7Попередній менгір тебе відпустив."));
        }
        p.sendMessage(pl.text("&5&l✦ Менгір прийняв дар. &7Ще &f" + left(until - now) + "&7 смерть поверне тебе сюди, речі й досвід лишаться з тобою."));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player p = e.getEntity();
        Bind b = active(p);
        if (b == null) {
            return;
        }
        if (!e.getKeepInventory()) {
            e.setKeepInventory(true);
            e.getDrops().clear();
        }
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        pending.put(p.getUniqueId(), b.stone());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        String id = pending.remove(p.getUniqueId());
        Stone st = id == null ? null : stones.get(id);
        if (st == null) {
            return;
        }
        Location cp = cpOf.get(p.getUniqueId());
        boolean atCp = cp != null && st.cps.stream().anyMatch(x -> same(x, cp));
        Location spot = atCp ? cpSpot(cp) : spawnSpot(st);
        e.setRespawnLocation(spot);
        Bind b = binds.get(p.getUniqueId());
        long rest = b == null ? 0 : b.until() - System.currentTimeMillis();
        Bukkit.getScheduler().runTask(pl, () -> {
            if (!p.isOnline()) {
                return;
            }
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 60, 4, false, false, true));
            p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, p.getLocation().add(0, 1, 0), 60, 0.4, 0.8, 0.4, 0.05);
            p.playSound(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 1f, 1f);
            p.sendMessage(pl.text((atCp ? "&5Менгір повернув тебе до чекпоїнта." : "&5Менгір повернув тебе.") + (rest > 0 ? " &7Його сила триматиме ще &f" + left(rest) + "&7." : "")));
        });
    }

    private void tickAll() {
        tick++;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Bind b = binds.get(p.getUniqueId());
            if (b != null) {
                long rest = b.until() - now;
                if (rest <= 0 || !stones.containsKey(b.stone())) {
                    binds.remove(p.getUniqueId());
                    warned.remove(p.getUniqueId());
                    cpOf.remove(p.getUniqueId());
                    dirty = true;
                    p.sendMessage(pl.text("&5Сила менгіра згасла. &7Тепер смерть знову забирає речі."));
                    p.playSound(p.getLocation(), Sound.BLOCK_RESPAWN_ANCHOR_DEPLETE, 0.8f, 1f);
                } else if (rest <= 60_000L && warned.add(p.getUniqueId())) {
                    p.sendMessage(pl.text("&5Менгір тримає тебе ще &f" + left(rest) + "&5. Дай ще дар, щоб продовжити."));
                } else if (rest > 60_000L) {
                    warned.remove(p.getUniqueId());
                }
            }
            if (b != null && !p.isDead()) {
                touchCheckpoint(p, b);
            }
            Stone near = nearest(p.getLocation(), 4.5);
            if (near != null && (b == null || !b.stone().equals(near.id))) {
                Long last = hinted.get(p.getUniqueId());
                if (last == null || now - last > 30_000L) {
                    hinted.put(p.getUniqueId(), now);
                    p.sendActionBar(pl.text("&5Менгір відродження: &fПКМ з " + costName(near) + "&7 → " + near.minutes + " хв повернення сюди"));
                }
            }
        }
        // частинки над менгірами, біля яких є гравці
        for (Stone st : stones.values()) {
            World w = st.loc.getWorld();
            if (w == null || !w.isChunkLoaded(st.loc.getBlockX() >> 4, st.loc.getBlockZ() >> 4)) {
                continue;
            }
            Location c = st.loc.clone().add(0.5, st.model ? 2.0 : 1.3, 0.5);
            boolean seen = false;
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(c) < 32 * 32) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                continue;
            }
            w.spawnParticle(Particle.ENCHANT, c, 12, 0.35, 0.5, 0.35, 0.4);
            if (tick % 3 == 0) {
                w.spawnParticle(Particle.END_ROD, c.clone().add(0, 0.4, 0), 2, 0.2, 0.3, 0.2, 0.01);
            }
        }
        // чекпоїнти: тихе фіолетове полумʼя; свій (активний) - яскравіший стовпчик, видно лише власнику
        if (tick % 2 == 0) {
            for (Stone st : stones.values()) {
                for (Location cl : st.cps) {
                    World w = cl.getWorld();
                    if (w == null || !w.isChunkLoaded(cl.getBlockX() >> 4, cl.getBlockZ() >> 4)) {
                        continue;
                    }
                    Location c = cl.clone().add(0.5, 0.2, 0.5);
                    for (Player p : w.getPlayers()) {
                        if (p.getLocation().distanceSquared(c) > 24 * 24) {
                            continue;
                        }
                        Location mine = cpOf.get(p.getUniqueId());
                        Bind b = binds.get(p.getUniqueId());
                        if (mine != null && same(mine, cl)) {
                            p.spawnParticle(Particle.END_ROD, c.clone().add(0, 0.6, 0), 3, 0.05, 0.6, 0.05, 0.0);
                        } else if (b != null && b.stone().equals(st.id)) {
                            p.spawnParticle(Particle.SOUL_FIRE_FLAME, c, 4, 0.15, 0.25, 0.15, 0.01);
                        } else {
                            p.spawnParticle(Particle.WITCH, c, 2, 0.2, 0.2, 0.2, 0.0);
                        }
                    }
                }
            }
        }
        if (tick % 2 == 0) {
            sendFakes();
        }
        if (dirty && tick % 10 == 0) {
            save();
        }
    }

    // ============================================================ чекпоїнти

    private void touchCheckpoint(Player p, Bind b) {
        Stone st = stones.get(b.stone());
        if (st == null || st.cps.isEmpty()) {
            return;
        }
        Location pl0 = p.getLocation();
        for (Location cl : st.cps) {
            if (cl.getWorld() != pl0.getWorld() || cl.clone().add(0.5, 0, 0.5).distanceSquared(pl0) > 3.0 * 3.0) {
                continue;
            }
            Location cur = cpOf.get(p.getUniqueId());
            if (cur != null && same(cur, cl)) {
                return;
            }
            cpOf.put(p.getUniqueId(), cl);
            dirty = true;
            Location c = cl.clone().add(0.5, 1.0, 0.5);
            p.spawnParticle(Particle.TOTEM_OF_UNDYING, c, 25, 0.3, 0.6, 0.3, 0.15);
            p.playSound(c, Sound.BLOCK_RESPAWN_ANCHOR_SET_SPAWN, 0.7f, 1.4f);
            p.sendActionBar(pl.text("&5✦ Чекпоїнт менгіра &f" + st.id + "&5: тепер відродишся тут"));
            return;
        }
    }

    private static Location cpSpot(Location cl) {
        Block b = cl.getBlock();
        for (int dy = 0; dy <= 3; dy++) {
            Block feet = b.getRelative(0, dy, 0);
            if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable()) {
                Location l = feet.getLocation().add(0.5, 0, 0.5);
                l.setYaw(cl.getYaw());
                return l;
            }
        }
        return cl.clone().add(0.5, 1, 0.5);
    }

    // ============================================================ модель і Bedrock

    static boolean isBedrock(Player p) {
        return p.getUniqueId().getMostSignificantBits() == 0L || p.getName().startsWith(".");
    }

    private void sendFakes() {
        org.bukkit.block.data.BlockData fake;
        try {
            fake = Bukkit.createBlockData(BEDROCK_FAKE);
        } catch (IllegalArgumentException ex) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isBedrock(p)) {
                continue;
            }
            for (Stone st : stones.values()) {
                if (st.model && st.loc.getWorld().equals(p.getWorld()) && st.loc.distanceSquared(p.getLocation()) < 64 * 64
                    && st.loc.getBlock().getType() == Material.BARRIER) {
                    p.sendBlockChange(st.loc, fake);
                }
            }
        }
    }

    private org.bukkit.entity.ItemDisplay findDisplay(Stone st) {
        if (st.display != null && Bukkit.getEntity(st.display) instanceof org.bukkit.entity.ItemDisplay d && d.isValid()) {
            return d;
        }
        Location c = st.loc.clone().add(0.5, 0.5, 0.5);
        for (org.bukkit.entity.Entity en : c.getWorld().getNearbyEntities(c, 0.6, 0.6, 0.6)) {
            if (en instanceof org.bukkit.entity.ItemDisplay d && d.getPersistentDataContainer().has(displayKey(), org.bukkit.persistence.PersistentDataType.STRING)) {
                return d;
            }
        }
        return null;
    }

    private org.bukkit.NamespacedKey displayKey() {
        return new org.bukkit.NamespacedKey(pl, "menhir");
    }

    /** Ставить модель: бар'єри в loc і loc+1 та ItemDisplay з моделлю questnpc:menhir. */
    private void build(Stone st, float yaw) {
        Block base = st.loc.getBlock();
        base.setType(Material.BARRIER, false);
        base.getRelative(0, 1, 0).setType(Material.BARRIER, false);
        org.bukkit.entity.ItemDisplay old = findDisplay(st);
        if (old != null) {
            old.remove();
        }
        ItemStack it = new ItemStack(Material.PAPER);
        org.bukkit.inventory.meta.ItemMeta m = it.getItemMeta();
        m.setItemModel(new org.bukkit.NamespacedKey("questnpc", "menhir"));
        it.setItemMeta(m);
        Location c = st.loc.clone().add(0.5, 0.5, 0.5);
        org.bukkit.entity.ItemDisplay d = c.getWorld().spawn(c, org.bukkit.entity.ItemDisplay.class, x -> {
            x.setItemStack(it);
            x.setItemDisplayTransform(org.bukkit.entity.ItemDisplay.ItemDisplayTransform.NONE);
            x.setRotation(yaw, 0f);
            x.setPersistent(true);
            x.setViewRange(2.0f);
            x.getPersistentDataContainer().set(displayKey(), org.bukkit.persistence.PersistentDataType.STRING, st.id);
        });
        st.display = d.getUniqueId();
    }

    private void unbuild(Stone st) {
        org.bukkit.entity.ItemDisplay d = findDisplay(st);
        if (d != null) {
            d.remove();
        }
        for (int dy = 0; dy <= 1; dy++) {
            Block b = st.loc.getBlock().getRelative(0, dy, 0);
            if (b.getType() == Material.BARRIER) {
                b.setType(Material.AIR, false);
            }
        }
    }

    // ============================================================ захист блока

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (at(e.getBlock()) == null) {
            return;
        }
        e.setCancelled(true);
        if (e.getPlayer().hasPermission("questnpc.admin")) {
            e.getPlayer().sendMessage(pl.text("&7Це менгір. Прибрати його: &f/mizkoprav menhir remove&7 (дивлячись на нього)."));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> at(b) != null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> at(b) != null);
    }

    // ============================================================ команди адміна

    private static final String USAGE = "&d/mizkoprav menhir place [хвилини] [предмет] [кількість] &7- поставити менгір з моделлю на блок, на який дивишся"
        + "\n&d/mizkoprav menhir set [хвилини] [предмет] [кількість] &7- блок, на який дивишся, стає менгіром"
        + "\n&d/mizkoprav menhir remove &7- прибрати менгір, на який дивишся"
        + "\n&d/mizkoprav menhir list &7| &dtp <id> &7| &dclear <нік> &7- зняти прив'язку гравця"
        + "\n&d/mizkoprav menhir cp [id менгіра] &7- чекпоїнт там, де стоїш (без id - для найближчого менгіра)"
        + "\n&d/mizkoprav menhir cpremove &7- прибрати найближчий чекпоїнт (до 5 блоків) &7| &dcplist [id]";

    boolean admin(CommandSender s, String[] a) {
        String sub = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "set", "add" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Лише з гри.");
                    return true;
                }
                Block b = p.getTargetBlockExact(6);
                if (b == null || b.getType().isAir()) {
                    s.sendMessage(pl.text("&cПодивись на блок (до 6 блоків), який стане менгіром."));
                    return true;
                }
                Stone st = at(b);
                boolean fresh = st == null;
                if (fresh) {
                    st = new Stone();
                    int n = 1;
                    while (stones.containsKey("m" + n)) {
                        n++;
                    }
                    st.id = "m" + n;
                    st.loc = b.getLocation();
                }
                try {
                    if (a.length > 2) {
                        st.minutes = Math.max(1, Math.min(240, Integer.parseInt(a[2])));
                    }
                    if (a.length > 3) {
                        Material m = Material.matchMaterial(a[3]);
                        if (m == null || !m.isItem() || m.isAir()) {
                            s.sendMessage(pl.text("&cНевідомий предмет: " + a[3] + " (напр. DIAMOND, EMERALD, GOLD_INGOT)"));
                            return true;
                        }
                        st.cost = m;
                    }
                    if (a.length > 4) {
                        st.amount = Math.max(1, Math.min(64, Integer.parseInt(a[4])));
                    }
                } catch (NumberFormatException ex) {
                    s.sendMessage(pl.text("&cХвилини й кількість мають бути числами."));
                    return true;
                }
                stones.put(st.id, st);
                save();
                p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, b.getLocation().add(0.5, 1.2, 0.5), 30, 0.3, 0.5, 0.3, 0.2);
                s.sendMessage(pl.text((fresh ? "&aМенгір створено: &f" : "&aМенгір оновлено: &f") + st.id + " &7(" + b.getType().name()
                    + "), плата &f" + costName(st) + "&7, час &f" + st.minutes + " хв"
                    + (fresh && !st.model ? "\n&7Це менгір зі звичайного блоку, без моделі. Кам'яний менгір з моделлю ставить &f/mizkoprav menhir place" : "")));
            }
            case "place" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Лише з гри.");
                    return true;
                }
                Block t = p.getTargetBlockExact(6);
                if (t == null || t.getType().isAir()) {
                    s.sendMessage(pl.text("&cПодивись на землю (до 6 блоків), на яку стане менгір."));
                    return true;
                }
                Block base = t.isReplaceable() ? t : t.getRelative(0, 1, 0);
                Block top = base.getRelative(0, 1, 0);
                if (!base.isReplaceable() || !top.isReplaceable() || at(base) != null) {
                    s.sendMessage(pl.text("&cНад цим блоком потрібно 2 вільні блоки."));
                    return true;
                }
                Stone st = new Stone();
                int n = 1;
                while (stones.containsKey("m" + n)) {
                    n++;
                }
                st.id = "m" + n;
                st.loc = base.getLocation();
                st.model = true;
                try {
                    if (a.length > 2) {
                        st.minutes = Math.max(1, Math.min(240, Integer.parseInt(a[2])));
                    }
                    if (a.length > 3) {
                        Material m = Material.matchMaterial(a[3]);
                        if (m == null || !m.isItem() || m.isAir()) {
                            s.sendMessage(pl.text("&cНевідомий предмет: " + a[3] + " (напр. DIAMOND, EMERALD, GOLD_INGOT)"));
                            return true;
                        }
                        st.cost = m;
                    }
                    if (a.length > 4) {
                        st.amount = Math.max(1, Math.min(64, Integer.parseInt(a[4])));
                    }
                } catch (NumberFormatException ex) {
                    s.sendMessage(pl.text("&cХвилини й кількість мають бути числами."));
                    return true;
                }
                float yaw = Math.round((p.getLocation().getYaw() + 180f) / 90f) * 90f;
                build(st, yaw);
                stones.put(st.id, st);
                save();
                Location c = base.getLocation().add(0.5, 1.2, 0.5);
                base.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, c, 50, 0.4, 0.8, 0.4, 0.25);
                base.getWorld().playSound(c, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 0.8f);
                s.sendMessage(pl.text("&aМенгір поставлено: &f" + st.id + "&7, плата &f" + costName(st) + "&7, час &f" + st.minutes
                    + " хв&7. Змінити: дивлячись на нього, &f/mizkoprav menhir set <хв> [предмет] [к-сть]"));
            }
            case "remove", "del" -> {
                Stone st = null;
                if (a.length > 2) {
                    st = stones.get(a[2]);
                } else if (s instanceof Player p) {
                    st = at(p.getTargetBlockExact(6));
                    if (st == null) {
                        st = nearest(p.getLocation(), 5);
                    }
                }
                if (st == null) {
                    s.sendMessage(pl.text("&cМенгір не знайдено. Подивись на нього або вкажи id з /mizkoprav menhir list"));
                    return true;
                }
                stones.remove(st.id);
                if (st.model) {
                    unbuild(st);
                }
                String gone = st.id;
                binds.values().removeIf(x -> x.stone().equals(gone));
                save();
                s.sendMessage(pl.text("&aМенгір &f" + st.id + "&a прибрано" + (st.model ? "." : " (сам блок лишився).")));
            }
            case "list" -> {
                if (stones.isEmpty()) {
                    s.sendMessage(pl.text("&7Менгірів немає. Постав: подивись на блок і /mizkoprav menhir set"));
                    return true;
                }
                long now = System.currentTimeMillis();
                for (Stone st : stones.values()) {
                    int bound = 0;
                    for (Bind x : binds.values()) {
                        if (x.stone().equals(st.id) && x.until() > now) {
                            bound++;
                        }
                    }
                    s.sendMessage(pl.text("&d" + st.id + " &7" + st.loc.getWorld().getName() + " " + st.loc.getBlockX() + " " + st.loc.getBlockY() + " "
                        + st.loc.getBlockZ() + " &7| " + costName(st) + " → " + st.minutes + " хв | прив'язано: &f" + bound));
                }
            }
            case "tp" -> {
                Stone st = a.length > 2 ? stones.get(a[2]) : null;
                if (!(s instanceof Player p) || st == null) {
                    s.sendMessage(pl.text("&c/mizkoprav menhir tp <id>"));
                    return true;
                }
                p.teleport(spawnSpot(st));
            }
            case "cp", "checkpoint" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Лише з гри.");
                    return true;
                }
                Stone st = a.length > 2 ? stones.get(a[2]) : nearest(p.getLocation(), 100000);
                if (st == null) {
                    s.sendMessage(pl.text("&cМенгір не знайдено. Вкажи id з /mizkoprav menhir list"));
                    return true;
                }
                Location l = p.getLocation().getBlock().getLocation();
                l.setYaw(p.getLocation().getYaw());
                st.cps.add(l);
                save();
                p.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, l.clone().add(0.5, 1, 0.5), 20, 0.3, 0.5, 0.3, 0.15);
                s.sendMessage(pl.text("&aЧекпоїнт #" + st.cps.size() + " додано до менгіра &f" + st.id
                    + "&7. Прив'язані до нього гравці, пройшовши тут, відроджуватимуться тут."));
            }
            case "cpremove", "cpdel" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Лише з гри.");
                    return true;
                }
                Stone found = null;
                Location best = null;
                double bd = 25;
                for (Stone st : stones.values()) {
                    for (Location cl : st.cps) {
                        if (cl.getWorld() == p.getWorld() && cl.clone().add(0.5, 0, 0.5).distanceSquared(p.getLocation()) < bd) {
                            bd = cl.clone().add(0.5, 0, 0.5).distanceSquared(p.getLocation());
                            best = cl;
                            found = st;
                        }
                    }
                }
                if (found == null) {
                    s.sendMessage(pl.text("&cПоруч (до 5 блоків) чекпоїнтів немає."));
                    return true;
                }
                found.cps.remove(best);
                Location gone = best;
                cpOf.values().removeIf(x -> same(x, gone));
                save();
                s.sendMessage(pl.text("&aЧекпоїнт менгіра &f" + found.id + "&a прибрано."));
            }
            case "cplist" -> {
                for (Stone st : stones.values()) {
                    if (a.length > 2 && !st.id.equals(a[2])) {
                        continue;
                    }
                    s.sendMessage(pl.text("&d" + st.id + "&7: чекпоїнтів " + st.cps.size()));
                    for (int i = 0; i < st.cps.size(); i++) {
                        Location cl = st.cps.get(i);
                        s.sendMessage(pl.text("&7  #" + (i + 1) + " " + cl.getWorld().getName() + " " + cl.getBlockX() + " " + cl.getBlockY() + " " + cl.getBlockZ()));
                    }
                }
            }
            case "clear" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) {
                    s.sendMessage(pl.text("&c/mizkoprav menhir clear <нік>"));
                    return true;
                }
                binds.remove(t.getUniqueId());
                cpOf.remove(t.getUniqueId());
                dirty = true;
                s.sendMessage(pl.text("&aПрив'язку &f" + t.getName() + "&a знято."));
            }
            default -> {
                for (String line : USAGE.split("\n")) {
                    s.sendMessage(pl.text(line));
                }
            }
        }
        return true;
    }

    List<String> tab(String[] a) {
        if (a.length == 2) {
            return filter(List.of("place", "set", "remove", "list", "tp", "clear", "cp", "cpremove", "cplist"), a[1]);
        }
        String sub = a[1].toLowerCase(Locale.ROOT);
        if (a.length == 3 && (sub.equals("tp") || sub.equals("remove") || sub.equals("cp") || sub.equals("cplist"))) {
            return filter(new ArrayList<>(stones.keySet()), a[2]);
        }
        if (a.length == 3 && (sub.equals("set") || sub.equals("place"))) {
            return filter(List.of("5", "10", "15"), a[2]);
        }
        if (a.length == 4 && (sub.equals("set") || sub.equals("place"))) {
            return filter(List.of("DIAMOND", "EMERALD", "GOLD_INGOT", "AMETHYST_SHARD"), a[3]);
        }
        if (a.length == 3 && sub.equals("clear")) {
            List<String> names = new ArrayList<>();
            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }
            return filter(names, a[2]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> src, String pre) {
        String p = pre.toLowerCase(Locale.ROOT);
        return src.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(p)).toList();
    }
}
