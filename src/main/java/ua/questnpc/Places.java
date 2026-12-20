package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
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
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/** v0.13.0: «Місця» - ефекти-частинки, скрині з лутом, зони й пункти телепорту для NPC. */
final class Places implements Listener {
    static final class Effect {
        String id;
        String name;
        Location loc;
        String particle = "END_ROD";
        int count = 5;
        double spread = 0.4;
        int every = 1;
    }

    static final class Loot {
        String id;
        String name;
        Location loc;
        List<String> items = new ArrayList<>();
        int refill = 300;
        long last;
        /** id квесту: скриню можуть відкрити лише гравці з цим активним квестом (порожньо = всі). */
        String quest = "";
    }

    static final class Zone {
        String id;
        String name;
        Location loc;
        double radius = 10.0;
        String title = "";
        String sub = "";
        String leave = "";
        String potion = "";
        boolean pvpOff;
        /** 0.25: вимкнені в зоні ефекти BreweryX (коди з BreweryZones.FLAGS і effect:NAUSEA тощо). */
        List<String> brew = new ArrayList<>();
    }

    static final class Point {
        String id;
        String name;
        Location loc;
        int cost;
    }

    static final class LootWin implements InventoryHolder {
        final Loot loot;
        Inventory inv;

        LootWin(Loot l) {
            this.loot = l;
        }

        public Inventory getInventory() {
            return this.inv;
        }
    }

    private final QuestNPC pl;
    private final File file;
    final Map<String, Effect> effects = new LinkedHashMap<>();
    final Map<String, Loot> loots = new LinkedHashMap<>();
    final Map<String, Zone> zones = new LinkedHashMap<>();
    final Map<String, Point> points = new LinkedHashMap<>();
    private final Map<UUID, Set<String>> inside = new HashMap<>();
    private long tick;
    private boolean dirty;

    Places(QuestNPC plugin) {
        this.pl = plugin;
        this.file = new File(plugin.getDataFolder(), "places.yml");
    }

