package ua.questnpc;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.meta.SkullMeta;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;

/**
 * Вороги (кастомні істоти) і найманці. Вигляд: ванільний моб з назвою, одягом, розміром і характеристиками.
 * Налаштовується в грі: /mizkoprav enemies. Найманець - істота-союзник, яку гравець наймає в NPC.
 */
final class Creatures implements Listener {

    static final String[] GEAR_NAMES = {"Голова", "Нагрудник", "Штани", "Черевики", "Зброя (права рука)", "Ліва рука / щит"};
    static final EquipmentSlot[] GEAR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND};
    static final String[] BEHAVIORS = {"aggressive", "guard", "neutral", "coward"};

    static final class Drop {
        String stack = "";
        String material = "";
        int min = 1;
        int max = 1;
        double chance = 100.0;
        /** Якщо не порожньо: предмет отримують лише ті, у кого цей квест активний (бачить тільки він). */
        String quest = "";

        String encode() {
            return chance + "|" + min + "|" + max + "|" + quest + "|" + material + "|" + stack;
        }

        static Drop parse(String raw) {
            String[] p = raw.split("\\|", -1);
            Drop d = new Drop();
            try {
                d.chance = Double.parseDouble(p[0]);
                d.min = Integer.parseInt(p[1]);
                d.max = Integer.parseInt(p[2]);
                d.quest = p[3];
                d.material = p[4];
                d.stack = p.length > 5 ? p[5] : "";
            } catch (RuntimeException ex) {
                return null;
            }
            return d;
        }
    }

    static final class Def {
        String id;
        String name;
        String type = "ZOMBIE";
        String behavior = "aggressive";
        double health = 20.0;
        double damage = -1.0;
        double speed = -1.0;
        double armor = -1.0;
        double scale = 1.0;
        boolean baby;
        boolean glow;
        boolean noBurn = true;
        boolean boss;
        boolean ally;
        boolean vanillaDrops;
        int xp;
        String hitEffect = "";
        String skin = "";
        List<String> sayAttack = new ArrayList<>();
        List<String> sayDeath = new ArrayList<>();
        List<String> sayIdle = new ArrayList<>();
        List<String> sayHire = new ArrayList<>();
        int idleMin = 30;
        int idleMax = 90;
        int chatRadius = 20;
        List<String> commands = new ArrayList<>();
        String[] gear = {"", "", "", "", "", ""};
        List<Drop> drops = new ArrayList<>();
        /** Для найманців: ціна найму (рядки МАТЕРІАЛ:кількість) і тривалість у секундах (0 = до звільнення). */
        List<String> price = new ArrayList<>();
        long duration;
    }

    static final class Spawner {
        String id;
        String def;
        Location loc;
        int max = 2;
        int respawn = 60;
        double radius = 6.0;
        boolean active = true;
        final List<UUID> alive = new ArrayList<>();
        final List<Long> due = new ArrayList<>();
    }

    static final class Contract {
        String def;
        long until;
        UUID entity;
    }

    private final QuestNPC pl;
    private final NamespacedKey keyDef;
    private final NamespacedKey keySpawner;
    private final NamespacedKey keyOwner;
    private final NamespacedKey keyProvoked;
    final Map<String, Def> defs = new LinkedHashMap<>();
    final Map<String, Spawner> spawners = new LinkedHashMap<>();
    private final Map<UUID, List<Contract>> contracts = new HashMap<>();
    private final Map<UUID, Map<UUID, Long>> damagers = new HashMap<>();
    private final Map<UUID, BossBar> bars = new HashMap<>();
    private final Map<UUID, Long> nextSay = new HashMap<>();
    private final Map<UUID, Long> lastAttackSay = new HashMap<>();
    private final Map<String, ItemStack> heads = new HashMap<>();
    private final File file;
    private boolean dirty;

    Creatures(QuestNPC plugin) {
        this.pl = plugin;
        this.keyDef = new NamespacedKey(plugin, "creature");
        this.keySpawner = new NamespacedKey(plugin, "creature_spawner");
        this.keyOwner = new NamespacedKey(plugin, "creature_owner");
        this.keyProvoked = new NamespacedKey(plugin, "creature_provoked");
        this.file = new File(plugin.getDataFolder(), "creatures.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickSpawners, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickMercs, 40L, 10L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickBars, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickSpeech, 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                save();
            }
        }, 200L, 200L);
    }

    void stop() {
        for (Map.Entry<UUID, List<Contract>> en : contracts.entrySet()) {
            for (Contract c : en.getValue()) {
                removeEntity(c.entity);
                c.entity = null;
            }
        }
        for (BossBar b : bars.values()) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(b);
            }
        }
        save();
    }

    // ============================================================ helpers

    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }

    private static double dbl(String s, double def) {
        if (s == null || s.isBlank()) {
            return def;
        }
        try {
            return Double.parseDouble(s.trim().replace(',', '.'));
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static int intOf(String s, int def) {
        if (s == null || s.isBlank()) {
            return def;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private void removeEntity(UUID id) {
        if (id == null) {
            return;
        }
        Entity e = Bukkit.getEntity(id);
        if (e != null) {
            e.remove();
        }
    }

    String defIdOf(Entity e) {
        return e == null ? null : e.getPersistentDataContainer().get(keyDef, PersistentDataType.STRING);
    }

    private UUID ownerOf(Entity e) {
        String s = e.getPersistentDataContainer().get(keyOwner, PersistentDataType.STRING);
        if (s == null) {
            return null;
        }
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static PotionEffectType effectType(String name) {
        return switch (name.toUpperCase(Locale.ROOT)) {
            case "POISON" -> PotionEffectType.POISON;
            case "SLOWNESS" -> PotionEffectType.SLOWNESS;
            case "WEAKNESS" -> PotionEffectType.WEAKNESS;
            case "WITHER" -> PotionEffectType.WITHER;
            case "HUNGER" -> PotionEffectType.HUNGER;
            case "BLINDNESS" -> PotionEffectType.BLINDNESS;
            case "NAUSEA" -> PotionEffectType.NAUSEA;
            case "LEVITATION" -> PotionEffectType.LEVITATION;
            case "SPEED" -> PotionEffectType.SPEED;
            case "STRENGTH" -> PotionEffectType.STRENGTH;
            case "RESISTANCE" -> PotionEffectType.RESISTANCE;
            case "REGENERATION" -> PotionEffectType.REGENERATION;
            case "MINING_FATIGUE" -> PotionEffectType.MINING_FATIGUE;
            default -> null;
        };
    }

    /** Перевіряє тип істоти; повертає назву або null. */
    static String validType(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            EntityType t = EntityType.valueOf(raw.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
            if (!t.isAlive() || !t.isSpawnable() || t == EntityType.PLAYER || t == EntityType.ENDER_DRAGON
                    || t == EntityType.WITHER || t.name().equals("MANNEQUIN")) {
                return null;
            }
            return t.name();
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // ============================================================ storage

    private void load() {
        defs.clear();
        spawners.clear();
        contracts.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection cs = y.getConfigurationSection("creatures");
        if (cs != null) {
            for (String id : cs.getKeys(false)) {
                ConfigurationSection s = cs.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                Def d = new Def();
                d.id = id;
                d.name = s.getString("name", id);
                d.type = s.getString("type", "ZOMBIE");
                d.behavior = s.getString("behavior", "aggressive");
                d.health = s.getDouble("health", 20.0);
                d.damage = s.getDouble("damage", -1.0);
                d.speed = s.getDouble("speed", -1.0);
                d.armor = s.getDouble("armor", -1.0);
                d.scale = s.getDouble("scale", 1.0);
                d.baby = s.getBoolean("baby", false);
                d.glow = s.getBoolean("glow", false);
                d.noBurn = s.getBoolean("no-burn", true);
                d.boss = s.getBoolean("boss", false);
                d.ally = s.getBoolean("ally", false);
                d.vanillaDrops = s.getBoolean("vanilla-drops", false);
                d.skin = s.getString("skin", "");
                d.sayAttack = new ArrayList<>(s.getStringList("say-attack"));
                d.sayDeath = new ArrayList<>(s.getStringList("say-death"));
                d.sayIdle = new ArrayList<>(s.getStringList("say-idle"));
                d.sayHire = new ArrayList<>(s.getStringList("say-hire"));
                d.idleMin = Math.max(5, s.getInt("idle-min", 30));
                d.idleMax = Math.max(d.idleMin, s.getInt("idle-max", 90));
                d.chatRadius = Math.max(3, s.getInt("chat-radius", 20));
                d.xp = s.getInt("xp", 0);
                d.hitEffect = s.getString("hit-effect", "");
                d.commands = new ArrayList<>(s.getStringList("commands"));
                List<String> g = s.getStringList("gear");
                for (int i = 0; i < 6 && i < g.size(); i++) {
                    d.gear[i] = g.get(i) == null ? "" : g.get(i);
                }
                for (String raw : s.getStringList("drops")) {
                    Drop dr = Drop.parse(raw);
                    if (dr != null) {
                        d.drops.add(dr);
                    }
                }
                d.price = new ArrayList<>(s.getStringList("price"));
                d.duration = s.getLong("duration", 0L);
                defs.put(id, d);
            }
        }
        ConfigurationSection ss = y.getConfigurationSection("spawners");
        if (ss != null) {
            for (String id : ss.getKeys(false)) {
                ConfigurationSection s = ss.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                World w = Bukkit.getWorld(s.getString("world", ""));
                if (w == null) {
                    continue;
                }
                Spawner sp = new Spawner();
                sp.id = id;
                sp.def = s.getString("def", "");
                sp.loc = new Location(w, s.getDouble("x"), s.getDouble("y"), s.getDouble("z"));
                sp.max = Math.max(1, s.getInt("max", 2));
                sp.respawn = Math.max(1, s.getInt("respawn", 60));
                sp.radius = Math.max(0.0, s.getDouble("radius", 6.0));
                sp.active = s.getBoolean("active", true);
                for (String u : s.getStringList("alive")) {
                    try {
                        sp.alive.add(UUID.fromString(u));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
                for (Long t : s.getLongList("due")) {
                    sp.due.add(t);
                }
                spawners.put(id, sp);
            }
        }
        ConfigurationSection ks = y.getConfigurationSection("contracts");
        if (ks != null) {
            for (String u : ks.getKeys(false)) {
                try {
                    UUID owner = UUID.fromString(u);
                    List<Contract> list = new ArrayList<>();
                    for (String raw : ks.getStringList(u)) {
                        String[] p = raw.split("\\|");
                        Contract c = new Contract();
                        c.def = p[0];
                        c.until = Long.parseLong(p[1]);
                        list.add(c);
                    }
                    if (!list.isEmpty()) {
                        contracts.put(owner, list);
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
        pl.getLogger().info("Завантажено ворогів/найманців: " + defs.size() + ", спавнерів: " + spawners.size());
    }

    void save() {
        dirty = false;
        YamlConfiguration y = new YamlConfiguration();
        for (Def d : defs.values()) {
            String b = "creatures." + d.id + ".";
            y.set(b + "name", d.name);
            y.set(b + "type", d.type);
            y.set(b + "behavior", d.behavior);
            y.set(b + "health", d.health);
            y.set(b + "damage", d.damage);
            y.set(b + "speed", d.speed);
            y.set(b + "armor", d.armor);
            y.set(b + "scale", d.scale);
            y.set(b + "baby", d.baby);
            y.set(b + "glow", d.glow);
            y.set(b + "no-burn", d.noBurn);
            y.set(b + "boss", d.boss);
            y.set(b + "ally", d.ally);
            y.set(b + "vanilla-drops", d.vanillaDrops);
            y.set(b + "skin", d.skin);
            y.set(b + "say-attack", d.sayAttack);
            y.set(b + "say-death", d.sayDeath);
            y.set(b + "say-idle", d.sayIdle);
            y.set(b + "say-hire", d.sayHire);
            y.set(b + "idle-min", d.idleMin);
            y.set(b + "idle-max", d.idleMax);
            y.set(b + "chat-radius", d.chatRadius);
            y.set(b + "xp", d.xp);
            y.set(b + "hit-effect", d.hitEffect);
            y.set(b + "commands", d.commands);
            y.set(b + "gear", List.of(d.gear));
            List<String> drops = new ArrayList<>();
            for (Drop dr : d.drops) {
                drops.add(dr.encode());
            }
            y.set(b + "drops", drops);
            y.set(b + "price", d.price);
            y.set(b + "duration", d.duration);
        }
        for (Spawner s : spawners.values()) {
            String b = "spawners." + s.id + ".";
            y.set(b + "def", s.def);
            y.set(b + "world", s.loc.getWorld().getName());
            y.set(b + "x", s.loc.getX());
            y.set(b + "y", s.loc.getY());
            y.set(b + "z", s.loc.getZ());
            y.set(b + "max", s.max);
            y.set(b + "respawn", s.respawn);
            y.set(b + "radius", s.radius);
            y.set(b + "active", s.active);
            y.set(b + "alive", s.alive.stream().map(UUID::toString).toList());
            y.set(b + "due", s.due);
        }
        for (Map.Entry<UUID, List<Contract>> en : contracts.entrySet()) {
            List<String> list = new ArrayList<>();
            for (Contract c : en.getValue()) {
                list.add(c.def + "|" + c.until);
            }
            y.set("contracts." + en.getKey(), list);
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().severe("Не вдалося зберегти creatures.yml: " + ex.getMessage());
        }
    }

    // ============================================================ spawning

    private void attr(LivingEntity le, Attribute a, double v) {
        AttributeInstance ai = le.getAttribute(a);
        if (ai != null) {
            ai.setBaseValue(v);
        }
    }

    LivingEntity spawn(Def d, Location loc, UUID owner, String spawnerId) {
        String t = validType(d.type);
        if (t == null) {
            return null;
        }
        Entity en = loc.getWorld().spawnEntity(loc, EntityType.valueOf(t));
        if (!(en instanceof LivingEntity le)) {
            en.remove();
            return null;
        }
        le.customName(QuestNPC.colored(d.name));
        le.setCustomNameVisible(true);
        attr(le, Attribute.MAX_HEALTH, Math.max(1.0, d.health));
        le.setHealth(Math.max(1.0, d.health));
        if (d.damage >= 0) {
            attr(le, Attribute.ATTACK_DAMAGE, d.damage);
        }
        if (d.behavior.equals("guard")) {
            attr(le, Attribute.MOVEMENT_SPEED, 0.0);
        } else if (d.speed >= 0) {
            attr(le, Attribute.MOVEMENT_SPEED, d.speed);
        }
        if (d.armor >= 0) {
            attr(le, Attribute.ARMOR, d.armor);
        }
        if (d.scale > 0 && d.scale != 1.0) {
            attr(le, Attribute.SCALE, Math.max(0.0625, Math.min(16.0, d.scale)));
        }
        if (le instanceof Ageable a) {
            if (d.baby) {
                a.setBaby();
            } else {
                a.setAdult();
            }
        }
        if (d.glow) {
            le.setGlowing(true);
        }
        EntityEquipment eq = le.getEquipment();
        if (eq != null) {
            for (int i = 0; i < 6; i++) {
                if (!d.gear[i].isBlank()) {
                    try {
                        eq.setItem(GEAR_SLOTS[i], pl.decode(d.gear[i]));
                    } catch (RuntimeException ex) {
                        pl.getLogger().warning("Пошкоджений предмет одягу в ворога " + d.id);
                    }
                }
                eq.setDropChance(GEAR_SLOTS[i], 0f);
            }
        }
        if (!d.skin.isBlank() && d.gear[0].isBlank() && eq != null) {
            applySkinHead(le, d.skin);
        }
        le.setRemoveWhenFarAway(false);
        le.setPersistent(!d.ally);
        le.getPersistentDataContainer().set(keyDef, PersistentDataType.STRING, d.id);
        if (spawnerId != null) {
            le.getPersistentDataContainer().set(keySpawner, PersistentDataType.STRING, spawnerId);
        }
        if (owner != null) {
            le.getPersistentDataContainer().set(keyOwner, PersistentDataType.STRING, owner.toString());
        }
        if (d.boss && !d.ally) {
            BossBar bar = BossBar.bossBar(QuestNPC.colored(d.name), 1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
            bars.put(le.getUniqueId(), bar);
        }
        return le;
    }

    private Location scatter(Spawner s) {
        World w = s.loc.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 20; i++) {
            double ang = r.nextDouble() * Math.PI * 2;
            double dist = r.nextDouble() * s.radius;
            int x = (int) Math.floor(s.loc.getX() + Math.cos(ang) * dist);
            int z = (int) Math.floor(s.loc.getZ() + Math.sin(ang) * dist);
            for (int d = 0; d <= 4; d++) {
                for (int sign = 1; sign >= -1; sign -= 2) {
                    int y = s.loc.getBlockY() + d * sign;
                    Block feet = w.getBlockAt(x, y, z);
                    if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable()
                            && !feet.getRelative(0, 1, 0).isLiquid()
                            && !feet.getRelative(0, -1, 0).isPassable() && !feet.getRelative(0, -1, 0).isLiquid()) {
                        return new Location(w, x + 0.5, y, z + 0.5);
                    }
                }
            }
        }
        return s.loc.clone();
    }

    private void tickSpawners() {
        long now = System.currentTimeMillis();
        double range = pl.getConfig().getDouble("creatures.spawner-range", 56.0);
        for (Spawner s : new ArrayList<>(spawners.values())) {
            World w = s.loc.getWorld();
            Def d = defs.get(s.def);
            if (!s.active || w == null || d == null) {
                continue;
            }
            if (!w.isChunkLoaded(s.loc.getBlockX() >> 4, s.loc.getBlockZ() >> 4)) {
                continue;
            }
            boolean changed = false;
            for (Iterator<UUID> it = s.alive.iterator(); it.hasNext(); ) {
                Entity en = w.getEntity(it.next());
                if (en == null || !en.isValid()) {
                    it.remove();
                    s.due.add(now + s.respawn * 1000L);
                    changed = true;
                }
            }
            boolean near = false;
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(s.loc) <= range * range) {
                    near = true;
                    break;
                }
            }
            if (!near) {
                continue;
            }
            while (s.alive.size() + s.due.size() < s.max) {
                s.due.add(0L);
                changed = true;
            }
            for (Iterator<Long> it = s.due.iterator(); it.hasNext() && s.alive.size() < s.max; ) {
                if (it.next() > now) {
                    continue;
                }
                LivingEntity le = spawn(d, scatter(s), null, s.id);
                if (le != null) {
                    s.alive.add(le.getUniqueId());
                    it.remove();
                    changed = true;
                }
            }
            double leash = s.radius + 16.0;
            for (UUID u : s.alive) {
                Entity en = w.getEntity(u);
                if (en instanceof Mob m && en.getLocation().distanceSquared(s.loc) > leash * leash) {
                    m.setTarget(null);
                    m.getPathfinder().moveTo(s.loc);
                }
            }
            if (changed) {
                dirty = true;
            }
        }
    }

    // ============================================================ skin + speech

    /** Голова гравця на моба: профіль з нікнеймом довантажується асинхронно. */
    private void applySkinHead(LivingEntity le, String nick) {
        EntityEquipment eq = le.getEquipment();
        if (eq == null) {
            return;
        }
        ItemStack cached = heads.get(nick.toLowerCase(Locale.ROOT));
        if (cached != null) {
            eq.setHelmet(cached.clone());
            eq.setDropChance(EquipmentSlot.HEAD, 0f);
            return;
        }
        com.destroystokyo.paper.profile.PlayerProfile profile = Bukkit.createProfile(nick);
        profile.update().thenAccept(res -> pl.sync(() -> {
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            if (head.getItemMeta() instanceof SkullMeta sm) {
                sm.setPlayerProfile(res == null ? profile : res);
                head.setItemMeta(sm);
            }
            heads.put(nick.toLowerCase(Locale.ROOT), head);
            if (le.isValid()) {
                le.getEquipment().setHelmet(head.clone());
                le.getEquipment().setDropChance(EquipmentSlot.HEAD, 0f);
            }
        })).exceptionally(ex -> {
            pl.getLogger().warning("Не вдалося завантажити скін '" + nick + "': " + ex.getMessage());
            return null;
        });
    }

    /** Репліка в локальному чаті: бачать лише гравці поруч. {player} = ім'я гравця, якщо відоме. */
    private void say(Entity who, Def d, List<String> lines, String player) {
        if (lines == null || lines.isEmpty() || who == null) {
            return;
        }
        String line = lines.get(ThreadLocalRandom.current().nextInt(lines.size()))
                .replace("{player}", player == null ? "" : player);
        Component msg = Component.empty().append(QuestNPC.colored(d.name)).append(QuestNPC.colored("&7: &f" + line));
        double r2 = (double) d.chatRadius * d.chatRadius;
        for (Player p : who.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(who.getLocation()) <= r2) {
                p.sendMessage(msg);
            }
        }
    }

    private Player nearestPlayer(Entity e, double range) {
        Player best = null;
        double bd = range * range;
        for (Player p : e.getWorld().getPlayers()) {
            double dd = p.getLocation().distanceSquared(e.getLocation());
            if (dd <= bd) {
                bd = dd;
                best = p;
            }
        }
        return best;
    }

    private void idleSay(UUID id, long now) {
        Entity e = Bukkit.getEntity(id);
        String did = e == null ? null : defIdOf(e);
        Def d = did == null ? null : defs.get(did);
        if (d == null || d.sayIdle.isEmpty() || !e.isValid()) {
            return;
        }
        Long due = nextSay.get(id);
        if (due == null) {
            nextSay.put(id, now + (d.idleMin + ThreadLocalRandom.current().nextInt(d.idleMax - d.idleMin + 1)) * 1000L);
            return;
        }
        if (now < due) {
            return;
        }
        Player near = nearestPlayer(e, d.chatRadius);
        if (near != null) {
            say(e, d, d.sayIdle, near.getName());
        }
        nextSay.put(id, now + (d.idleMin + ThreadLocalRandom.current().nextInt(d.idleMax - d.idleMin + 1)) * 1000L);
    }

    private void tickSpeech() {
        long now = System.currentTimeMillis();
        for (List<Contract> list : contracts.values()) {
            for (Contract c : list) {
                if (c.entity != null) {
                    idleSay(c.entity, now);
                }
            }
        }
        for (Spawner sp : spawners.values()) {
            for (UUID u : sp.alive) {
                idleSay(u, now);
            }
        }
        nextSay.keySet().removeIf(u -> Bukkit.getEntity(u) == null);
        lastAttackSay.keySet().removeIf(u -> Bukkit.getEntity(u) == null);
    }

    private void tickBars() {
        for (Iterator<Map.Entry<UUID, BossBar>> it = bars.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, BossBar> en = it.next();
            Entity e = Bukkit.getEntity(en.getKey());
            if (!(e instanceof LivingEntity le) || !le.isValid()) {
                if (e != null) {
                    for (Player p : Bukkit.getOnlinePlayers()) {
                        p.hideBossBar(en.getValue());
                    }
                    it.remove();
                }
                continue;
            }
            AttributeInstance mh = le.getAttribute(Attribute.MAX_HEALTH);
            double max = mh == null ? 20.0 : mh.getValue();
            en.getValue().progress((float) Math.max(0.0, Math.min(1.0, le.getHealth() / max)));
            for (Player p : le.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(le.getLocation()) <= 40 * 40) {
                    p.showBossBar(en.getValue());
                } else {
                    p.hideBossBar(en.getValue());
                }
            }
        }
    }

    // ============================================================ events

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity le = e.getEntity();
        String id = defIdOf(le);
        if (id == null) {
            return;
        }
        String sp = le.getPersistentDataContainer().get(keySpawner, PersistentDataType.STRING);
        if (sp != null) {
            Spawner s = spawners.get(sp);
            if (s != null) {
                s.alive.remove(le.getUniqueId());
                s.due.add(System.currentTimeMillis() + s.respawn * 1000L);
                dirty = true;
            }
        }
        BossBar bar = bars.remove(le.getUniqueId());
        if (bar != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(bar);
            }
        }
        Map<UUID, Long> dm = damagers.remove(le.getUniqueId());
        Def d = defs.get(id);
        if (d == null) {
            return;
        }
        Player lastHitter = le.getKiller() != null ? le.getKiller() : nearestPlayer(le, d.chatRadius);
        say(le, d, d.sayDeath, lastHitter == null ? "" : lastHitter.getName());
        nextSay.remove(le.getUniqueId());
        if (d.ally) {
            UUID owner = ownerOf(le);
            e.getDrops().clear();
            e.setDroppedExp(0);
            if (owner != null) {
                List<Contract> list = contracts.get(owner);
                if (list != null) {
                    list.removeIf(c -> le.getUniqueId().equals(c.entity));
                    if (list.isEmpty()) {
                        contracts.remove(owner);
                    }
                    dirty = true;
                }
                Player o = Bukkit.getPlayer(owner);
                if (o != null) {
                    o.sendMessage(pl.text("&cТвій найманець загинув: &f" + stripName(d)));
                }
            }
            return;
        }
        if (!d.vanillaDrops) {
            e.getDrops().clear();
            e.setDroppedExp(0);
        }
        if (d.xp > 0) {
            e.setDroppedExp(d.xp);
        }
        long now = System.currentTimeMillis();
        List<Player> credit = new ArrayList<>();
        if (dm != null) {
            for (Map.Entry<UUID, Long> en : dm.entrySet()) {
                if (now - en.getValue() > 120_000L) {
                    continue;
                }
                Player p = Bukkit.getPlayer(en.getKey());
                if (p != null && p.isOnline() && !credit.contains(p)) {
                    credit.add(p);
                }
            }
        }
        Player killer = le.getKiller();
        if (killer != null && !credit.contains(killer)) {
            credit.add(killer);
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (Drop dr : d.drops) {
            if (rnd.nextDouble() * 100.0 >= dr.chance) {
                continue;
            }
            int amount = dr.min + rnd.nextInt(Math.max(0, dr.max - dr.min) + 1);
            ItemStack it = dropItem(dr, amount);
            if (it == null) {
                continue;
            }
            if (dr.quest.isBlank()) {
                e.getDrops().add(it);
            } else {
                for (Player p : credit) {
                    if (pl.questActive(p, dr.quest)) {
                        giveVisible(p, le.getLocation(), it.clone());
                    }
                }
            }
        }
        for (Player p : credit) {
            for (String c : d.commands) {
                if (!c.isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c.replace("{player}", p.getName()));
                }
            }
            pl.actionProgress(p, "killc", 1, sg -> sg.targets.isBlank() || sg.targets.equalsIgnoreCase(id));
            pl.achievements.onCustomKill(p, id);
        }
    }

    private String stripName(Def d) {
        return d.name.replaceAll("&[0-9a-fk-orA-FK-OR]|&#[0-9a-fA-F]{6}|<[^>]*>", "");
    }

    private ItemStack dropItem(Drop dr, int amount) {
        ItemStack it;
        try {
            if (!dr.stack.isBlank()) {
                it = pl.decode(dr.stack);
            } else {
                Material m = Material.matchMaterial(dr.material);
                if (m == null) {
                    return null;
                }
                it = new ItemStack(m);
            }
        } catch (RuntimeException ex) {
            return null;
        }
        it.setAmount(Math.max(1, Math.min(amount, it.getMaxStackSize())));
        return it;
    }

    /** Предмет, який бачить і може підібрати тільки цей гравець. */
    private void giveVisible(Player p, Location at, ItemStack it) {
        Item item = at.getWorld().dropItem(at, it, i -> {
            i.setVisibleByDefault(false);
            i.setOwner(p.getUniqueId());
        });
        p.showEntity(pl, item);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamaged(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        // хто завдав шкоди: гравець, його снаряд або його найманець
        Entity src = e.getDamager();
        if (src instanceof Projectile pr && pr.getShooter() instanceof Entity sh) {
            src = sh;
        }
        Player who = null;
        if (src instanceof Player p) {
            who = p;
        } else if (defIdOf(src) != null) {
            UUID o = ownerOf(src);
            if (o != null) {
                who = Bukkit.getPlayer(o);
            }
        }
        String vid = defIdOf(victim);
        if (vid != null && who != null) {
            damagers.computeIfAbsent(victim.getUniqueId(), k -> new HashMap<>()).put(who.getUniqueId(), System.currentTimeMillis());
            Def vd = defs.get(vid);
            if (vd != null && !vd.ally && victim instanceof Mob m) {
                if (vd.behavior.equals("neutral")) {
                    victim.getPersistentDataContainer().set(keyProvoked, PersistentDataType.BYTE, (byte) 1);
                    m.setTarget(who);
                } else if (vd.behavior.equals("coward")) {
                    AttributeInstance mh = victim.getAttribute(Attribute.MAX_HEALTH);
                    double max = mh == null ? 20.0 : mh.getValue();
                    if (victim.getHealth() - e.getFinalDamage() < max * 0.3) {
                        m.setTarget(null);
                        Location away = victim.getLocation().toVector()
                                .subtract(who.getLocation().toVector()).normalize().multiply(14).toLocation(victim.getWorld())
                                .add(victim.getLocation());
                        m.getPathfinder().moveTo(away);
                        victim.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 100, 1, false, false));
                    }
                }
            }
        }
        // ефект при ударі істоти
        String did = defIdOf(src);
        if (did != null) {
            Def sd = defs.get(did);
            if (sd != null && !sd.sayAttack.isEmpty()) {
                long nowMs = System.currentTimeMillis();
                Long last = lastAttackSay.get(src.getUniqueId());
                if (last == null || nowMs - last > 8000L) {
                    lastAttackSay.put(src.getUniqueId(), nowMs);
                    say(src, sd, sd.sayAttack, victim instanceof Player vp ? vp.getName() : (who == null ? "" : who.getName()));
                }
            }
            if (sd != null && !sd.hitEffect.isBlank()) {
                String[] p = sd.hitEffect.split(":");
                PotionEffectType t = effectType(p[0].trim());
                if (t != null) {
                    int sec = p.length > 1 ? Math.max(1, intOf(p[1], 5)) : 5;
                    int amp = p.length > 2 ? Math.max(0, intOf(p[2], 0)) : 0;
                    victim.addPotionEffect(new PotionEffect(t, sec * 20, amp));
                }
            }
        }
    }

    /** Не б'ємо своїх: найманець не шкодить власнику, власник не шкодить найманцю. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFriendly(EntityDamageByEntityEvent e) {
        Entity src = e.getDamager();
        if (src instanceof Projectile pr && pr.getShooter() instanceof Entity sh) {
            src = sh;
        }
        UUID srcOwner = defIdOf(src) != null ? ownerOf(src) : null;
        UUID victimOwner = defIdOf(e.getEntity()) != null ? ownerOf(e.getEntity()) : null;
        if (srcOwner != null && e.getEntity() instanceof Player p && p.getUniqueId().equals(srcOwner)) {
            e.setCancelled(true);
        } else if (victimOwner != null && src instanceof Player p && p.getUniqueId().equals(victimOwner)) {
            e.setCancelled(true);
        } else if (srcOwner != null && victimOwner != null) {
            e.setCancelled(true); // найманці не б'ють одне одного
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        String id = defIdOf(e.getEntity());
        if (id == null) {
            return;
        }
        Def d = defs.get(id);
        LivingEntity target = e.getTarget();
        if (d == null || target == null) {
            return;
        }
        if (d.ally) {
            boolean okTarget = !(target instanceof Player) && (target instanceof Enemy
                    || (defIdOf(target) != null && ownerOf(target) == null));
            if (!okTarget) {
                e.setCancelled(true);
            }
            return;
        }
        if (d.behavior.equals("neutral") && target instanceof Player
                && !e.getEntity().getPersistentDataContainer().has(keyProvoked, PersistentDataType.BYTE)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) {
        String id = defIdOf(e.getEntity());
        if (id == null) {
            return;
        }
        Def d = defs.get(id);
        if (d != null && d.noBurn) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            List<Contract> list = contracts.get(p.getUniqueId());
            if (list != null && p.isOnline()) {
                for (Contract c : new ArrayList<>(list)) {
                    summon(p, c);
                }
            }
        }, 60L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        List<Contract> list = contracts.get(e.getPlayer().getUniqueId());
        if (list != null) {
            for (Contract c : list) {
                removeEntity(c.entity);
                c.entity = null;
            }
        }
    }

    // ============================================================ mercenaries

    private int activeContracts(UUID owner) {
        List<Contract> l = contracts.get(owner);
        return l == null ? 0 : l.size();
    }

    private void summon(Player owner, Contract c) {
        Def d = defs.get(c.def);
        if (d == null) {
            return;
        }
        Location at = owner.getLocation().add(1.2, 0, 1.2);
        LivingEntity le = spawn(d, at, owner.getUniqueId(), null);
        if (le != null) {
            c.entity = le.getUniqueId();
        }
    }

    /** Наймає найманця. charge = true знімає ціну з інвентаря. */
    boolean hire(Player p, String defId, boolean charge) {
        Def d = defs.get(defId);
        if (d == null || !d.ally) {
            p.sendMessage(pl.text("&cТакого найманця немає."));
            return false;
        }
        int max = pl.getConfig().getInt("mercs.max-per-player", 2);
        if (activeContracts(p.getUniqueId()) >= max) {
            p.sendMessage(pl.text("&cУ тебе вже є максимум найманців (" + max + "). Звільни когось: /mercs"));
            return false;
        }
        if (charge && !d.price.isEmpty()) {
            for (String s : d.price) {
                String[] a = s.split(":");
                Material m = Material.matchMaterial(a[0].trim());
                int n = a.length > 1 ? Math.max(1, intOf(a[1], 1)) : 1;
                if (m != null && !p.getInventory().containsAtLeast(new ItemStack(m), n)) {
                    p.sendMessage(pl.text("&cНе вистачає: &f" + n + " x " + m.name()));
                    return false;
                }
            }
            for (String s : d.price) {
                String[] a = s.split(":");
                Material m = Material.matchMaterial(a[0].trim());
                int n = a.length > 1 ? Math.max(1, intOf(a[1], 1)) : 1;
                if (m != null) {
                    p.getInventory().removeItem(new ItemStack(m, n));
                }
            }
        }
        Contract c = new Contract();
        c.def = defId;
        c.until = d.duration > 0 ? System.currentTimeMillis() + d.duration * 1000L : 0L;
        contracts.computeIfAbsent(p.getUniqueId(), k -> new ArrayList<>()).add(c);
        summon(p, c);
        dirty = true;
        p.sendMessage(pl.text("&aТи найняв: &f" + stripName(d)
                + (d.duration > 0 ? " &7(на " + QuestNPC.fmtDuration(d.duration) + ")" : "")));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        pl.achievements.onHire(p);
        if (c.entity != null) {
            say(Bukkit.getEntity(c.entity), d, d.sayHire, p.getName());
        }
        return true;
    }

    String priceText(Def d) {
        if (d.price.isEmpty()) {
            return "безкоштовно";
        }
        List<String> out = new ArrayList<>();
        for (String s : d.price) {
            String[] a = s.split(":");
            out.add((a.length > 1 ? a[1].trim() : "1") + " x " + a[0].trim());
        }
        return String.join(", ", out);
    }

    private void tickMercs() {
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, List<Contract>> en : new ArrayList<>(contracts.entrySet())) {
            Player o = Bukkit.getPlayer(en.getKey());
            if (o == null || !o.isOnline()) {
                continue;
            }
            for (Contract c : new ArrayList<>(en.getValue())) {
                Def d = defs.get(c.def);
                if (d == null || (c.until > 0 && c.until < now)) {
                    removeEntity(c.entity);
                    en.getValue().remove(c);
                    dirty = true;
                    if (d != null) {
                        o.sendMessage(pl.text("&7Контракт з найманцем &f" + stripName(d) + " &7закінчився."));
                    }
                    continue;
                }
                Entity ent = c.entity == null ? null : Bukkit.getEntity(c.entity);
                if (ent == null || !ent.isValid()) {
                    summon(o, c);
                    continue;
                }
                if (!(ent instanceof Mob m)) {
                    continue;
                }
                double dist2 = ent.getWorld().equals(o.getWorld()) ? ent.getLocation().distanceSquared(o.getLocation()) : -1;
                if (dist2 < 0 || dist2 > 30 * 30) {
                    ent.teleport(o.getLocation().add(1.2, 0, 1.2));
                    continue;
                }
                LivingEntity tgt = m.getTarget();
                boolean bad = tgt == null || !tgt.isValid() || tgt instanceof Player
                        || tgt.getLocation().distanceSquared(o.getLocation()) > 20 * 20;
                if (bad) {
                    m.setTarget(null);
                    LivingEntity found = findTarget(o, ent);
                    if (found != null) {
                        m.setTarget(found);
                    }
                }
                if (m.getTarget() == null && dist2 > 25) {
                    m.getPathfinder().moveTo(o.getLocation(), 1.2);
                }
            }
            if (en.getValue().isEmpty()) {
                contracts.remove(en.getKey());
            }
        }
    }

    private LivingEntity findTarget(Player owner, Entity merc) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (Entity n : owner.getNearbyEntities(12, 6, 12)) {
            if (!(n instanceof LivingEntity le) || n == merc || n instanceof Player) {
                continue;
            }
            boolean hostile = le instanceof Enemy || (defIdOf(le) != null && ownerOf(le) == null
                    && !isAllyDef(defIdOf(le)));
            if (!hostile) {
                continue;
            }
            double d = n.getLocation().distanceSquared(owner.getLocation());
            if (d < bd) {
                bd = d;
                best = le;
            }
        }
        return best;
    }

    private boolean isAllyDef(String id) {
        Def d = defs.get(id);
        return d != null && d.ally;
    }

    void dismissAll(Player p) {
        List<Contract> list = contracts.remove(p.getUniqueId());
        if (list != null) {
            for (Contract c : list) {
                removeEntity(c.entity);
            }
            dirty = true;
        }
    }

    void openMercs(Player p) {
        List<Contract> list = contracts.get(p.getUniqueId());
        List<ActionButton> buttons = new ArrayList<>();
        if (list != null) {
            for (Contract c : new ArrayList<>(list)) {
                Def d = defs.get(c.def);
                if (d == null) {
                    continue;
                }
                String left = c.until > 0 ? " &8(" + QuestNPC.fmtDuration(Math.max(0, (c.until - System.currentTimeMillis()) / 1000)) + ")" : "";
                buttons.add(pl.btn("&cЗвільнити: &f" + stripName(d) + left, v -> pl.sync(() -> {
                    List<Contract> l = contracts.get(p.getUniqueId());
                    if (l != null && l.remove(c)) {
                        removeEntity(c.entity);
                        dirty = true;
                        p.sendMessage(pl.text("&7Ти звільнив найманця: &f" + stripName(d)));
                    }
                    openMercs(p);
                })));
            }
        }
        if (buttons.isEmpty()) {
            buttons.add(pl.btn("&7У тебе немає найманців", null));
        }
        pl.showMenu(p, "&6Мої найманці", "Найманців: " + (list == null ? 0 : list.size())
                + " з " + pl.getConfig().getInt("mercs.max-per-player", 2)
                + ". Їх наймають у NPC.", List.of(), buttons, null);
    }

    // ============================================================ editor

    private Def newDef(String name) {
        String base = QuestNPC.slug(name);
        if (base.isEmpty()) {
            base = "enemy";
        }
        String id = base;
        int n = 2;
        while (defs.containsKey(id)) {
            id = base + "-" + n++;
        }
        Def d = new Def();
        d.id = id;
        d.name = name;
        defs.put(id, d);
        dirty = true;
        return d;
    }

    void openList(Player p) {
        List<ActionButton> buttons = new ArrayList<>();
        buttons.add(pl.btn("&a+ Новий ворог або найманець", v -> pl.sync(() -> openNew(p))));
        buttons.add(pl.btn("&bСпавнери (" + spawners.size() + ")", v -> pl.sync(() -> openSpawners(p))));
        for (Def d : defs.values()) {
            buttons.add(pl.btn((d.ally ? "&6[найманець] " : "&f") + d.name + " &8(" + d.id + ")",
                    v -> pl.sync(() -> openEditor(p, d))));
        }
        pl.showMenu(p, "&5Вороги й найманці", "Створені: " + defs.size()
                + ". Ворога можна поставити спавнером, а найманця найняти в NPC.", List.of(), buttons, null);
    }

    private void openNew(Player p) {
        List<DialogInput> in = List.of(pl.line("cname", "Назва (напр. &cРозбійник)", "&cРозбійник", 80));
        pl.showMenu(p, "&aНовий ворог", "Тип, здоров'я й решту налаштуєш у редакторі.", in, List.of(
                pl.btn("&aСтворити", v -> pl.sync(() -> {
                    Def d = newDef(QuestNPC.clean(v.apply("cname"), "Розбійник"));
                    save();
                    openEditor(p, d);
                }))), () -> openList(p));
    }

    private boolean applyFields(Player p, Def d, Function<String, String> v) {
        String t = validType(QuestNPC.clean(v.apply("ctype"), d.type));
        if (t == null) {
            p.sendMessage(pl.text("&cНевідомий або заборонений тип істоти. Приклади: ZOMBIE, SKELETON, SPIDER, VINDICATOR, PIGLIN."));
            return false;
        }
        String beh = QuestNPC.clean(v.apply("beh"), d.behavior).toLowerCase(Locale.ROOT);
        boolean okBeh = false;
        for (String b : BEHAVIORS) {
            okBeh |= b.equals(beh);
        }
        if (!okBeh) {
            p.sendMessage(pl.text("&cПоведінка: aggressive, guard, neutral або coward."));
            return false;
        }
        String hit = QuestNPC.clean(v.apply("hit"), "");
        if (!hit.isEmpty() && effectType(hit.split(":")[0].trim()) == null) {
            p.sendMessage(pl.text("&cНевідомий ефект. Доступні: POISON, SLOWNESS, WEAKNESS, WITHER, HUNGER, BLINDNESS, NAUSEA, LEVITATION, MINING_FATIGUE."));
            return false;
        }
        d.name = QuestNPC.clean(v.apply("cname"), d.name);
        d.type = t;
        d.behavior = beh;
        d.health = Math.max(1.0, Math.min(1024.0, dbl(v.apply("hp"), d.health)));
        d.damage = dbl(v.apply("dmg"), -1.0);
        d.speed = dbl(v.apply("spd"), -1.0);
        d.armor = dbl(v.apply("arm"), -1.0);
        d.scale = Math.max(0.0625, Math.min(16.0, dbl(v.apply("scl"), 1.0)));
        d.xp = Math.max(0, intOf(v.apply("xp"), 0));
        d.hitEffect = hit;
        d.skin = QuestNPC.clean(v.apply("cskin"), "");
        d.commands = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("cmds"), "")));
        if (d.ally) {
            d.price = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("price"), "")));
            d.duration = QuestNPC.parseDuration(QuestNPC.clean(v.apply("dur"), "0"));
        }
        dirty = true;
        return true;
    }

    private String onOff(boolean b) {
        return b ? "&aтак" : "&cні";
    }

    void openEditor(Player p, Def d) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("cname", "Назва (кольори &, hex, градієнт)", d.name, 80));
        in.add(pl.line("ctype", "Тип істоти (ZOMBIE, SKELETON, SPIDER, VINDICATOR...)", d.type, 40));
        in.add(pl.line("cskin", "Скін: нік гравця (голова на моба; порожньо = без голови)", d.skin, 16));
        in.add(pl.line("hp", "Здоров'я", fmt(d.health), 8));
        in.add(pl.line("dmg", "Шкода (порожньо = стандартна)", d.damage < 0 ? "" : fmt(d.damage), 8));
        in.add(pl.line("spd", "Швидкість (порожньо = стандартна, звичайна ~0.23)", d.speed < 0 ? "" : fmt(d.speed), 8));
        in.add(pl.line("arm", "Броня (порожньо = стандартна)", d.armor < 0 ? "" : fmt(d.armor), 8));
        in.add(pl.line("scl", "Розмір (1 = звичайний, 2 = удвічі більший)", fmt(d.scale), 6));
        in.add(pl.line("beh", "Поведінка: aggressive / guard / neutral / coward", d.behavior, 12));
        in.add(pl.line("xp", "Досвід за вбивство", String.valueOf(d.xp), 6));
        in.add(pl.line("hit", "Ефект при ударі (напр. POISON:5:0 = отрута 5 с, рівень 1)", d.hitEffect, 40));
        in.add(pl.block("cmds", "Команди при смерті ({player} = той, хто бив), по рядку", String.join("\n", d.commands), 400));
        if (d.ally) {
            in.add(pl.block("price", "Ціна найму (рядки МАТЕРІАЛ:кількість, напр. GOLD_INGOT:5)", String.join("\n", d.price), 200));
            in.add(pl.line("dur", "Тривалість найму (напр. 30m, 2h; 0 = до звільнення)", d.duration <= 0 ? "0" : QuestNPC.fmtDuration(d.duration), 12));
        }
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&aЗберегти", v -> pl.sync(() -> {
            if (applyFields(p, d, v)) {
                save();
                p.sendMessage(pl.text("&aЗбережено."));
            }
            openEditor(p, d);
        })));
        b.add(pl.btn("Малюк: " + onOff(d.baby), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.baby = !d.baby;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("Світиться: " + onOff(d.glow), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.glow = !d.glow;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("Не горить на сонці: " + onOff(d.noBurn), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.noBurn = !d.noBurn;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("Шкала здоров'я (бос): " + onOff(d.boss), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.boss = !d.boss;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("Звичайний дроп: " + onOff(d.vanillaDrops), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.vanillaDrops = !d.vanillaDrops;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("Найманець (союзник): " + onOff(d.ally), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.ally = !d.ally;
            save();
            openEditor(p, d);
        })));
        b.add(pl.btn("&dФрази в чаті (" + (d.sayAttack.size() + d.sayDeath.size() + d.sayIdle.size() + d.sayHire.size()) + ")", v -> pl.sync(() -> {
            applyFields(p, d, v);
            save();
            openSay(p, d);
        })));
        b.add(pl.btn("&dОдяг і зброя", v -> pl.sync(() -> {
            applyFields(p, d, v);
            save();
            openGear(p, d);
        })));
        if (!d.ally) {
            b.add(pl.btn("&dЛут (" + d.drops.size() + ")", v -> pl.sync(() -> {
                applyFields(p, d, v);
                save();
                openDrops(p, d);
            })));
            b.add(pl.btn("&bСпавнер тут", v -> pl.sync(() -> {
                applyFields(p, d, v);
                save();
                openSpawnerNew(p, d);
            })));
        }
        b.add(pl.btn("&eПоказати тут (тест)", v -> pl.sync(() -> {
            applyFields(p, d, v);
            save();
            LivingEntity le = spawn(d, p.getLocation().add(p.getLocation().getDirection().multiply(3)), d.ally ? p.getUniqueId() : null, null);
            p.sendMessage(pl.text(le == null ? "&cНе вдалося створити істоту." : "&aТестову істоту створено (спавнера в неї немає, прибери командою /kill)."));
            openEditor(p, d);
        })));
        b.add(pl.btn("&cВидалити", v -> pl.sync(() -> {
            defs.remove(d.id);
            spawners.values().removeIf(s -> s.def.equals(d.id));
            save();
            openList(p);
        })));
        pl.showMenu(p, "&5" + (d.ally ? "Найманець: " : "Ворог: ") + d.id,
                "Назва: " + d.name + " &8(QuestNPC " + pl.getPluginMeta().getVersion() + ")", in, b, () -> openList(p));
    }

    // ---- вікна-комірки: одяг і лут ----

    private static final class GearHolder implements InventoryHolder {
        final Def def;
        Inventory inv;

        GearHolder(Def def) {
            this.def = def;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static final class LootHolder implements InventoryHolder {
        final Def def;
        final List<Drop> shown = new ArrayList<>();
        Inventory inv;

        LootHolder(Def def) {
            this.def = def;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private ItemStack pane() {
        ItemStack it = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        var m = it.getItemMeta();
        m.displayName(Component.text(" "));
        it.setItemMeta(m);
        return it;
    }

    private void openGear(Player p, Def d) {
        GearHolder h = new GearHolder(d);
        Inventory inv = Bukkit.createInventory(h, 9, Component.text("Голова | Груди | Штани | Боти | Зброя | Ліва рука"));
        h.inv = inv;
        for (int i = 0; i < 6; i++) {
            if (!d.gear[i].isBlank()) {
                try {
                    inv.setItem(i, pl.decode(d.gear[i]));
                } catch (RuntimeException ignored) {
                }
            }
        }
        for (int i = 6; i < 9; i++) {
            inv.setItem(i, pane());
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Клади предмети в комірки по порядку: голова, груди, штани, боти, зброя, ліва рука. Закрий вікно, щоб зберегти."));
    }

    private void openLootBox(Player p, Def d) {
        LootHolder h = new LootHolder(d);
        Inventory inv = Bukkit.createInventory(h, 54, Component.text("Лут: " + stripName(d)));
        h.inv = inv;
        int i = 0;
        for (Drop dr : d.drops) {
            if (i >= 54) {
                break;
            }
            ItemStack it = dropItem(dr, dr.max);
            if (it == null) {
                continue;
            }
            h.shown.add(dr);
            inv.setItem(i++, it);
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Перетягуй предмети у вікно: кількість у стаку = кількість луту. Закрий вікно, щоб зберегти. Шанс і квест змінюй у списку луту."));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onGuiClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof GearHolder
                && e.getClickedInventory() == e.getView().getTopInventory() && e.getSlot() >= 6) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onGuiDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof GearHolder) {
            for (int slot : e.getRawSlots()) {
                if (slot >= 6 && slot < 9) {
                    e.setCancelled(true);
                    return;
                }
            }
        }
    }

    @EventHandler
    public void onGuiClose(InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) {
            return;
        }
        InventoryHolder holder = e.getInventory().getHolder();
        if (holder instanceof GearHolder gh) {
            for (int i = 0; i < 6; i++) {
                ItemStack it = e.getInventory().getItem(i);
                gh.def.gear[i] = it == null || it.getType().isAir() ? "" : pl.encode(it.clone());
            }
            save();
            p.sendMessage(pl.text("&aОдяг збережено."));
            Bukkit.getScheduler().runTask(pl, () -> openEditor(p, gh.def));
        } else if (holder instanceof LootHolder lh) {
            List<Drop> old = new ArrayList<>(lh.def.drops);
            List<Drop> out = new ArrayList<>();
            for (ItemStack it : e.getInventory().getContents()) {
                if (it == null || it.getType().isAir()) {
                    continue;
                }
                Drop match = null;
                for (Drop dr : old) {
                    if (!lh.shown.contains(dr)) {
                        continue;
                    }
                    try {
                        ItemStack ref = dr.stack.isBlank() ? new ItemStack(Material.matchMaterial(dr.material)) : pl.decode(dr.stack);
                        if (ref.isSimilar(it)) {
                            match = dr;
                            break;
                        }
                    } catch (RuntimeException ignored) {
                    }
                }
                if (match != null) {
                    old.remove(match);
                    if (it.getAmount() != match.max) {
                        match.min = it.getAmount();
                        match.max = it.getAmount();
                    }
                    out.add(match);
                } else {
                    Drop dr = new Drop();
                    ItemStack one = it.clone();
                    one.setAmount(1);
                    dr.stack = pl.encode(one);
                    dr.material = it.getType().name();
                    dr.min = it.getAmount();
                    dr.max = it.getAmount();
                    out.add(dr);
                }
            }
            for (Drop dr : lh.def.drops) {
                if (!lh.shown.contains(dr)) {
                    out.add(dr);
                }
            }
            lh.def.drops = new ArrayList<>(out);
            save();
            p.sendMessage(pl.text("&aЛут збережено: " + lh.def.drops.size() + " предм."));
            Bukkit.getScheduler().runTask(pl, () -> openDrops(p, lh.def));
        }
    }

    private void openSay(Player p, Def d) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.block("sa", "Фрази при атаці (по одній в рядок; {player} = ім'я)", String.join("\n", d.sayAttack), 600));
        in.add(pl.block("sd", "Фрази при смерті", String.join("\n", d.sayDeath), 600));
        in.add(pl.block("si", "Фрази «просто так» (через випадкові проміжки)", String.join("\n", d.sayIdle), 600));
        if (d.ally) {
            in.add(pl.block("sh", "Фрази при наймі", String.join("\n", d.sayHire), 600));
        }
        in.add(pl.line("imin", "Пауза між фразами: від, секунд", String.valueOf(d.idleMin), 5));
        in.add(pl.line("imax", "до, секунд", String.valueOf(d.idleMax), 5));
        in.add(pl.line("crad", "Радіус локального чату, блоків", String.valueOf(d.chatRadius), 4));
        pl.showMenu(p, "&5Фрази: " + stripName(d), "Фраза обирається випадково з рядків. Її бачать лише гравці поруч.", in, List.of(
                pl.btn("&aЗберегти", v -> pl.sync(() -> {
                    d.sayAttack = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("sa"), "")));
                    d.sayDeath = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("sd"), "")));
                    d.sayIdle = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("si"), "")));
                    if (d.ally) {
                        d.sayHire = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("sh"), "")));
                    }
                    d.idleMin = Math.max(5, intOf(v.apply("imin"), 30));
                    d.idleMax = Math.max(d.idleMin, intOf(v.apply("imax"), 90));
                    d.chatRadius = Math.max(3, intOf(v.apply("crad"), 20));
                    save();
                    p.sendMessage(pl.text("&aФрази збережено."));
                    openEditor(p, d);
                }))), () -> openEditor(p, d));
    }

    private void openDrops(Player p, Def d) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("&a+ Відкрити вікно луту (перетягни предмети)", v -> pl.sync(() -> openLootBox(p, d))));
        int i = 1;
        for (Drop dr : d.drops) {
            String nm = dr.material;
            try {
                if (!dr.stack.isBlank()) {
                    nm = pl.itemNameStr(pl.decode(dr.stack));
                }
            } catch (RuntimeException ignored) {
            }
            b.add(pl.btn("&f" + i++ + ". " + nm + " &7" + dr.min + "-" + dr.max + " шт, " + fmt(dr.chance) + "%"
                    + (dr.quest.isBlank() ? "" : " &d[квест " + dr.quest + "]"), v -> pl.sync(() -> openDropEdit(p, d, dr))));
        }
        pl.showMenu(p, "&5Лут: " + d.name, "Якщо вказано квест, предмет отримує лише той, у кого цей квест активний, і бачить його тільки він.",
                List.of(), b, () -> openEditor(p, d));
    }

    private void openDropEdit(Player p, Def d, Drop dr) {
        List<DialogInput> in = new ArrayList<>();
        in.add(pl.line("chance", "Шанс, %", fmt(dr.chance), 6));
        in.add(pl.line("dmin", "Кількість від", String.valueOf(dr.min), 4));
        in.add(pl.line("dmax", "Кількість до", String.valueOf(dr.max), 4));
        in.add(pl.line("dquest", "Id квесту (порожньо = випадає всім)", dr.quest, 40));
        pl.showMenu(p, "&5Предмет луту", "Предмет береться з лівої руки при додаванні.", in, List.of(
                pl.btn("&aЗберегти", v -> pl.sync(() -> {
                    dr.chance = Math.max(0.0, Math.min(100.0, dbl(v.apply("chance"), 100.0)));
                    dr.min = Math.max(1, intOf(v.apply("dmin"), 1));
                    dr.max = Math.max(dr.min, intOf(v.apply("dmax"), dr.min));
                    String q = QuestNPC.clean(v.apply("dquest"), "").toLowerCase(Locale.ROOT);
                    if (!q.isEmpty() && !pl.hasQuest(q)) {
                        p.sendMessage(pl.text("&eУвага: квесту «" + q + "» ще немає."));
                    }
                    dr.quest = q;
                    save();
                    openDrops(p, d);
                })),
                pl.btn("&cВидалити предмет", v -> pl.sync(() -> {
                    d.drops.remove(dr);
                    save();
                    openDrops(p, d);
                }))), () -> openDrops(p, d));
    }

    // ---- спавнери ----

    private void openSpawnerNew(Player p, Def d) {
        List<DialogInput> in = List.of(
                pl.line("smax", "Скільки істот одночасно", "2", 3),
                pl.line("sresp", "Респавн, секунд", "60", 6),
                pl.line("srad", "Радіус появи, блоків", "6", 4));
        pl.showMenu(p, "&bСпавнер ворога «" + d.id + "»", "Спавнер буде створено там, де ти стоїш.", in, List.of(
                pl.btn("&aСтворити тут", v -> pl.sync(() -> {
                    Spawner s = new Spawner();
                    String id = d.id + "-" + (spawners.size() + 1);
                    while (spawners.containsKey(id)) {
                        id = d.id + "-" + (spawners.size() + 1 + ThreadLocalRandom.current().nextInt(1000));
                    }
                    s.id = id;
                    s.def = d.id;
                    s.loc = p.getLocation().clone();
                    s.max = Math.max(1, Math.min(50, intOf(v.apply("smax"), 2)));
                    s.respawn = Math.max(1, intOf(v.apply("sresp"), 60));
                    s.radius = Math.max(0.0, dbl(v.apply("srad"), 6.0));
                    spawners.put(id, s);
                    save();
                    p.sendMessage(pl.text("&aСпавнер створено: &f" + id));
                    openEditor(p, d);
                }))), () -> openEditor(p, d));
    }

    void openSpawners(Player p) {
        List<ActionButton> b = new ArrayList<>();
        for (Spawner s : spawners.values()) {
            b.add(pl.btn("&f" + s.id + " &7(" + s.def + ", " + s.alive.size() + "/" + s.max + ") " + (s.active ? "&aувімкнено" : "&cвимкнено"),
                    v -> pl.sync(() -> openSpawner(p, s))));
        }
        if (b.isEmpty()) {
            b.add(pl.btn("&7Спавнерів немає", null));
        }
        pl.showMenu(p, "&bСпавнери", "Створити спавнер можна в редакторі ворога («Спавнер тут»).", List.of(), b, () -> openList(p));
    }

    private void openSpawner(Player p, Spawner s) {
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn("Увімкнено: " + onOff(s.active), v -> pl.sync(() -> {
            s.active = !s.active;
            save();
            openSpawner(p, s);
        })));
        b.add(pl.btn("&eТелепортуватись", v -> pl.sync(() -> {
            p.teleportAsync(s.loc);
        })));
        b.add(pl.btn("&cПрибрати спавнер і його істот", v -> pl.sync(() -> {
            for (UUID u : s.alive) {
                removeEntity(u);
            }
            spawners.remove(s.id);
            save();
            openSpawners(p);
        })));
        pl.showMenu(p, "&bСпавнер " + s.id, "Ворог: " + s.def + ", " + s.max + " шт, респавн " + s.respawn + " с, радіус " + fmt(s.radius)
                + ", " + s.loc.getWorld().getName() + " " + s.loc.getBlockX() + " " + s.loc.getBlockY() + " " + s.loc.getBlockZ(),
                List.of(), b, () -> openSpawners(p));
    }

    // ============================================================ commands

    /** Підкоманди /mizkoprav: enemies, spawners, spawn, hire. Повертає true, якщо команду оброблено. */
    boolean command(CommandSender s, String[] a) {
        String sub = a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "enemies", "enemy" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Тільки для гравців.");
                    return true;
                }
                openList(p);
                return true;
            }
            case "spawners" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage("Тільки для гравців.");
                    return true;
                }
                openSpawners(p);
                return true;
            }
            case "spawn" -> {
                if (!(s instanceof Player p) || a.length < 2) {
                    s.sendMessage("§e/mizkoprav spawn <id ворога> (з гри)");
                    return true;
                }
                Def d = defs.get(a[1].toLowerCase(Locale.ROOT));
                if (d == null) {
                    s.sendMessage("§cТакого ворога немає. Список: /mizkoprav enemies");
                    return true;
                }
                spawn(d, p.getLocation(), d.ally ? p.getUniqueId() : null, null);
                s.sendMessage("§aСтворено: " + d.id);
                return true;
            }
            case "hire" -> {
                if (a.length < 2) {
                    s.sendMessage("§e/mizkoprav hire <id найманця> [гравець] §7- найняти безкоштовно (для нагород за квести)");
                    return true;
                }
                Player target = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : (s instanceof Player pp ? pp : null);
                if (target == null) {
                    s.sendMessage("§cГравця не знайдено.");
                    return true;
                }
                hire(target, a[1].toLowerCase(Locale.ROOT), false);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    List<String> defIds(boolean allyOnly) {
        List<String> out = new ArrayList<>();
        for (Def d : defs.values()) {
            if (!allyOnly || d.ally) {
                out.add(d.id);
            }
        }
        return out;
    }
}