    // ============================================================ запуск і збереження

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickEffects, 40L, 10L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickLoot, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickZones, 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                save();
            }
        }, 200L, 200L);
    }

    void stop() {
        save();
    }

    private void load() {
        effects.clear();
        loots.clear();
        zones.clear();
        points.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection cs = y.getConfigurationSection("effects");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                Location l = s == null ? null : s.getLocation("loc");
                if (l == null || l.getWorld() == null) {
                    continue;
                }
                Effect e = new Effect();
                e.id = id;
                e.name = s.getString("name", id);
                e.loc = l;
                e.particle = s.getString("particle", "END_ROD");
                e.count = Math.max(1, s.getInt("count", 5));
                e.spread = s.getDouble("spread", 0.4);
                e.every = Math.max(1, s.getInt("every", 1));
                effects.put(id, e);
            }
        }
        cs = y.getConfigurationSection("loot");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                Location l = s == null ? null : s.getLocation("loc");
                if (l == null || l.getWorld() == null) {
                    continue;
                }
                Loot lt = new Loot();
                lt.id = id;
                lt.name = s.getString("name", id);
                lt.loc = l;
                lt.items = new ArrayList<>(s.getStringList("items"));
                lt.refill = Math.max(10, s.getInt("refill", 300));
                lt.last = s.getLong("last", 0L);
                lt.quest = s.getString("quest", "");
                loots.put(id, lt);
            }
        }
        cs = y.getConfigurationSection("zones");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                Location l = s == null ? null : s.getLocation("loc");
                if (l == null || l.getWorld() == null) {
                    continue;
                }
                Zone z = new Zone();
                z.id = id;
                z.name = s.getString("name", id);
                z.loc = l;
                z.radius = Math.max(1.0, s.getDouble("radius", 10.0));
                z.title = s.getString("title", "");
                z.sub = s.getString("sub", "");
                z.leave = s.getString("leave", "");
                z.potion = s.getString("potion", "");
                z.pvpOff = s.getBoolean("pvp-off", false);
                z.brew = new ArrayList<>(s.getStringList("brewery-off"));
                zones.put(id, z);
            }
        }
        cs = y.getConfigurationSection("points");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                Location l = s == null ? null : s.getLocation("loc");
                if (l == null || l.getWorld() == null) {
                    continue;
                }
                Point pt = new Point();
                pt.id = id;
                pt.name = s.getString("name", id);
                pt.loc = l;
                pt.cost = Math.max(0, s.getInt("cost", 0));
                points.put(id, pt);
            }
        }
    }

    void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Effect e : effects.values()) {
            String b = "effects." + e.id + ".";
            y.set(b + "name", e.name);
            y.set(b + "loc", e.loc);
            y.set(b + "particle", e.particle);
            y.set(b + "count", e.count);
            y.set(b + "spread", e.spread);
            y.set(b + "every", e.every);
        }
        for (Loot l : loots.values()) {
            String b = "loot." + l.id + ".";
            y.set(b + "name", l.name);
            y.set(b + "loc", l.loc);
            y.set(b + "items", l.items);
            y.set(b + "refill", l.refill);
            y.set(b + "last", l.last);
            y.set(b + "quest", l.quest);
        }
        for (Zone z : zones.values()) {
            String b = "zones." + z.id + ".";
            y.set(b + "name", z.name);
            y.set(b + "loc", z.loc);
            y.set(b + "radius", z.radius);
            y.set(b + "title", z.title);
            y.set(b + "sub", z.sub);
            y.set(b + "leave", z.leave);
            y.set(b + "potion", z.potion);
            y.set(b + "pvp-off", z.pvpOff);
            y.set(b + "brewery-off", z.brew.isEmpty() ? null : z.brew);
        }
        for (Point pt : points.values()) {
            String b = "points." + pt.id + ".";
            y.set(b + "name", pt.name);
            y.set(b + "loc", pt.loc);
            y.set(b + "cost", pt.cost);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти places.yml: " + ex.getMessage());
        }
    }

    private static int intOf(String s, int def) {
        try {
            return Integer.parseInt(QuestNPC.clean(s, String.valueOf(def)));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static double dblOf(String s, double def) {
        try {
            return Double.parseDouble(QuestNPC.clean(s, String.valueOf(def)).replace(',', '.'));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static String newId(String name, Map<String, ?> existing) {
        String base = QuestNPC.slug(name);
        if (base.isEmpty()) {
            base = "place";
        }
        String id = base;
        int i = 2;
        while (existing.containsKey(id)) {
            id = base + "_" + i++;
        }
        return id;
    }

    // ============================================================ ефекти

    static Particle parseParticle(String name) {
        try {
            Particle pt = Particle.valueOf(name.trim().toUpperCase(Locale.ROOT));
            return pt.getDataType() == Void.class ? pt : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void tickEffects() {
        tick++;
        if (effects.isEmpty()) {
            return;
        }
        for (Effect e : effects.values()) {
            if (tick % e.every != 0 || e.loc.getWorld() == null) {
                continue;
            }
            Particle pt = parseParticle(e.particle);
            if (pt == null) {
                continue;
            }
            boolean near = false;
            for (Player p : e.loc.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(e.loc) < 48.0 * 48.0) {
                    near = true;
                    break;
                }
            }
            if (near) {
                e.loc.getWorld().spawnParticle(pt, e.loc, e.count, e.spread, e.spread, e.spread, 0.0);
            }
        }
    }

    // ============================================================ скрині з лутом

    private void tickLoot() {
        long now = System.currentTimeMillis();
        for (Loot l : loots.values()) {
            if (l.loc.getWorld() == null || now - l.last < l.refill * 1000L) {
                continue;
            }
            if (!l.loc.getWorld().isChunkLoaded(l.loc.getBlockX() >> 4, l.loc.getBlockZ() >> 4)) {
                continue;
            }
            if (fill(l, false)) {
                l.last = now;
                dirty = true;
            }
        }
    }

    private boolean fill(Loot l, boolean force) {
        BlockState st = l.loc.getBlock().getState();
        if (!(st instanceof Container c)) {
            return false;
        }
        Inventory inv = c.getInventory();
        if (!force && !inv.getViewers().isEmpty()) {
            return false;
        }
        inv.clear();
        int slot = 0;
        for (String enc : l.items) {
            try {
                if (slot < inv.getSize()) {
                    inv.setItem(slot++, pl.decode(enc));
                }
            } catch (RuntimeException ex) {
                pl.getLogger().warning("Предмет скрині " + l.id + " не прочитано: " + ex.getMessage());
            }
        }
        return true;
    }

    private void openLootWindow(Player p, Loot l) {
        LootWin w = new LootWin(l);
        Inventory inv = Bukkit.createInventory(w, 27, pl.text("&5Лут скрині: " + l.name));
        w.inv = inv;
        int i = 0;
        for (String enc : l.items) {
            try {
                if (i < 27) {
                    inv.setItem(i++, pl.decode(enc));
                }
            } catch (RuntimeException ignored) {
            }
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Поклади предмети, якими скриня наповнюється. Закрий вікно, щоб зберегти. Кожне оновлення скриня очищається й наповнюється заново."));
    }

    /** Скриня, прив'язана до квесту, не відкривається гравцям без цього активного квесту. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLootOpen(org.bukkit.event.inventory.InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p) || e.getInventory().getHolder() instanceof LootWin) {
            return;
        }
        Location at = e.getInventory().getLocation();
        if (at == null || at.getWorld() == null) {
            return;
        }
        List<Location> spots = new ArrayList<>();
        spots.add(at);
        if (e.getInventory().getHolder() instanceof org.bukkit.block.DoubleChest dc) {
            if (dc.getLeftSide() instanceof org.bukkit.block.Chest lc) {
                spots.add(lc.getLocation());
            }
            if (dc.getRightSide() instanceof org.bukkit.block.Chest rc) {
                spots.add(rc.getLocation());
            }
        }
        for (Loot l : loots.values()) {
            if (l.quest.isEmpty() || l.loc.getWorld() != at.getWorld()) {
                continue;
            }
            for (Location sp : spots) {
                if (sp.getBlockX() == l.loc.getBlockX() && sp.getBlockY() == l.loc.getBlockY() && sp.getBlockZ() == l.loc.getBlockZ()) {
                    if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || pl.questActive(p, l.quest)) {
                        return;
                    }
                    e.setCancelled(true);
                    p.sendMessage(pl.text(pl.getConfig().getString("loot.locked-message", "&cСкриня зачинена. Щоб її відкрити, потрібно виконувати відповідне завдання.")));
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof LootWin w)) {
            return;
        }
        List<String> items = new ArrayList<>();
        for (ItemStack s : e.getInventory().getContents()) {
            if (s != null && !s.getType().isAir()) {
                items.add(pl.encode(s.clone()));
            }
        }
        w.loot.items = items;
        w.loot.last = 0L;
        save();
        if (e.getPlayer() instanceof Player p) {
            p.sendMessage(pl.text("&aЛут збережено: " + items.size() + " предм. Скриня наповниться за кілька секунд."));
            Bukkit.getScheduler().runTask(pl, () -> {
                if (p.isOnline()) {
                    openLootEditor(p, w.loot);
                }
            });
        }
    }

    // ============================================================ зони

    private boolean in(Zone z, Location l) {
        return l.getWorld() == z.loc.getWorld() && l.distanceSquared(z.loc) <= z.radius * z.radius;
    }

    /** Усі ефекти BreweryX, вимкнені в зонах, що покривають це місце. */
    Set<String> breweryBlocked(Location l) {
        Set<String> out = new HashSet<>();
        for (Zone z : zones.values()) {
            if (!z.brew.isEmpty() && in(z, l)) {
                out.addAll(z.brew);
            }
        }
        return out;
    }

    private void tickZones() {
        if (zones.isEmpty()) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            Set<String> was = inside.computeIfAbsent(p.getUniqueId(), k -> new HashSet<>());
            for (Zone z : zones.values()) {
                boolean now = in(z, p.getLocation());
                boolean had = was.contains(z.id);
                if (now && !had) {
                    was.add(z.id);
                    if (!z.title.isEmpty() || !z.sub.isEmpty()) {
                        p.showTitle(net.kyori.adventure.title.Title.title(pl.text(z.title), pl.text(z.sub),
                            net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(400L), java.time.Duration.ofSeconds(2L), java.time.Duration.ofMillis(600L))));
                    }
                } else if (!now && had) {
                    was.remove(z.id);
                    if (!z.leave.isEmpty()) {
                        p.sendActionBar(pl.text(z.leave));
                    }
                }
                if (now && !z.potion.isEmpty()) {
                    applyPotion(p, z.potion);
                }
            }
        }
    }

    static PotionEffectType potionType(String name) {
        return org.bukkit.Registry.EFFECT.get(NamespacedKey.minecraft(name.trim().toLowerCase(Locale.ROOT)));
    }

    private void applyPotion(Player p, String spec) {
        String[] part = spec.split(":");
        PotionEffectType t = potionType(part[0]);
        if (t == null) {
            return;
        }
        int amp = part.length > 1 ? Math.max(0, intOf(part[1], 0)) : 0;
        p.addPotionEffect(new PotionEffect(t, 60, amp, true, false, true));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) {
            return;
        }
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity sh) {
            d = sh;
        }
        if (!(d instanceof Player)) {
            return;
        }
        for (Zone z : zones.values()) {
            if (z.pvpOff && in(z, victim.getLocation())) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        inside.remove(e.getPlayer().getUniqueId());
    }

    // ============================================================ телепорт-пункти для NPC

    void travel(Player p, String id) {
        Point pt = points.get(id);
        if (pt == null || pt.loc.getWorld() == null) {
            p.sendMessage(pl.text("&cТакого пункту призначення немає."));
            return;
        }
        if (pt.cost > 0 && p.getLevel() < pt.cost) {
            p.sendMessage(pl.text("&cПотрібно рівнів досвіду: &f" + pt.cost));
            return;
        }
        if (pt.cost > 0) {
            p.setLevel(p.getLevel() - pt.cost);
        }
        p.teleport(pt.loc);
        p.sendMessage(pl.text("&aТи прибув: &f" + pt.name));
    }

    void openTravel(Player p, Runnable back) {
        List<ActionButton> b = new ArrayList<>();
        for (Point pt : points.values()) {
            b.add(pl.btn("&f" + pt.name + (pt.cost > 0 ? " &7(" + pt.cost + " рівнів)" : " &7(безкоштовно)"), v -> pl.sync(() -> travel(p, pt.id))));
        }
        pl.showMenu(p, "&bКуди вирушити?", points.isEmpty() ? "Поки немає жодного пункту." : "Обери пункт призначення.", List.of(), b, back);
    }

    // ============================================================ перевірка

    List<String> problems() {
        List<String> out = new ArrayList<>();
        for (Effect e : effects.values()) {
            if (parseParticle(e.particle) == null) {
                out.add("Ефект " + e.id + ": частинка «" + e.particle + "» невідома або потребує даних");
            }
        }
        for (Loot l : loots.values()) {
            if (l.loc.getWorld() != null && l.loc.getWorld().isChunkLoaded(l.loc.getBlockX() >> 4, l.loc.getBlockZ() >> 4)
                && !(l.loc.getBlock().getState() instanceof Container)) {
                out.add("Скриня лута " + l.id + ": у цьому місці немає контейнера");
            }
        }
        for (Zone z : zones.values()) {
            if (!z.potion.isEmpty() && potionType(z.potion.split(":")[0]) == null) {
                out.add("Зона " + z.id + ": ефект «" + z.potion + "» невідомий");
            }
        }
        return out;
    }

    // ============================================================ меню й редактори

    void openMenu(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&dЕфекти-частинки (" + effects.size() + ")", v -> pl.sync(() -> openEffects(p))));
        b.add(pl.btn("&6Скрині з лутом (" + loots.size() + ")", v -> pl.sync(() -> openLoots(p))));
        b.add(pl.btn("&bЗони (" + zones.size() + ")", v -> pl.sync(() -> openZones(p))));
        b.add(pl.btn("&aПункти телепорту для NPC (" + points.size() + ")", v -> pl.sync(() -> openPoints(p))));
        pl.showMenu(p, "&5Місця", "Ефекти, скрині з лутом, зони й пункти телепорту. Усе створюється там, де ти стоїш.", List.of(), b, () -> pl.hub.open(p));
    }

    // ---- ефекти ----

    private void openEffects(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Новий ефект тут", v -> pl.sync(() -> {
            Effect e = new Effect();
            e.name = "Ефект " + (effects.size() + 1);
            e.id = newId(e.name, effects);
            e.loc = p.getLocation().add(0.0, 1.0, 0.0);
            effects.put(e.id, e);
            save();
            openEffectEditor(p, e);
        })));
        for (Effect e : effects.values()) {
            b.add(pl.btn("&f" + e.name + " &8(" + e.particle + ")", v -> pl.sync(() -> openEffectEditor(p, e))));
        }
        pl.showMenu(p, "&dЕфекти-частинки", "Частинки з'являються, коли поруч (до 48 блоків) є гравець.", List.of(), b, () -> openMenu(p));
    }

    private void openEffectEditor(Player p, Effect e) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("name", "Назва", e.name, 40));
        in.add(pl.line("particle", "Частинка (END_ROD, FLAME, HEART, SMOKE, CLOUD, ENCHANT, HAPPY_VILLAGER, SOUL...)", e.particle, 30));
        in.add(pl.line("count", "Кількість за раз", String.valueOf(e.count), 3));
        in.add(pl.line("spread", "Розкид у блоках (напр. 0.4)", String.valueOf(e.spread), 5));
        in.add(pl.line("every", "Як часто: раз на скільки півсекунд (1 = кожні 0.5 с)", String.valueOf(e.every), 3));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            applyEffect(p, e, v);
            openEffectEditor(p, e);
        })));
        b.add(pl.btn("&eПеренести сюди", v -> pl.sync(() -> {
            applyEffect(p, e, v);
            e.loc = p.getLocation().add(0.0, 1.0, 0.0);
            save();
            openEffectEditor(p, e);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            effects.remove(e.id);
            save();
            openEffects(p);
        })));
        pl.showMenu(p, "&dЕфект: " + e.name, "Позиція: " + e.loc.getBlockX() + ", " + e.loc.getBlockY() + ", " + e.loc.getBlockZ(), in, b, () -> openEffects(p));
    }

    private void applyEffect(Player p, Effect e, java.util.function.Function<String, String> v) {
        e.name = QuestNPC.clean(v.apply("name"), e.name);
        String pn = QuestNPC.clean(v.apply("particle"), e.particle);
        if (parseParticle(pn) == null) {
            p.sendMessage(pl.text("&cЧастинка «" + pn + "» невідома (або потребує даних) - залишено попередню."));
        } else {
            e.particle = pn.toUpperCase(Locale.ROOT);
        }
        e.count = Math.max(1, Math.min(100, intOf(v.apply("count"), e.count)));
        e.spread = Math.max(0.0, Math.min(10.0, dblOf(v.apply("spread"), e.spread)));
        e.every = Math.max(1, Math.min(240, intOf(v.apply("every"), e.every)));
        save();
        p.sendMessage(pl.text("&aЕфект збережено."));
    }

    // ---- скрині ----

    private void openLoots(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Нова скриня (дивись на неї)", v -> pl.sync(() -> {
            Block t = p.getTargetBlockExact(6);
            if (t == null || !(t.getState() instanceof Container)) {
                p.sendMessage(pl.text("&cПодивись на скриню, бочку чи інший контейнер (до 6 блоків) і натисни знову."));
                openLoots(p);
                return;
            }
            for (Loot ex : loots.values()) {
                if (ex.loc.getBlock().equals(t)) {
                    p.sendMessage(pl.text("&eЦя скриня вже налаштована."));
                    openLootEditor(p, ex);
                    return;
                }
            }
            Loot l = new Loot();
            l.name = "Скриня " + (loots.size() + 1);
            l.id = newId(l.name, loots);
            l.loc = t.getLocation();
            loots.put(l.id, l);
            save();
            openLootEditor(p, l);
        })));
        for (Loot l : loots.values()) {
            b.add(pl.btn("&f" + l.name + " &8(" + l.items.size() + " предм., " + l.refill + " с)", v -> pl.sync(() -> openLootEditor(p, l))));
        }
        pl.showMenu(p, "&6Скрині з лутом", "Скриня сама наповнюється заданим набором через заданий час (якщо її ніхто не відкрив).", List.of(), b, () -> openMenu(p));
    }

    private void openLootEditor(Player p, Loot l) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("name", "Назва", l.name, 40));
        in.add(pl.line("refill", "Наповнювати кожні (секунди, мін. 10)", String.valueOf(l.refill), 7));
        in.add(pl.line("quest", "Квест: id (відкривають лише з активним квестом; порожньо = усі)", l.quest, 60));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            applyLoot(l, v);
            if (!l.quest.isEmpty() && !pl.hasQuest(l.quest)) {
                p.sendMessage(pl.text("&eУвага: квесту '" + l.quest + "' не існує. Скопіюй id у редакторі квестів."));
            }
            p.sendMessage(pl.text("&aЗбережено."));
            openLootEditor(p, l);
        })));
        b.add(pl.btn("&dПредмети (вікно) [" + l.items.size() + "]", v -> pl.sync(() -> {
            applyLoot(l, v);
            openLootWindow(p, l);
        })));
        b.add(pl.btn("&eНаповнити зараз", v -> pl.sync(() -> {
            applyLoot(l, v);
            p.sendMessage(pl.text(fill(l, true) ? "&aСкриню наповнено." : "&cУ цьому місці немає контейнера."));
            l.last = System.currentTimeMillis();
            save();
            openLootEditor(p, l);
        })));
        b.add(pl.btn("&eПерепризначити (дивись на іншу скриню)", v -> pl.sync(() -> {
            applyLoot(l, v);
            Block t = p.getTargetBlockExact(6);
            if (t != null && t.getState() instanceof Container) {
                l.loc = t.getLocation();
                l.last = 0L;
                save();
                p.sendMessage(pl.text("&aСкриню перепризначено."));
            } else {
                p.sendMessage(pl.text("&cПодивись на контейнер."));
            }
            openLootEditor(p, l);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            loots.remove(l.id);
            save();
            openLoots(p);
        })));
        pl.showMenu(p, "&6Скриня: " + l.name, "Позиція: " + l.loc.getBlockX() + ", " + l.loc.getBlockY() + ", " + l.loc.getBlockZ(), in, b, () -> openLoots(p));
    }

    private void applyLoot(Loot l, java.util.function.Function<String, String> v) {
        l.name = QuestNPC.clean(v.apply("name"), l.name);
        l.refill = Math.max(10, intOf(v.apply("refill"), l.refill));
        String qv = v.apply("quest");
        if (qv != null) {
            l.quest = QuestNPC.clean(qv, "").trim();
        }
        save();
    }

    // ---- зони ----

    private void openZones(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Нова зона тут (радіус 10)", v -> pl.sync(() -> {
            Zone z = new Zone();
            z.name = "Зона " + (zones.size() + 1);
            z.id = newId(z.name, zones);
            z.loc = p.getLocation();
            zones.put(z.id, z);
            save();
            openZoneEditor(p, z);
        })));
        for (Zone z : zones.values()) {
            b.add(pl.btn("&f" + z.name + " &8(радіус " + (int) z.radius + ")", v -> pl.sync(() -> openZoneEditor(p, z))));
        }
        pl.showMenu(p, "&bЗони", "Зона: коло навколо точки. Може показувати напис при вході, давати ефект і забороняти PvP.", List.of(), b, () -> openMenu(p));
    }

    private void openZoneEditor(Player p, Zone z) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("name", "Назва", z.name, 40));
        in.add(pl.line("radius", "Радіус у блоках", String.valueOf((int) z.radius), 4));
        in.add(pl.line("title", "Напис при вході (великий; кольори &)", z.title, 60));
        in.add(pl.line("sub", "Малий напис при вході", z.sub, 80));
        in.add(pl.line("leave", "Напис при виході (над панеллю; порожньо = немає)", z.leave, 80));
        in.add(pl.line("potion", "Ефект, поки гравець у зоні (напр. REGENERATION:0, SPEED:1; порожньо = немає)", z.potion, 40));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            applyZone(p, z, v);
            openZoneEditor(p, z);
        })));
        b.add(pl.btn("PvP заборонено: " + (z.pvpOff ? "&aтак" : "&cні"), v -> pl.sync(() -> {
            applyZone(p, z, v);
            z.pvpOff = !z.pvpOff;
            save();
            openZoneEditor(p, z);
        })));
        b.add(pl.btn("&6BreweryX: вимкнено " + z.brew.size() + (pl.brewery != null && pl.brewery.present() ? "" : " &8(плагін не знайдено)"), v -> pl.sync(() -> {
            applyZone(p, z, v);
            openBrewery(p, z);
        })));
        b.add(pl.btn("&eПеренести центр сюди", v -> pl.sync(() -> {
            applyZone(p, z, v);
            z.loc = p.getLocation();
            save();
            openZoneEditor(p, z);
        })));
        b.add(pl.btn("&dПоказати межу (10 с)", v -> pl.sync(() -> {
            applyZone(p, z, v);
            showBorder(p, z);
            openZoneEditor(p, z);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            zones.remove(z.id);
            save();
            openZones(p);
        })));
        pl.showMenu(p, "&bЗона: " + z.name, "Центр: " + z.loc.getBlockX() + ", " + z.loc.getBlockY() + ", " + z.loc.getBlockZ(), in, b, () -> openZones(p));
    }

    private void openBrewery(Player p, Zone z) {
        StringBuilder body = new StringBuilder("Що з BreweryX не діє в зоні «" + z.name + "». Натискай, щоб перемкнути.\n");
        List<ActionButton> b = new ArrayList<>();
        for (Map.Entry<String, String[]> f : BreweryZones.FLAGS.entrySet()) {
            boolean off = z.brew.contains(f.getKey());
            body.append("\n").append(off ? "&c■ " : "&8□ ").append("&f").append(f.getValue()[0]).append(" &7- ").append(f.getValue()[1]);
            b.add(pl.btn((off ? "&c✔ " : "&7✘ ") + f.getValue()[0], v -> pl.sync(() -> {
                if (!z.brew.remove(f.getKey())) {
                    z.brew.add(f.getKey());
                }
                save();
                openBrewery(p, z);
            })));
        }
        StringBuilder only = new StringBuilder();
        for (String x : z.brew) {
            if (x.startsWith("effect:")) {
                only.append(only.length() == 0 ? "" : ", ").append(x.substring(7));
            }
        }
        body.append("\n\n&7Окремі ефекти (прибираються з будь-якого типу вище, решта лишається). Напр.: NAUSEA, BLINDNESS, SLOWNESS");
        List<DialogInput> in = List.of(pl.line("eff", "Окремі ефекти через кому", only.toString(), 200));
        b.add(0, pl.btn("&aЗберегти окремі ефекти", v -> pl.sync(() -> {
            z.brew.removeIf(x -> x.startsWith("effect:"));
            for (String e : QuestNPC.clean(v.apply("eff"), "").split("[,;\\s]+")) {
                if (e.isBlank()) {
                    continue;
                }
                if (potionType(e) == null) {
                    p.sendMessage(pl.text("&cНевідомий ефект: " + e));
                    continue;
                }
                z.brew.add("effect:" + e.trim().toUpperCase(Locale.ROOT));
            }
            save();
            openBrewery(p, z);
        })));
        pl.showMenu(p, "&6BreweryX у зоні", body.toString(), in, b, () -> openZoneEditor(p, z));
    }

    private void applyZone(Player p, Zone z, java.util.function.Function<String, String> v) {
        z.name = QuestNPC.clean(v.apply("name"), z.name);
        z.radius = Math.max(1.0, Math.min(500.0, dblOf(v.apply("radius"), z.radius)));
        z.title = QuestNPC.clean(v.apply("title"), "");
        z.sub = QuestNPC.clean(v.apply("sub"), "");
        z.leave = QuestNPC.clean(v.apply("leave"), "");
        String pot = QuestNPC.clean(v.apply("potion"), "");
        if (!pot.isEmpty() && potionType(pot.split(":")[0]) == null) {
            p.sendMessage(pl.text("&cЕфект «" + pot + "» невідомий - залишено попередній."));
        } else {
            z.potion = pot.toUpperCase(Locale.ROOT);
        }
        save();
        p.sendMessage(pl.text("&aЗону збережено."));
    }

    private void showBorder(Player p, Zone z) {
        final int[] left = {20};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (!p.isOnline() || left[0]-- <= 0) {
                task.cancel();
                return;
            }
            int steps = (int) Math.max(24.0, Math.min(180.0, z.radius * 6.0));
            for (int i = 0; i < steps; i++) {
                double a = 2.0 * Math.PI * i / steps;
                Location l = z.loc.clone().add(Math.cos(a) * z.radius, 0.2, Math.sin(a) * z.radius);
                p.spawnParticle(Particle.END_ROD, l, 1, 0.0, 0.0, 0.0, 0.0);
            }
        }, 0L, 10L);
    }

    // ---- пункти телепорту ----

    private void openPoints(Player p) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Новий пункт тут", v -> pl.sync(() -> {
            Point pt = new Point();
            pt.name = "Пункт " + (points.size() + 1);
            pt.id = newId(pt.name, points);
            pt.loc = p.getLocation();
            points.put(pt.id, pt);
            save();
            openPointEditor(p, pt);
        })));
        for (Point pt : points.values()) {
            b.add(pl.btn("&f" + pt.name + " &8(" + pt.id + ")", v -> pl.sync(() -> openPointEditor(p, pt))));
        }
        pl.showMenu(p, "&aПункти телепорту", "У діалозі NPC: дія «travel» відкриває список усіх пунктів, дія «go:id» везе в один конкретний.", List.of(), b, () -> openMenu(p));
    }

    private void openPointEditor(Player p, Point pt) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("name", "Назва пункту", pt.name, 40));
        in.add(pl.line("cost", "Ціна в рівнях досвіду (0 = безкоштовно)", String.valueOf(pt.cost), 4));
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            applyPoint(pt, v);
            p.sendMessage(pl.text("&aЗбережено."));
            openPointEditor(p, pt);
        })));
        b.add(pl.btn("&eПеренести сюди", v -> pl.sync(() -> {
            applyPoint(pt, v);
            pt.loc = p.getLocation();
            save();
            openPointEditor(p, pt);
        })));
        b.add(pl.btn("&7Скопіювати дію: &fgo:" + pt.id, v -> pl.sync(() -> {
            p.sendMessage(pl.text("&7Дія для кнопки діалогу: &fgo:" + pt.id));
            openPointEditor(p, pt);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            points.remove(pt.id);
            save();
            openPoints(p);
        })));
        pl.showMenu(p, "&aПункт: " + pt.name, "id: " + pt.id + ". Дія в діалозі NPC: go:" + pt.id, in, b, () -> openPoints(p));
    }

    private void applyPoint(Point pt, java.util.function.Function<String, String> v) {
        pt.name = QuestNPC.clean(v.apply("name"), pt.name);
        pt.cost = Math.max(0, intOf(v.apply("cost"), pt.cost));
        save();
    }

    // ============================================================ API для аддонів

    /** Нова зона (коло). Повертає її id. */
    String apiCreateZone(String name, Location center, double radius, String title, String sub, String leave) {
        Zone z = new Zone();
        z.id = newId(name, zones);
        z.name = name;
        z.loc = center.clone();
        z.radius = Math.max(1.0, radius);
        z.title = title == null ? "" : title;
        z.sub = sub == null ? "" : sub;
        z.leave = leave == null ? "" : leave;
        zones.put(z.id, z);
        save();
        return z.id;
    }

    boolean apiRemoveZone(String id) {
        if (zones.remove(id) == null) {
            return false;
        }
        save();
        return true;
    }
}
