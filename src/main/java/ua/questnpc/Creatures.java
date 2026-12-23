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
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mannequin;
import org.bukkit.util.Vector;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.HashSet;
import java.util.Set;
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
        /** Група: з предметів однієї групи випадає лише ОДИН, за вагою (поле «шанс» = вага). */
        String group = "";

        String encode() {
            return chance + "|" + min + "|" + max + "|" + quest + "|" + material + "|" + stack + "|" + group;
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
                d.group = p.length > 6 ? p[6] : "";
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
        boolean playerModel;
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
        /** Ціна предметами: рядки «кількість|закодований предмет». */
        List<String> priceItems = new ArrayList<>();
        long duration;
        /** v0.13.0: здібності боса через кому (push,pull,smash,teleport,snare), перезарядка, репутація за вбивство. */
        String abilities = "";
        /** Фази боса: рядки «відсоток здоров'я|дія|значення» (summon, say, abilities, speed, heal, shield). */
        List<String> phases = new ArrayList<>();
        int abilityCd = 8;
        String repFaction = "";
        int repGain = 0;
        /** 0.25: модель BetterModel (назва .bbmodel без розширення; порожньо = ванільний вигляд). */
        String model = "";
        /** 0.25: власні звуки замість ванільних: "ambient=entity.ravager.ambient:0.6;hurt=...;death=..." */
        String voice = "";
        /** 0.25: постійні ефекти істоти, напр. DOLPHINS_GRACE:0, WATER_BREATHING:0 (через кому). */
        String effects = "";
        /** 0.25: водяна істота - швидка у воді, висихає на суші, мститься за вбитих водяних тварин. */
        boolean aquatic;
        /** 0.25: вогняна істота - іскрить, не боїться вогню, гасне від води, відкуповується вугіллям. */
        boolean fiery;
        /** 0.25: злодій - ударом краде річ з інвентаря і тікає в лаву. */
        boolean thief;
        /** 0.25: природний спавн у лаві / біля лави (Верхній світ і Незер). */
        boolean naturalLava;
        /** 0.25: троль - на сонці кам'яніє, статую розбивають киркою. */
        boolean troll;
        /** 0.25: природний спавн у темних печерах (а вночі - і на поверхні у naturalBiomes). */
        boolean naturalCave;
        /** 0.25: вихор - меч проходить крізь нього, шкодить лише кинуте; підхоплює речі й мобів. */
        boolean whirl;
        /** 0.26: мара - вночі приходить до безсонних, тікає від погляду, тисне зі спини, боїться світла й ліжка. */
        boolean mara;
        /** 0.26: грозовий блукач - під плащем-хмарою дощ б'є струмом, кличе блискавку; ланцюги можна розірвати. */
        boolean storm;
        /** 0.27: Дівча Трояндового Куща - бос-вартова з Печаті Виклику (кущ, арена, дві фази). */
        boolean rose;
        /** 0.28: Заблудлий - житель замеленого села: питає дорогу, іде за світлом, тане біля багаття чи дзвона. */
        boolean lost;
        boolean valk;
        /** 0.25: природний спавн. biomes: підрядки id біома через кому, «!» виключає, «*» будь-який; порожньо = вимкнено. */
        String naturalBiomes = "";
        boolean naturalWater;
        double naturalChance = 10.0;
        int naturalMax = 2;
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
        String mode = "follow";
        long lastRegen;
    }

    private final QuestNPC pl;
    private final NamespacedKey keyDef;
    private final NamespacedKey keySpawner;
    private final NamespacedKey keyOwner;
    private final NamespacedKey keyProvoked;
    private final NamespacedKey keyAlly;
    private final NamespacedKey keyRevenge;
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
        this.keyAlly = new NamespacedKey(plugin, "creature_ally");
        this.keyRevenge = new NamespacedKey(plugin, "creature_revenge");
        this.file = new File(plugin.getDataFolder(), "creatures.yml");
    }

    Decor decor;
    Dance dance;

    QuestNPC plugin() {
        return pl;
    }

    void start() {
        load();
        decor = new Decor(this);
        decor.start();
        dance = new Dance(this);
        dance.start();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickSpawners, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickMercs, 40L, 10L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickBars, 40L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickAbilities, 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickNatural, 200L, 200L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickAquatic, 40L, 4L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickFiery, 41L, 4L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickTroll, 43L, 10L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickWhirl, 44L, 2L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickMara, 46L, 4L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickStorm, 47L, 5L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickRose, 48L, 5L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickLost, 49L, 5L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickValk, 47L, 5L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickAfk, 100L, 40L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickVoice, 45L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickSpeech, 60L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickMannequins, 40L, 2L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            if (dirty) {
                save();
            }
        }, 200L, 200L);
    }

    void stop() {
        if (dance != null) {
            dance.stop();
        }
        for (Map.Entry<UUID, List<Contract>> en : contracts.entrySet()) {
            for (Contract c : en.getValue()) {
                removeEntity(c.entity);
                c.entity = null;
            }
        }
        for (UUID dv : drivers.values()) {
            removeEntity(dv);
        }
        drivers.clear();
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

    static PotionEffectType effectType(String name) {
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
            default -> org.bukkit.Registry.EFFECT.get(NamespacedKey.minecraft(name.toLowerCase(Locale.ROOT)));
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
                d.playerModel = s.getBoolean("player-model", false);
                d.sayAttack = new ArrayList<>(s.getStringList("say-attack"));
                d.sayDeath = new ArrayList<>(s.getStringList("say-death"));
                d.sayIdle = new ArrayList<>(s.getStringList("say-idle"));
                d.sayHire = new ArrayList<>(s.getStringList("say-hire"));
                d.idleMin = Math.max(5, s.getInt("idle-min", 30));
                d.idleMax = Math.max(d.idleMin, s.getInt("idle-max", 90));
                d.chatRadius = Math.max(3, s.getInt("chat-radius", 20));
                d.xp = s.getInt("xp", 0);
                d.abilities = s.getString("abilities", "");
                d.phases = new ArrayList<>(s.getStringList("phases"));
                d.abilityCd = Math.max(2, s.getInt("ability-cd", 8));
                d.repFaction = s.getString("rep-faction", "");
                d.repGain = s.getInt("rep-gain", 0);
                d.hitEffect = s.getString("hit-effect", "");
                d.model = s.getString("model", "");
                d.voice = s.getString("voice", "");
                d.effects = s.getString("effects", "");
                d.aquatic = s.getBoolean("aquatic", false);
                d.fiery = s.getBoolean("fiery", false);
                d.thief = s.getBoolean("thief", false);
                d.naturalLava = s.getBoolean("natural.lava", false);
                d.troll = s.getBoolean("troll", false);
                d.whirl = s.getBoolean("whirl", false);
                d.mara = s.getBoolean("mara", false);
                d.storm = s.getBoolean("storm", false);
                d.rose = s.getBoolean("rose", false);
                d.lost = s.getBoolean("lost", false);
                d.valk = s.getBoolean("valk", false);
                d.naturalCave = s.getBoolean("natural.cave", false);
                d.naturalBiomes = s.getString("natural.biomes", "");
                d.naturalWater = s.getBoolean("natural.water", false);
                d.naturalChance = s.getDouble("natural.chance", 10.0);
                d.naturalMax = Math.max(1, s.getInt("natural.max", 2));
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
                d.priceItems = new ArrayList<>(s.getStringList("price-items"));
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
                        if (p.length > 2) {
                            c.mode = p[2];
                        }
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
            y.set(b + "player-model", d.playerModel);
            y.set(b + "say-attack", d.sayAttack);
            y.set(b + "say-death", d.sayDeath);
            y.set(b + "say-idle", d.sayIdle);
            y.set(b + "say-hire", d.sayHire);
            y.set(b + "idle-min", d.idleMin);
            y.set(b + "idle-max", d.idleMax);
            y.set(b + "chat-radius", d.chatRadius);
            y.set(b + "xp", d.xp);
            y.set(b + "abilities", d.abilities);
            y.set(b + "phases", d.phases);
            y.set(b + "ability-cd", d.abilityCd);
            y.set(b + "rep-faction", d.repFaction);
            y.set(b + "rep-gain", d.repGain);
            y.set(b + "hit-effect", d.hitEffect);
            y.set(b + "model", d.model.isEmpty() ? null : d.model);
            y.set(b + "voice", d.voice.isEmpty() ? null : d.voice);
            y.set(b + "effects", d.effects.isEmpty() ? null : d.effects);
            y.set(b + "aquatic", d.aquatic ? Boolean.TRUE : null);
            y.set(b + "fiery", d.fiery ? Boolean.TRUE : null);
            y.set(b + "thief", d.thief ? Boolean.TRUE : null);
            y.set(b + "troll", d.troll ? Boolean.TRUE : null);
            y.set(b + "whirl", d.whirl ? Boolean.TRUE : null);
            y.set(b + "mara", d.mara ? Boolean.TRUE : null);
            y.set(b + "storm", d.storm ? Boolean.TRUE : null);
            y.set(b + "rose", d.rose ? Boolean.TRUE : null);
            y.set(b + "lost", d.lost ? Boolean.TRUE : null);
            y.set(b + "valk", d.valk ? Boolean.TRUE : null);
            if (!d.naturalBiomes.isEmpty()) {
                y.set(b + "natural.biomes", d.naturalBiomes);
                y.set(b + "natural.water", d.naturalWater);
                y.set(b + "natural.lava", d.naturalLava);
                y.set(b + "natural.cave", d.naturalCave);
                y.set(b + "natural.chance", d.naturalChance);
                y.set(b + "natural.max", d.naturalMax);
            }
            y.set(b + "commands", d.commands);
            y.set(b + "gear", List.of(d.gear));
            List<String> drops = new ArrayList<>();
            for (Drop dr : d.drops) {
                drops.add(dr.encode());
            }
            y.set(b + "drops", drops);
            y.set(b + "price", d.price);
            y.set(b + "price-items", d.priceItems);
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
                list.add(c.def + "|" + c.until + "|" + c.mode);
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

    /** Спавн з показом причини невдачі гравцеві й записом помилки в консоль. */
    private LivingEntity safeSpawn(Player p, Def d, Location loc, UUID owner) {
        try {
            LivingEntity le = spawn(d, loc, owner, null);
            if (le == null) {
                p.sendMessage(pl.text("&cНе вдалося створити істоту: тип «" + d.type + "» недоступний. Спробуй ZOMBIE, SKELETON, VINDICATOR..."));
            }
            return le;
        } catch (RuntimeException ex) {
            p.sendMessage(pl.text("&cПомилка створення істоти: &f" + ex.getClass().getSimpleName() + ": " + ex.getMessage()));
            pl.getLogger().warning("Помилка створення істоти " + d.id + ": " + ex);
            ex.printStackTrace();
            return null;
        }
    }

    LivingEntity spawn(Def d, Location loc, UUID owner, String spawnerId) {
        Entity en;
        if (d.playerModel) {
            en = loc.getWorld().spawn(loc, Mannequin.class, mq -> {
                mq.setDescription(null);
                mq.setImmovable(false);
            });
        } else {
            String t = validType(d.type);
            if (t == null) {
                return null;
            }
            en = loc.getWorld().spawnEntity(loc, EntityType.valueOf(t));
        }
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
        if (d.playerModel && le instanceof Mannequin mqe) {
            applyPlayerProfile(mqe, d.skin);
        } else if (!d.skin.isBlank() && d.gear[0].isBlank() && eq != null) {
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
        if (d.ally) {
            // v0.21.0: мітка для аддонів (QuestGlyphs не б'є союзників вибухами й ударами)
            le.getPersistentDataContainer().set(keyAlly, PersistentDataType.BYTE, (byte) 1);
        }
        if (d.boss && !d.ally) {
            BossBar bar = BossBar.bossBar(QuestNPC.colored(d.name), 1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
            bars.put(le.getUniqueId(), bar);
        }
        for (String raw : d.effects.split("[,;\\s]+")) {
            if (raw.isBlank()) {
                continue;
            }
            String[] part = raw.split(":");
            PotionEffectType t = Places.potionType(part[0]);
            if (t != null) {
                le.addPotionEffect(new PotionEffect(t, PotionEffect.INFINITE_DURATION, part.length > 1 ? Math.max(0, intOf(part[1], 0)) : 0, false, false));
            }
        }
        if (!d.model.isBlank()) {
            applyModel(le, d.model);
        }
        if (!d.voice.isBlank()) {
            le.setSilent(true);
        }
        if (!d.ally) {
            live.add(le.getUniqueId());
        }
        return le;
    }

    // ======================= 0.25: водяні істоти =======================

    private long aqTick;

    private static boolean wet(Entity en) {
        return en.isInWater() || en.getLocation().getBlock().getType() == Material.WATER;
    }

    /** Кожні 4 тіки: у воді пливе до цілі, як дельфін; на суші висихає, повільний і шукає воду. */
    private void tickAquatic() {
        aqTick++;
        boolean second = aqTick % 5 == 0;
        double swim = pl.getConfig().getDouble("creatures.aquatic.swim-speed", 0.55);
        double dry = pl.getConfig().getDouble("creatures.aquatic.dry-damage", 2.0);
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid()) {
                continue;
            }
            Def d = defs.get(String.valueOf(defIdOf(mob)));
            if (d == null || !d.aquatic) {
                continue;
            }
            LivingEntity tg = mob.getTarget();
            Location ml = mob.getLocation();
            if ((tg == null || !tg.isValid()) && second && "aggressive".equals(d.behavior)) {
                Player best = null;
                double bd = 16 * 16;
                for (Player p : mob.getWorld().getPlayers()) {
                    double dd = p.getLocation().distanceSquared(ml);
                    if (dd < bd && fair(p) && mob.hasLineOfSight(p)) {
                        bd = dd;
                        best = p;
                    }
                }
                if (best != null) {
                    mob.setTarget(best);
                    tg = best;
                }
            }
            if (wet(mob)) {
                if (tg != null && tg.isValid() && tg.getWorld() == mob.getWorld()) {
                    org.bukkit.util.Vector to = tg.getLocation().add(0, 0.6, 0).toVector().subtract(ml.toVector());
                    double dist = to.length();
                    if (dist > 1.6) {
                        boolean targetDry = !wet(tg);
                        if (targetDry && dist < 7 && mob.getEyeLocation().getBlock().getType() == Material.WATER) {
                            // ціль на березі - виринає й кидається до неї
                            if (second) {
                                mob.setVelocity(to.clone().setY(0).normalize().multiply(0.9).setY(0.75));
                                ml.getWorld().spawnParticle(Particle.SPLASH, ml.clone().add(0, 1, 0), 40, 0.5, 0.3, 0.5, 0.2);
                                ml.getWorld().playSound(ml, Sound.ENTITY_DOLPHIN_JUMP, 1.0f, 0.6f);
                            }
                        } else {
                            mob.setVelocity(mob.getVelocity().multiply(0.3).add(to.normalize().multiply(swim)));
                            org.bukkit.util.Vector look = to.clone().normalize();
                            Location face = ml.clone();
                            face.setDirection(look);
                            mob.setRotation(face.getYaw(), face.getPitch());
                        }
                    }
                    ml.getWorld().spawnParticle(Particle.BUBBLE, ml.clone().add(0, 1, 0), 4, 0.3, 0.4, 0.3, 0.02);
                }
                continue;
            }
            // на суші
            if (!second) {
                continue;
            }
            boolean rain = mob.getWorld().hasStorm() && ml.getBlock().getLightFromSky() >= 15;
            mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, rain ? 0 : 2, false, false));
            ml.getWorld().spawnParticle(Particle.DRIPPING_WATER, ml.clone().add(0, 1.2, 0), 8, 0.4, 0.6, 0.4, 0.0);
            if (!rain && dry > 0) {
                mob.damage(dry);
                if (aqTick % 15 == 0) {
                    ml.getWorld().playSound(ml, Sound.BLOCK_FIRE_EXTINGUISH, 0.4f, 1.6f);
                }
            }
            // без цілі або ціль далеко - повзе назад до води
            if (tg == null || tg.getLocation().distanceSquared(ml) > 10 * 10) {
                Location water = nearestWater(ml, 16);
                if (water != null) {
                    mob.getPathfinder().moveTo(water, 1.2);
                }
            }
        }
    }

    private static Location nearestWater(Location c, int r) {
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                for (int dy = -3; dy <= 2; dy++) {
                    Block b = c.getWorld().getBlockAt(c.getBlockX() + dx, c.getBlockY() + dy, c.getBlockZ() + dz);
                    if (b.getType() == Material.WATER) {
                        double d = dx * dx + dz * dz + dy * dy;
                        if (d < bd) {
                            bd = d;
                            best = b.getLocation().add(0.5, 0, 0.5);
                        }
                        break;
                    }
                }
            }
        }
        return best;
    }

    private static boolean waterAnimal(Entity e) {
        return e instanceof org.bukkit.entity.WaterMob || e instanceof org.bukkit.entity.Axolotl
                || e instanceof org.bukkit.entity.Turtle || e instanceof org.bukkit.entity.Tadpole;
    }

    /** Гравець убив рибу, кальмара, дельфіна... Водяні вороги поруч кидаються на нього, а річка може покликати нового. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWaterKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null || !waterAnimal(e.getEntity()) || killer.getGameMode() == org.bukkit.GameMode.CREATIVE
                || killer.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            return;
        }
        Location at = e.getEntity().getLocation();
        double r = pl.getConfig().getDouble("creatures.aquatic.revenge-radius", 32);
        boolean any = false;
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (en instanceof org.bukkit.entity.Mob mob && en.getWorld() == at.getWorld() && en.getLocation().distanceSquared(at) <= r * r) {
                Def d = defs.get(String.valueOf(defIdOf(mob)));
                if (d != null && d.aquatic) {
                    mob.getPersistentDataContainer().set(keyProvoked, PersistentDataType.BYTE, (byte) 1);
                    mob.setTarget(killer);
                    mob.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 400, 0, false, true));
                    mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 400, 1, false, true));
                    mob.getWorld().spawnParticle(Particle.ANGRY_VILLAGER, mob.getLocation().add(0, 2, 0), 5, 0.4, 0.3, 0.4);
                    any = true;
                }
            }
        }
        if (any) {
            killer.sendActionBar(pl.text("&3Вода довкола темніє. Річка памʼятає, що ти зробив."));
            killer.playSound(killer.getLocation(), Sound.AMBIENT_UNDERWATER_ENTER, 1.0f, 0.5f);
            return;
        }
        double chance = pl.getConfig().getDouble("creatures.aquatic.revenge-spawn-chance", 20);
        if (ThreadLocalRandom.current().nextDouble() * 100 >= chance) {
            return;
        }
        for (Def d : defs.values()) {
            if (!d.aquatic || d.ally) {
                continue;
            }
            if (!d.naturalBiomes.isBlank() && !biomeOk(at.getBlock().getBiome().getKey().getKey(), d.naturalBiomes, at)) {
                continue;
            }
            Location w = deepWaterNear(at, 10);
            if (w == null) {
                continue;
            }
            LivingEntity le = spawn(d, w, null, null);
            if (le instanceof org.bukkit.entity.Mob mob) {
                natural.add(le.getUniqueId());
                le.setPersistent(false);
                le.getPersistentDataContainer().set(keyRevenge, PersistentDataType.BYTE, (byte) 1);
                le.getPersistentDataContainer().set(keyProvoked, PersistentDataType.BYTE, (byte) 1);
                mob.setTarget(killer);
                w.getWorld().spawnParticle(Particle.SPLASH, w.clone().add(0, 1, 0), 80, 0.8, 0.5, 0.8, 0.3);
                w.getWorld().playSound(w, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 0.6f, 1.4f);
                killer.sendActionBar(pl.text("&3Із глибини піднімається щось велике..."));
            }
            return;
        }
    }

    private static Location deepWaterNear(Location c, int r) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int t = 0; t < 30; t++) {
            int x = c.getBlockX() + rnd.nextInt(-r, r + 1);
            int z = c.getBlockZ() + rnd.nextInt(-r, r + 1);
            for (int dy = 3; dy >= -6; dy--) {
                Block b = c.getWorld().getBlockAt(x, c.getBlockY() + dy, z);
                if (b.getType() == Material.WATER && b.getRelative(0, 1, 0).getType() == Material.WATER) {
                    return b.getLocation().add(0.5, 0, 0.5);
                }
            }
        }
        return null;
    }

    // ======================= 0.25: вогняні бісики й злодії =======================

    private static final class Loot {
        final List<ItemStack> items = new ArrayList<>();
        UUID victim;
        int inLava;
    }

    /** Що вкрав кожен злодій. Зникає разом із ним, якщо він пірне в лаву. */
    private final Map<UUID, Loot> stolen = new HashMap<>();
    private final Map<UUID, Long> doused = new HashMap<>();
    private final Map<UUID, Long> fedUntil = new HashMap<>();
    private long fTick;

    private boolean isDef(Entity en, java.util.function.Predicate<Def> test) {
        String did = defIdOf(en);
        Def d = did == null ? null : defs.get(did);
        return d != null && test.test(d);
    }

    private static Location nearestLava(Location c, int r) {
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                for (int dy = -4; dy <= 3; dy++) {
                    Block b = c.getWorld().getBlockAt(c.getBlockX() + dx, c.getBlockY() + dy, c.getBlockZ() + dz);
                    if (b.getType() == Material.LAVA) {
                        double d = dx * dx + dz * dz + dy * dy * 2;
                        if (d < bd) {
                            bd = d;
                            best = b.getLocation().add(0.5, 0, 0.5);
                        }
                        break;
                    }
                }
            }
        }
        return best;
    }

    private void tickFiery() {
        fTick++;
        long now = System.currentTimeMillis();
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid()) {
                continue;
            }
            Def d = defs.get(String.valueOf(defIdOf(mob)));
            if (d == null || !(d.fiery || d.thief)) {
                continue;
            }
            Location ml = mob.getLocation();
            World w = ml.getWorld();
            if (d.fiery) {
                mob.setFireTicks(0);
                Long out = doused.get(u);
                boolean wet = mob.isInWaterOrRainOrBubbleColumn();
                if (wet && (out == null || out < now)) {
                    douse(mob);
                    out = doused.get(u);
                }
                if (out != null && out > now) {
                    w.spawnParticle(Particle.SMOKE, ml.clone().add(0, 0.8, 0), 2, 0.15, 0.2, 0.15, 0.01);
                    continue;
                }
                w.spawnParticle(Particle.SMALL_FLAME, ml.clone().add(0, 1.0, 0), 1, 0.08, 0.1, 0.08, 0.01);
                if (fTick % 3 == 0) {
                    w.spawnParticle(Particle.LAVA, ml.clone().add(0, 0.6, 0), 1, 0.1, 0.1, 0.1, 0.0);
                }
                // підкуп: кинуте поруч вугілля він зʼїдає і на хвилину відстає
                if (fTick % 5 == 0) {
                    for (Entity near : mob.getNearbyEntities(2.5, 1.5, 2.5)) {
                        if (near instanceof Item it && (it.getItemStack().getType() == Material.COAL || it.getItemStack().getType() == Material.CHARCOAL)) {
                            ItemStack st = it.getItemStack();
                            st.setAmount(st.getAmount() - 1);
                            if (st.getAmount() <= 0) {
                                it.remove();
                            } else {
                                it.setItemStack(st);
                            }
                            fedUntil.put(u, now + 60_000L);
                            mob.setTarget(null);
                            w.playSound(ml, Sound.ENTITY_GENERIC_EAT, 1.0f, 1.6f);
                            w.spawnParticle(Particle.FLAME, ml.clone().add(0, 1, 0), 20, 0.2, 0.3, 0.2, 0.03);
                            w.spawnParticle(Particle.HEART, ml.clone().add(0, 1.3, 0), 2, 0.2, 0.1, 0.2);
                            break;
                        }
                    }
                }
            }
            Loot loot = stolen.get(u);
            if (d.thief && loot != null) {
                fleeTick(mob, loot);
            }
        }
        stolen.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        doused.values().removeIf(t -> t < now - 60_000L);
        fedUntil.values().removeIf(t -> t < now);
    }

    private void douse(org.bukkit.entity.Mob mob) {
        doused.put(mob.getUniqueId(), System.currentTimeMillis() + 5_000L);
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 6, false, false));
        mob.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 100, 4, false, false));
        mob.setTarget(null);
        Location l = mob.getLocation().add(0, 0.8, 0);
        l.getWorld().spawnParticle(Particle.CLOUD, l, 15, 0.25, 0.25, 0.25, 0.02);
        l.getWorld().playSound(l, Sound.BLOCK_FIRE_EXTINGUISH, 1.0f, 1.3f);
    }

    /** Злодій з награбованим біжить до лави; у лаві за 2 с пірнає і зникає разом із ним. */
    private void fleeTick(org.bukkit.entity.Mob mob, Loot loot) {
        Location ml = mob.getLocation();
        mob.setTarget(null);
        if (mob.isInLava() || ml.getBlock().getType() == Material.LAVA) {
            loot.inLava++;
            ml.getWorld().spawnParticle(Particle.LAVA, ml.clone().add(0, 0.5, 0), 3, 0.2, 0.1, 0.2);
            if (loot.inLava >= 10) {
                Player v = loot.victim == null ? null : Bukkit.getPlayer(loot.victim);
                if (v != null) {
                    String what = loot.items.isEmpty() ? "здобиччю" : loot.items.get(0).getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
                    v.sendActionBar(pl.text("&6Жаринка пірнула в лаву разом із твоїм &f" + what + "&6. Хі-хі."));
                }
                ml.getWorld().spawnParticle(Particle.LAVA, ml, 25, 0.3, 0.2, 0.3);
                ml.getWorld().playSound(ml, Sound.BLOCK_LAVA_POP, 1.2f, 0.7f);
                stolen.remove(mob.getUniqueId());
                live.remove(mob.getUniqueId());
                mob.remove();
            }
            return;
        }
        loot.inLava = 0;
        if (fTick % 5 == 0) {
            Location lava = nearestLava(ml, 20);
            if (lava != null) {
                mob.getPathfinder().moveTo(lava, 1.7);
            } else {
                Player v = loot.victim == null ? null : Bukkit.getPlayer(loot.victim);
                if (v != null && v.getWorld() == mob.getWorld()) {
                    org.bukkit.util.Vector away = ml.toVector().subtract(v.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() < 0.01) {
                        away = new org.bukkit.util.Vector(1, 0, 0);
                    }
                    mob.getPathfinder().moveTo(ml.clone().add(away.normalize().multiply(10)), 1.7);
                }
            }
            if (ThreadLocalRandom.current().nextInt(4) == 0) {
                ml.getWorld().playSound(ml, Sound.ENTITY_WITCH_CELEBRATE, 0.8f, 1.9f);
            }
        }
    }

    /**
     * Що злодій може вкрасти. Не чіпає наплічники й контейнери (голови гравців, шалкери, торбинки)
     * і предмети інших плагінів (з прихованими даними), а також усе зі списку creatures.thief.never-steal.
     */
    private boolean stealable(ItemStack it) {
        String n = it.getType().name();
        if (n.equals("PLAYER_HEAD") || n.endsWith("SHULKER_BOX") || n.endsWith("BUNDLE") || n.equals("ENDER_CHEST")) {
            return false;
        }
        for (String x : pl.getConfig().getStringList("creatures.thief.never-steal")) {
            if (n.equalsIgnoreCase(x.trim())) {
                return false;
            }
        }
        return !pl.getConfig().getBoolean("creatures.thief.skip-plugin-items", true)
                || !it.hasItemMeta() || it.getItemMeta().getPersistentDataContainer().isEmpty();
    }

    /** Удар злодія: хапає випадкову річ з інвентаря (не броню й не те, що в руках) і тікає. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSteal(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getDamager() instanceof org.bukkit.entity.Mob mob)
                || !isDef(mob, d -> d.thief) || stolen.containsKey(mob.getUniqueId())) {
            return;
        }
        org.bukkit.inventory.PlayerInventory inv = p.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack it = inv.getItem(i);
            if (it != null && !it.getType().isAir() && i != inv.getHeldItemSlot() && stealable(it)) {
                slots.add(i);
            }
        }
        if (slots.isEmpty()) {
            return;
        }
        int slot = slots.get(ThreadLocalRandom.current().nextInt(slots.size()));
        ItemStack took = inv.getItem(slot);
        inv.setItem(slot, null);
        Loot loot = new Loot();
        loot.victim = p.getUniqueId();
        loot.items.add(took);
        stolen.put(mob.getUniqueId(), loot);
        mob.setTarget(null);
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 30, 1, false, false));
        Location ml = mob.getLocation();
        ml.getWorld().playSound(ml, Sound.ENTITY_ALLAY_ITEM_TAKEN, 1.0f, 0.6f);
        ml.getWorld().playSound(ml, Sound.ENTITY_WITCH_CELEBRATE, 1.0f, 1.8f);
        p.sendActionBar(pl.text("&6Жаринка вихопила в тебе &f" + took.getAmount() + "× " + took.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ')
                + "&6 і тікає до лави!"));
    }

    /** Вбитий злодій віддає награбоване. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onThiefDeath(EntityDeathEvent e) {
        Loot loot = stolen.remove(e.getEntity().getUniqueId());
        if (loot != null) {
            e.getDrops().addAll(loot.items);
        }
        live.remove(e.getEntity().getUniqueId());
    }

    /** Нагодований вугіллям бісик хвилину нікого не чіпає; вогняні не горять. */
    @EventHandler(ignoreCancelled = true)
    public void onFedTarget(EntityTargetLivingEntityEvent e) {
        Long t = fedUntil.get(e.getEntity().getUniqueId());
        if ((t != null && t > System.currentTimeMillis()) || stolen.containsKey(e.getEntity().getUniqueId())
                || (doused.getOrDefault(e.getEntity().getUniqueId(), 0L) > System.currentTimeMillis())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFieryDamage(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!isDef(e.getEntity(), d -> d.fiery)) {
            return;
        }
        switch (e.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> e.setCancelled(true);
            default -> {
                // погаслий бісик - легка здобич
                if (doused.getOrDefault(e.getEntity().getUniqueId(), 0L) > System.currentTimeMillis()) {
                    e.setDamage(e.getDamage() * 2);
                }
            }
        }
    }

    /** Сніжка або пляшка води гасить вогняну істоту. */
    @EventHandler(ignoreCancelled = true)
    public void onSplash(org.bukkit.event.entity.ProjectileHitEvent e) {
        Entity hit = e.getHitEntity();
        if (hit instanceof org.bukkit.entity.Mob mob && isDef(mob, d -> d.fiery)
                && (e.getEntity() instanceof org.bukkit.entity.Snowball)) {
            douse(mob);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onWaterPotion(org.bukkit.event.entity.PotionSplashEvent e) {
        if (!e.getPotion().getEffects().isEmpty()) {
            return;
        }
        for (LivingEntity le : e.getAffectedEntities()) {
            if (le instanceof org.bukkit.entity.Mob mob && isDef(mob, d -> d.fiery)) {
                douse(mob);
            }
        }
    }

    /** Перше відкриття скрині руїн порталу може розбудити бісика. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPortalChest(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getAction() != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null
                || e.getHand() != EquipmentSlot.HAND || e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) {
            return;
        }
        Block b = e.getClickedBlock();
        if (!(b.getState() instanceof org.bukkit.loot.Lootable lt) || !lt.hasLootTable()) {
            return;
        }
        boolean portal = false;
        for (org.bukkit.generator.structure.GeneratedStructure gs : b.getChunk().getStructures()) {
            if (gs.getStructure().getKey().getKey().startsWith("ruined_portal")
                    && gs.getBoundingBox().clone().expand(4).contains(b.getLocation().toVector())) {
                portal = true;
                break;
            }
        }
        if (!portal) {
            return;
        }
        double chance = pl.getConfig().getDouble("creatures.portal-chest.chance", 35);
        String id = pl.getConfig().getString("creatures.portal-chest.enemy", "fire_imp");
        Def d = defs.get(id);
        if (d == null || ThreadLocalRandom.current().nextDouble() * 100 >= chance) {
            return;
        }
        Player p = e.getPlayer();
        Location at = spotAround(b.getLocation().add(0.5, 1, 0.5), 3);
        if (at == null) {
            return;
        }
        LivingEntity le = spawn(d, at, null, null);
        if (le instanceof org.bukkit.entity.Mob mob) {
            mob.setTarget(p);
            at.getWorld().spawnParticle(Particle.FLAME, at.clone().add(0, 0.5, 0), 40, 0.3, 0.3, 0.3, 0.05);
            at.getWorld().playSound(at, Sound.ENTITY_WITCH_CELEBRATE, 1.0f, 1.9f);
            p.sendActionBar(pl.text("&6З-під скрині вискочило щось маленьке і дуже вредне..."));
        }
    }

    // ======================= 0.25: кам'яний троль =======================

    /** Скам'янілі тролі: uuid -> скільки ударів киркою вже витримала статуя. */
    private final Map<UUID, Integer> petrified = new HashMap<>();
    private final Map<UUID, Integer> sunTime = new HashMap<>();
    private final Map<UUID, Long> dazedUntil = new HashMap<>();
    private final Set<UUID> shattered = new HashSet<>();

    private void tickTroll() {
        long now = System.currentTimeMillis();
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || !isDef(mob, d -> d.troll)) {
                continue;
            }
            World w = mob.getWorld();
            long time = w.getTime();
            boolean day = w.getEnvironment() == World.Environment.NORMAL && (time < 12300 || time > 23850);
            Location ml = mob.getLocation();
            if (petrified.containsKey(u)) {
                if (!day) {
                    revive(mob);
                } else if (ThreadLocalRandom.current().nextInt(6) == 0) {
                    w.spawnParticle(Particle.BLOCK, ml.clone().add(0, 1.2, 0), 4, 0.4, 0.6, 0.4, Material.STONE.createBlockData());
                }
                continue;
            }
            mob.setFireTicks(0);
            boolean sun = day && !w.hasStorm() && mob.getEyeLocation().getBlock().getLightFromSky() >= 15;
            int t = sun ? sunTime.merge(u, 1, Integer::sum) : 0;
            if (!sun) {
                sunTime.remove(u);
            }
            if (sun) {
                w.spawnParticle(Particle.BLOCK, ml.clone().add(0, 1.5, 0), 6, 0.4, 0.7, 0.4, Material.STONE.createBlockData());
                if (t % 2 == 0) {
                    w.playSound(ml, Sound.BLOCK_STONE_PLACE, 0.8f, 0.5f);
                }
            }
            if (t >= pl.getConfig().getInt("creatures.troll.sun-seconds", 3) * 2) {
                petrify(mob);
                continue;
            }
            // сяйво (сигіл Совіло) нагадує йому про сонце: оглушення
            Long dz = dazedUntil.get(u);
            if (mob.hasPotionEffect(PotionEffectType.GLOWING) && (dz == null || dz < now - 6000)) {
                dazedUntil.put(u, now + 3000);
                mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 9, false, false));
                mob.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 9, false, false));
                mob.setTarget(null);
                w.spawnParticle(Particle.BLOCK, ml.clone().add(0, 1.5, 0), 25, 0.5, 0.8, 0.5, Material.STONE.createBlockData());
                w.playSound(ml, Sound.ENTITY_IRON_GOLEM_HURT, 1.0f, 0.5f);
            }
        }
        petrified.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        sunTime.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        dazedUntil.values().removeIf(v -> v < now - 60_000);
    }

    private void petrify(org.bukkit.entity.Mob mob) {
        petrified.put(mob.getUniqueId(), 0);
        sunTime.remove(mob.getUniqueId());
        mob.setTarget(null);
        mob.setAI(false);
        mob.setSilent(true);
        stopAnimation(mob, "idle");
        animate(mob, "stone");
        Location l = mob.getLocation().add(0, 1.2, 0);
        l.getWorld().spawnParticle(Particle.BLOCK, l, 60, 0.6, 1.0, 0.6, Material.STONE.createBlockData());
        l.getWorld().playSound(l, Sound.BLOCK_STONE_BREAK, 1.5f, 0.4f);
        l.getWorld().playSound(l, Sound.ENTITY_IRON_GOLEM_DEATH, 0.8f, 0.4f);
    }

    private void revive(org.bukkit.entity.Mob mob) {
        petrified.remove(mob.getUniqueId());
        mob.setAI(true);
        mob.setSilent(isDef(mob, d -> !d.voice.isBlank()));
        stopAnimation(mob, "stone");
        animate(mob, "idle");
        Location l = mob.getLocation().add(0, 1.2, 0);
        l.getWorld().spawnParticle(Particle.BLOCK, l, 40, 0.6, 1.0, 0.6, Material.STONE.createBlockData());
        l.getWorld().playSound(l, Sound.ENTITY_RAVAGER_ROAR, 1.0f, 0.5f);
    }

    private void stopAnimation(Entity en, String anim) {
        if (!bm()) {
            return;
        }
        try {
            Object reg = bmRegistry.invoke(null, en.getUniqueId());
            if (reg == null) {
                return;
            }
            Object col = reg.getClass().getMethod("trackers").invoke(reg);
            if (col instanceof Iterable<?> it) {
                for (Object t : it) {
                    t.getClass().getMethod("stopAnimation", String.class).invoke(t, anim);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /** Статую бере лише кирка; інша шкода по ній не проходить. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onStatueHit(org.bukkit.event.entity.EntityDamageEvent e) {
        Integer hits = petrified.get(e.getEntity().getUniqueId());
        if (hits == null) {
            return;
        }
        Location l = e.getEntity().getLocation().add(0, 1.2, 0);
        Player p = e instanceof EntityDamageByEntityEvent be && be.getDamager() instanceof Player pp ? pp : null;
        if (p == null || !p.getInventory().getItemInMainHand().getType().name().endsWith("_PICKAXE")) {
            e.setCancelled(true);
            if (p != null) {
                l.getWorld().playSound(l, Sound.BLOCK_STONE_HIT, 1.0f, 0.8f);
                p.sendActionBar(pl.text("&7Це камінь. Тут потрібна кирка."));
            }
            return;
        }
        hits++;
        int need = pl.getConfig().getInt("creatures.troll.pickaxe-hits", 5);
        l.getWorld().spawnParticle(Particle.BLOCK, l, 20, 0.5, 0.8, 0.5, Material.STONE.createBlockData());
        l.getWorld().playSound(l, Sound.BLOCK_STONE_BREAK, 1.0f, 0.6f + hits * 0.1f);
        if (hits >= need) {
            shattered.add(e.getEntity().getUniqueId());
            petrified.remove(e.getEntity().getUniqueId());
            e.setDamage(100000);
        } else {
            petrified.put(e.getEntity().getUniqueId(), hits);
            e.setDamage(0.0001);
            p.sendActionBar(pl.text("&7Статуя тріщить: &f" + hits + "/" + need));
        }
    }

    /** Розбита статуя сиплеться рудою. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onStatueDeath(EntityDeathEvent e) {
        UUID u = e.getEntity().getUniqueId();
        petrified.remove(u);
        if (!shattered.remove(u)) {
            return;
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        e.getDrops().add(new ItemStack(Material.RAW_IRON, r.nextInt(2, 6)));
        e.getDrops().add(new ItemStack(Material.RAW_COPPER, r.nextInt(3, 7)));
        e.getDrops().add(new ItemStack(Material.AMETHYST_SHARD, r.nextInt(2, 5)));
        e.getDrops().add(new ItemStack(Material.COBBLESTONE, r.nextInt(4, 9)));
        if (r.nextInt(100) < 30) {
            e.getDrops().add(new ItemStack(Material.RAW_GOLD, r.nextInt(1, 3)));
        }
        if (r.nextInt(100) < 4) {
            e.getDrops().add(new ItemStack(Material.DIAMOND));
        }
        Location l = e.getEntity().getLocation().add(0, 1, 0);
        l.getWorld().spawnParticle(Particle.BLOCK, l, 120, 0.8, 1.2, 0.8, Material.STONE.createBlockData());
        l.getWorld().playSound(l, Sound.BLOCK_STONE_BREAK, 2.0f, 0.5f);
    }

    /** Статуя й спалий вихор нікого не б'ють і нікого не вибирають ціллю. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFrozenAttack(EntityDamageByEntityEvent e) {
        UUID u = e.getDamager().getUniqueId();
        if (petrified.containsKey(u) || whirlFallen(u)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onFrozenTarget(EntityTargetLivingEntityEvent e) {
        UUID u = e.getEntity().getUniqueId();
        if ((petrified.containsKey(u) || whirlFallen(u)) && e.getTarget() != null) {
            e.setCancelled(true);
        }
    }

    /** Кулак троля пробиває щит і відкидає. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrollHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isDef(e.getDamager(), d -> d.troll)) {
            return;
        }
        if (p.isBlocking()) {
            p.setCooldown(Material.SHIELD, 100);
            p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 0.8f);
        }
        Vector kb = p.getLocation().toVector().subtract(e.getDamager().getLocation().toVector()).setY(0);
        if (kb.lengthSquared() > 0.01) {
            Bukkit.getScheduler().runTask(pl, () -> p.setVelocity(kb.normalize().multiply(1.1).setY(0.45)));
        }
    }

    /** Кинута брила: летить дугою, ламає нічого, шкодить і відкидає. */
    private void boulder(org.bukkit.entity.Mob mob, Player target, double dmg) {
        Location from = mob.getEyeLocation();
        from.getWorld().playSound(from, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 0.5f);
        final Location pos = from.clone();
        Vector to = target.getEyeLocation().toVector().subtract(from.toVector());
        final int ticks = Math.max(8, (int) (to.length() / 0.8));
        final Vector vel = to.clone().multiply(1.0 / ticks).add(new Vector(0, 0.04 * ticks / 2.0, 0));
        final int[] life = {ticks + 10};
        final org.bukkit.block.data.BlockData bd = Material.COBBLESTONE.createBlockData();
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (life[0]-- <= 0 || !target.isOnline() || pos.getWorld() != target.getWorld()) {
                task.cancel();
                return;
            }
            pos.add(vel);
            vel.add(new Vector(0, -0.04, 0));
            World w = pos.getWorld();
            w.spawnParticle(Particle.BLOCK, pos, 12, 0.25, 0.25, 0.25, bd);
            if (pos.getBlock().getType().isSolid()) {
                w.spawnParticle(Particle.BLOCK, pos, 40, 0.6, 0.4, 0.6, bd);
                w.playSound(pos, Sound.BLOCK_STONE_BREAK, 1.2f, 0.6f);
                task.cancel();
                return;
            }
            if (pos.distanceSquared(target.getLocation().add(0, 1, 0)) < 1.5 * 1.5) {
                target.damage(dmg, mob);
                target.setVelocity(vel.clone().setY(0).normalize().multiply(0.9).setY(0.35));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                w.spawnParticle(Particle.BLOCK, pos, 60, 0.6, 0.6, 0.6, bd);
                w.playSound(pos, Sound.BLOCK_STONE_BREAK, 1.5f, 0.5f);
                task.cancel();
            }
        }, 1L, 1L);
    }

    // ======================= 0.25: власні звуки істот =======================

    private static String voiceOf(Def d, String key) {
        for (String part : d.voice.split(";")) {
            int i = part.indexOf('=');
            if (i > 0 && part.substring(0, i).trim().equals(key)) {
                return part.substring(i + 1).trim();
            }
        }
        return null;
    }

    private void voice(Entity en, Def d, String key, float vol) {
        String v = voiceOf(d, key);
        if (v == null || v.isEmpty()) {
            return;
        }
        float pitch = 1.0f;
        int c = v.lastIndexOf(':');
        if (c > 0 && v.indexOf('.') < c) {
            try {
                pitch = Float.parseFloat(v.substring(c + 1));
                v = v.substring(0, c);
            } catch (NumberFormatException ignored) {
            }
        }
        en.getWorld().playSound(en.getLocation(), v, org.bukkit.SoundCategory.HOSTILE, vol, pitch);
    }

    private void tickVoice() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || petrified.containsKey(u)) {
                continue;
            }
            Def d = defs.get(String.valueOf(defIdOf(mob)));
            if (d == null || d.voice.isBlank()) {
                continue;
            }
            if (!mob.isSilent()) {
                mob.setSilent(true);
            }
            if (r.nextInt(8) == 0) {
                voice(mob, d, "ambient", 1.0f);
            }
            if (mob.getVelocity().setY(0).lengthSquared() > 0.002 && mob.isOnGround()) {
                voice(mob, d, "step", 0.8f);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onVoiceHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (e.getFinalDamage() <= 0.01 || petrified.containsKey(e.getEntity().getUniqueId())) {
            return;
        }
        String did = defIdOf(e.getEntity());
        Def d = did == null ? null : defs.get(did);
        if (d != null && !d.voice.isBlank()) {
            voice(e.getEntity(), d, "hurt", 1.0f);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onVoiceDeath(EntityDeathEvent e) {
        String did = defIdOf(e.getEntity());
        Def d = did == null ? null : defs.get(did);
        if (d != null && !d.voice.isBlank()) {
            voice(e.getEntity(), d, "death", 1.2f);
        }
    }

    // ---------------- 0.28: Заблудлий (житель замеленого села) ----------------
    /** Стан кожного Заблудлого: 0 - стоїть/питає, 1 - іде за світлом, 2 - загубився, 3 - тане. */
    private static final class LostState {
        int mode;
        UUID guide;
        long darkSince, lostUntil, askAt, sayAt, breathAt, lureAt, blinkAt;
        boolean hurtLately;
    }
    private final Map<UUID, LostState> lostStates = new HashMap<>();
    private long lTick;

    private static final Map<String, List<String>> LOST_LINES = Map.of(
            "ask", List.of("Ви не бачили дороги додому?", "Тут було село. Я певен, тут було село.", "Котра година? Мене, мабуть, уже шукають."),
            "follow", List.of("Світло... Ви знаєте дорогу?", "Я піду за вами. Тільки не гасіть його."),
            "walk", List.of("Холодно... вже не так холодно.", "Тут мав бути млин. Чи то було раніше?", "Не поспішайте. Сніг глибокий."),
            "lost", List.of("Де ви?.. Тут знову тільки сніг.", "Світло зникло. Я знову не бачу дороги."),
            "thaw", List.of("Тепло... Я вдома.", "Дзвін... я чую дзвін. Дякую вам."),
            "hurt", List.of("За що?..", "Я лише шукав дорогу!"),
            "dawn", List.of("Ранок... Я знову не дійшов.", "Сонце... треба йти, поки не розтанув слід."),
            "death", List.of("Холодно... вже не холодно.", "Може, звідси видно дім..."));

    private String lostName() {
        return pl.getConfig().getString("creatures.lost.name", "&#bfe8ffЗаблудлий");
    }

    private double lostCfg(String k, double def) {
        return pl.getConfig().getDouble("creatures.lost." + k, def);
    }

    private void lostSay(Entity mob, String key, double r) {
        List<String> l = pl.getConfig().getStringList("creatures.lost.lines." + key);
        if (l.isEmpty()) {
            l = LOST_LINES.getOrDefault(key, List.of("..."));
        }
        String msg = lostName() + ": &7&o«" + l.get(ThreadLocalRandom.current().nextInt(l.size())) + "»";
        for (Player p : mob.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(mob.getLocation()) <= r * r) {
                p.sendMessage(pl.text(msg));
            }
        }
    }

    private static boolean holdsLight(Player p) {
        for (ItemStack it : new ItemStack[]{p.getInventory().getItemInMainHand(), p.getInventory().getItemInOffHand()}) {
            if (it == null) {
                continue;
            }
            String n = it.getType().name();
            if (n.endsWith("TORCH") || n.endsWith("LANTERN") || n.endsWith("CANDLE") || n.equals("GLOWSTONE")
                    || n.equals("SHROOMLIGHT") || n.equals("CAMPFIRE") || n.equals("SOUL_CAMPFIRE")) {
                return true;
            }
        }
        return false;
    }

    /** Багаття, що горить, або дзвін поруч - це «дім». */
    private static boolean nearHome(Location c, int r) {
        World w = c.getWorld();
        for (int x = -r; x <= r; x++) {
            for (int y = -2; y <= 2; y++) {
                for (int z = -r; z <= r; z++) {
                    Block b = w.getBlockAt(c.getBlockX() + x, c.getBlockY() + y, c.getBlockZ() + z);
                    Material t = b.getType();
                    if (t == Material.BELL) {
                        return true;
                    }
                    if ((t == Material.CAMPFIRE || t == Material.SOUL_CAMPFIRE)
                            && b.getBlockData() instanceof org.bukkit.block.data.type.Campfire cf && cf.isLit()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void tickLost() {
        lTick++;
        long now = System.currentTimeMillis();
        for (UUID u : new ArrayList<>(live)) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || !isDef(mob, d -> d.lost)) {
                continue;
            }
            LostState st = lostStates.computeIfAbsent(u, k -> new LostState());
            if (st.mode == 3) {
                continue;
            }
            Location c = mob.getLocation();
            World w = c.getWorld();
            w.spawnParticle(Particle.SNOWFLAKE, c.clone().add(0, 1.2, 0), 2, 0.35, 0.6, 0.35, 0.01);
            // під ногами вода береться кригою
            Block under = c.clone().add(0, -0.5, 0).getBlock();
            if (under.getType() == Material.WATER && under.getRelative(0, 1, 0).getType().isAir()
                    && under.getBlockData() instanceof org.bukkit.block.data.Levelled lv && lv.getLevel() == 0) {
                under.setType(Material.FROSTED_ICE);
            }
            // світанок застав - розсипається (лише ті, що прийшли самі)
            long tm = w.getTime();
            if (natural.contains(u) && w.getEnvironment() == World.Environment.NORMAL && (tm > 23500 || tm < 12500)
                    && pl.getConfig().getBoolean("creatures.lost.dawn-crumble", true)) {
                lostCrumble(mob, "dawn");
                continue;
            }
            boolean hostile = mob.getPersistentDataContainer().has(keyProvoked, PersistentDataType.BYTE);
            if (hostile) {
                st.mode = 0;
                st.guide = null;
                lostFight(mob, st, now);
                continue;
            }
            Player guide = st.guide == null ? null : Bukkit.getPlayer(st.guide);
            if (st.mode == 1) {
                if (guide == null || !guide.isOnline() || guide.getWorld() != w || !fair(guide)
                        || guide.getLocation().distanceSquared(c) > Math.pow(lostCfg("follow-range", 18), 2)) {
                    lostLose(mob, st, now);
                    continue;
                }
                if (holdsLight(guide)) {
                    st.darkSince = 0;
                } else if (st.darkSince == 0) {
                    st.darkSince = now;
                } else if (now - st.darkSince > lostCfg("dark-seconds", 4) * 1000) {
                    lostLose(mob, st, now);
                    continue;
                }
                if (nearHome(c, 3)) {
                    lostThaw(mob, st, guide);
                    continue;
                }
                if (guide.getLocation().distanceSquared(c) > 2.6 * 2.6) {
                    mob.getPathfinder().moveTo(guide, 1.15);
                } else {
                    mob.getPathfinder().stopPathfinding();
                    mob.lookAt(guide);
                }
                if (lTick % 2 == 0) {
                    w.spawnParticle(Particle.DUST, c.clone().add(0, 0.9, 0), 2, 0.2, 0.2, 0.2, 0,
                            new Particle.DustOptions(org.bukkit.Color.fromRGB(150, 230, 255), 1.1f));
                }
                if (now > st.sayAt) {
                    st.sayAt = now + 30000 + ThreadLocalRandom.current().nextInt(20000);
                    lostSay(mob, "walk", 16);
                }
                continue;
            }
            if (st.mode == 2) {
                if (now < st.lostUntil) {
                    mob.getPathfinder().stopPathfinding();
                    continue;
                }
                st.mode = 0;
            }
            // стоїть і питає дорогу; світло в руці гравця - і він іде слідом
            Player near = null;
            double bd = Math.pow(lostCfg("notice-range", 10), 2);
            for (Player p : w.getPlayers()) {
                double dd = p.getLocation().distanceSquared(c);
                if (dd < bd && fair(p)) {
                    bd = dd;
                    near = p;
                }
            }
            if (near == null) {
                continue;
            }
            mob.lookAt(near);
            if (holdsLight(near)) {
                st.mode = 1;
                st.guide = near.getUniqueId();
                st.darkSince = 0;
                st.sayAt = now + 20000;
                lostSay(mob, "follow", 16);
                w.playSound(c, Sound.ENTITY_VILLAGER_YES, 0.6f, 0.6f);
            } else if (now > st.askAt) {
                st.askAt = now + (long) (lostCfg("ask-seconds", 25) * 1000);
                lostSay(mob, "ask", 16);
                w.playSound(c, Sound.ENTITY_VILLAGER_AMBIENT, 0.6f, 0.55f);
            }
        }
        lostStates.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
    }

    private static double parseChance(String v) {
        try {
            return Double.parseDouble(v.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private void lostLose(org.bukkit.entity.Mob mob, LostState st, long now) {
        st.mode = 2;
        st.guide = null;
        st.lostUntil = now + (long) (lostCfg("lost-seconds", 6) * 1000);
        mob.getPathfinder().stopPathfinding();
        lostSay(mob, "lost", 16);
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.6f, 0.55f);
    }

    /** Розсипається снігом (світанок) - без нагороди. */
    private void lostCrumble(org.bukkit.entity.Mob mob, String line) {
        LostState st = lostStates.computeIfAbsent(mob.getUniqueId(), k -> new LostState());
        st.mode = 3;
        lostSay(mob, line, 16);
        mob.setAI(false);
        mob.setInvulnerable(true);
        animate(mob, "vanish");
        Location c = mob.getLocation();
        c.getWorld().playSound(c, Sound.BLOCK_POWDER_SNOW_BREAK, 1.0f, 0.7f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (mob.isValid()) {
                mob.getWorld().spawnParticle(Particle.SNOWFLAKE, mob.getLocation().add(0, 1, 0), 60, 0.5, 0.8, 0.5, 0.05);
                mob.getWorld().spawnParticle(Particle.BLOCK, mob.getLocation().add(0, 0.5, 0), 40, 0.4, 0.5, 0.4, 0,
                        Material.SNOW_BLOCK.createBlockData());
                mob.remove();
            }
        }, 12L);
    }

    /** Довели до багаття чи дзвона: тане й лишає подарунок провідникові. */
    private void lostThaw(org.bukkit.entity.Mob mob, LostState st, Player guide) {
        st.mode = 3;
        mob.getPathfinder().stopPathfinding();
        mob.setAI(false);
        mob.setInvulnerable(true);
        lostSay(mob, "thaw", 24);
        animate(mob, "thaw");
        Location c = mob.getLocation();
        World w = c.getWorld();
        w.playSound(c, Sound.BLOCK_BELL_RESONATE, 0.8f, 1.2f);
        for (int i = 0; i < 6; i++) {
            final int k = i;
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (!mob.isValid()) {
                    return;
                }
                Location l = mob.getLocation();
                l.getWorld().spawnParticle(Particle.DRIPPING_WATER, l.clone().add(0, 1.4, 0), 6, 0.3, 0.6, 0.3, 0);
                l.getWorld().spawnParticle(Particle.END_ROD, l.clone().add(0, 1.0 + k * 0.25, 0), 3, 0.3, 0.3, 0.3, 0.01);
            }, i * 8L);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            Location l = mob.isValid() ? mob.getLocation() : c;
            l.getWorld().spawnParticle(Particle.SNOWFLAKE, l.clone().add(0, 1.5, 0), 80, 0.4, 1.0, 0.4, 0.08);
            l.getWorld().playSound(l, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 0.8f);
            mob.remove();
            if (guide == null || !guide.isOnline()) {
                return;
            }
            ThreadLocalRandom r = ThreadLocalRandom.current();
            List<String> rewards = pl.getConfig().getStringList("creatures.lost.thaw-rewards");
            if (rewards.isEmpty() && !pl.getConfig().isList("creatures.lost.thaw-rewards")) {
                rewards = List.of("40|magic give sigil isa {player}", "100|magic give comp lost_lantern {player}");
            }
            for (String line : rewards) {
                String[] p = line.split("\\|", 2);
                if (p.length == 2 && r.nextDouble() * 100 < parseChance(p[0])) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), p[1].replace("{player}", guide.getName()));
                }
            }
            NamespacedKey k = new NamespacedKey(pl, "lost_guided");
            int n = guide.getPersistentDataContainer().getOrDefault(k, PersistentDataType.INTEGER, 0) + 1;
            guide.getPersistentDataContainer().set(k, PersistentDataType.INTEGER, n);
            int need = (int) lostCfg("guide-title-at", 5);
            guide.sendMessage(pl.text("&#bfe8ffЗаблудлий дійшов додому. &7Виведено: &f" + n));
            if (n == need) {
                guide.sendMessage(pl.text("&#bfe8ff&lТебе тепер звуть Провідником."));
                for (String cmd : pl.getConfig().getStringList("creatures.lost.guide-title-commands")) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", guide.getName()));
                }
            }
        }, 48L);
    }

    /** Розлючений: морозний подих, приманка ліхтарем, розсипається й постає за спиною. */
    private void lostFight(org.bukkit.entity.Mob mob, LostState st, long now) {
        if (!(mob.getTarget() instanceof Player t) || !fair(t) || t.getWorld() != mob.getWorld()) {
            return;
        }
        Location c = mob.getLocation();
        World w = c.getWorld();
        double dist = t.getLocation().distance(c);
        if (st.hurtLately && now > st.blinkAt && ThreadLocalRandom.current().nextDouble() < lostCfg("blink-chance", 0.35)) {
            st.hurtLately = false;
            st.blinkAt = now + (long) (lostCfg("blink-seconds", 8) * 1000);
            lostBlink(mob, t);
            return;
        }
        st.hurtLately = false;
        if (dist <= lostCfg("breath-range", 5) && now > st.breathAt) {
            st.breathAt = now + (long) (lostCfg("breath-seconds", 7) * 1000);
            animate(mob, "breath");
            w.playSound(c, Sound.ENTITY_PLAYER_BREATH, 1.0f, 0.5f);
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (!mob.isValid()) {
                    return;
                }
                Location eye = mob.getEyeLocation();
                Vector dir = t.getEyeLocation().toVector().subtract(eye.toVector()).normalize();
                for (double s = 0.5; s <= 5.5; s += 0.5) {
                    Location p = eye.clone().add(dir.clone().multiply(s));
                    w.spawnParticle(Particle.SNOWFLAKE, p, 4, s * 0.12, s * 0.12, s * 0.12, 0.02);
                    w.spawnParticle(Particle.CLOUD, p, 1, s * 0.1, s * 0.1, s * 0.1, 0.0);
                }
                w.playSound(eye, Sound.BLOCK_POWDER_SNOW_STEP, 1.2f, 0.6f);
                for (Player p : w.getPlayers()) {
                    Vector to = p.getEyeLocation().toVector().subtract(eye.toVector());
                    if (fair(p) && to.length() <= 5.8 && to.clone().normalize().dot(dir) > 0.8) {
                        p.damage(lostCfg("breath-damage", 3), mob);
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, false, true));
                        p.setFreezeTicks(Math.min(p.getMaxFreezeTicks() + 60, p.getFreezeTicks() + (int) lostCfg("breath-freeze", 140)));
                        p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_HURT_FREEZE, 1.0f, 1.0f);
                    }
                }
            }, 10L);
        } else if (dist >= 6 && dist <= lostCfg("lure-range", 14) && now > st.lureAt && mob.hasLineOfSight(t)) {
            st.lureAt = now + (long) (lostCfg("lure-seconds", 12) * 1000);
            animate(mob, "lure");
            w.playSound(c, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1.0f, 1.4f);
            for (int i = 0; i < 4; i++) {
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    if (mob.isValid()) {
                        w.spawnParticle(Particle.END_ROD, mob.getLocation().add(0, 1.6, 0).add(mob.getLocation().getDirection().multiply(0.6)),
                                6, 0.15, 0.15, 0.15, 0.02);
                    }
                }, i * 4L);
            }
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (!mob.isValid() || !t.isOnline() || t.getWorld() != w) {
                    return;
                }
                Vector pull = mob.getLocation().toVector().subtract(t.getLocation().toVector());
                if (pull.lengthSquared() < 1) {
                    return;
                }
                t.setVelocity(pull.normalize().multiply(lostCfg("lure-pull", 1.1)).setY(0.3));
                t.sendActionBar(pl.text("&#bfe8ff&oСвітло ліхтаря кличе тебе..."));
            }, 16L);
        }
    }

    private void lostBlink(org.bukkit.entity.Mob mob, Player t) {
        animate(mob, "scatter");
        Location from = mob.getLocation();
        World w = from.getWorld();
        w.spawnParticle(Particle.BLOCK, from.clone().add(0, 0.8, 0), 50, 0.4, 0.7, 0.4, 0, Material.SNOW_BLOCK.createBlockData());
        w.playSound(from, Sound.BLOCK_POWDER_SNOW_BREAK, 1.2f, 0.8f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!mob.isValid() || !t.isOnline() || t.getWorld() != w) {
                return;
            }
            Vector back = t.getLocation().getDirection().setY(0);
            if (back.lengthSquared() < 0.01) {
                back = new Vector(1, 0, 0);
            }
            back.normalize().multiply(-lostCfg("blink-distance", 5));
            Location to = t.getLocation().add(back);
            Block feet = w.getHighestBlockAt(to.getBlockX(), to.getBlockZ()).getRelative(0, 1, 0);
            if (Math.abs(feet.getY() - t.getLocation().getY()) > 4 || !feet.isPassable() || !feet.getRelative(0, 1, 0).isPassable()) {
                feet = t.getLocation().getBlock();
                to = from;
            } else {
                to = feet.getLocation().add(0.5, 0, 0.5);
            }
            to.setDirection(t.getLocation().toVector().subtract(to.toVector()));
            mob.teleport(to);
            animate(mob, "idle");
            w.spawnParticle(Particle.SNOWFLAKE, to.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.05);
            w.playSound(to, Sound.BLOCK_POWDER_SNOW_PLACE, 1.2f, 0.6f);
            if (feet.getType().isAir() && feet.getRelative(0, -1, 0).getType().isSolid()) {
                feet.setType(Material.SNOW);
            }
        }, 12L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onLostHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!isDef(e.getEntity(), d -> d.lost)) {
            return;
        }
        LostState st = lostStates.computeIfAbsent(e.getEntity().getUniqueId(), k -> new LostState());
        if (st.mode == 3) {
            e.setCancelled(true);
            return;
        }
        switch (e.getCause()) {
            case FIRE, FIRE_TICK, LAVA, HOT_FLOOR, CAMPFIRE -> e.setDamage(e.getDamage() * lostCfg("fire-multiplier", 2.0));
            default -> { }
        }
        if (e instanceof EntityDamageByEntityEvent be) {
            Entity src = be.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : be.getDamager();
            if (src instanceof Player p) {
                ItemStack hand = p.getInventory().getItemInMainHand();
                if (hand != null && hand.containsEnchantment(org.bukkit.enchantments.Enchantment.FIRE_ASPECT)) {
                    e.setDamage(e.getDamage() * 1.5);
                }
                if (!e.getEntity().getPersistentDataContainer().has(keyProvoked, PersistentDataType.BYTE)) {
                    lostSay(e.getEntity(), "hurt", 16);
                }
                st.hurtLately = true;
            }
            if (be.getDamager() instanceof org.bukkit.entity.Fireball || be.getDamager() instanceof org.bukkit.entity.Blaze) {
                e.setDamage(e.getDamage() * lostCfg("fire-multiplier", 2.0));
            }
        }
    }

    @EventHandler
    public void onLostDeath(EntityDeathEvent e) {
        if (!isDef(e.getEntity(), d -> d.lost)) {
            return;
        }
        Location c = e.getEntity().getLocation();
        lostSay(e.getEntity(), "death", 16);
        c.getWorld().spawnParticle(Particle.BLOCK, c.clone().add(0, 0.8, 0), 60, 0.4, 0.8, 0.4, 0, Material.SNOW_BLOCK.createBlockData());
        lostStates.remove(e.getEntity().getUniqueId());
        // жителі поблизу на мить завмирають і дивляться туди
        List<org.bukkit.entity.Villager> vs = new ArrayList<>();
        for (Entity n : e.getEntity().getNearbyEntities(24, 8, 24)) {
            if (n instanceof org.bukkit.entity.Villager v) {
                vs.add(v);
            }
        }
        for (int i = 0; i < 12; i++) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                for (org.bukkit.entity.Villager v : vs) {
                    if (v.isValid()) {
                        v.getPathfinder().stopPathfinding();
                        v.lookAt(c.clone().add(0, 1, 0));
                    }
                }
            }, i * 5L);
        }
    }

    // ======================= 0.29: АФК - моби не помічають тих, хто відійшов =======================
    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Set<UUID> afkNow = new HashSet<>();

    private void active(Player p) {
        lastActive.put(p.getUniqueId(), System.currentTimeMillis());
        if (afkNow.remove(p.getUniqueId())) {
            p.sendActionBar(pl.text("&7Ти знову тут - моби тебе бачать."));
        }
    }

    /** АФК: давно не крутив головою, не писав, не клацав. Ходьба течією чи поштовхи не рахуються. */
    boolean isAfk(Player p) {
        if (!pl.getConfig().getBoolean("creatures.afk.enabled", true)) {
            return false;
        }
        Long t = lastActive.get(p.getUniqueId());
        if (t == null) {
            lastActive.put(p.getUniqueId(), System.currentTimeMillis());
            return false;
        }
        return System.currentTimeMillis() - t > pl.getConfig().getDouble("creatures.afk.seconds", 180) * 1000;
    }

    private void tickAfk() {
        if (!pl.getConfig().getBoolean("creatures.afk.enabled", true)) {
            return;
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!isAfk(p)) {
                continue;
            }
            if (afkNow.add(p.getUniqueId())) {
                p.sendActionBar(pl.text("&7Ти АФК: моби тебе не помічають, поки не повернешся."));
            }
            // ті, хто вже вчепився, відпускають
            for (Entity n : p.getNearbyEntities(32, 16, 32)) {
                if (n instanceof org.bukkit.entity.Mob m && p.equals(m.getTarget())) {
                    m.setTarget(null);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAfkTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && isAfk(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAfkLook(org.bukkit.event.player.PlayerMoveEvent e) {
        Location f = e.getFrom(), t = e.getTo();
        if (Math.abs(f.getYaw() - t.getYaw()) > 0.5f || Math.abs(f.getPitch() - t.getPitch()) > 0.5f) {
            active(e.getPlayer());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAfkChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(pl, () -> active(p));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAfkCmd(org.bukkit.event.player.PlayerCommandPreprocessEvent e) {
        active(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAfkUse(org.bukkit.event.player.PlayerInteractEvent e) {
        active(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAfkAttack(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Player p) {
            active(p);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAfkInv(InventoryClickEvent e) {
        if (e.getWhoClicked() instanceof Player p) {
            active(p);
        }
    }

    @EventHandler
    public void onAfkJoin(PlayerJoinEvent e) {
        active(e.getPlayer());
    }

    @EventHandler
    public void onAfkQuit(PlayerQuitEvent e) {
        lastActive.remove(e.getPlayer().getUniqueId());
        afkNow.remove(e.getPlayer().getUniqueId());
    }

    // ======================= 0.29: Валькірія =======================
    /** Дуель Валькірії: одна обрана людина, світлове коло, таймери прийомів. Ключ - UUID Валькірії. */
    private static final class ValkDuel {
        UUID valk;
        UUID chosen;
        String chosenName;
        Location c;
        double r;
        boolean phase2;
        boolean over;
        long startAt;
        long thrustAt;
        long bashAt;
        long diveAt;
        long flashAt;
        long sayAt;
        long outSince;
        long warnAt;
        long shieldOffUntil;
        long hitAt;
        boolean airborne;
    }

    private final Map<UUID, ValkDuel> valkDuels = new HashMap<>();
    private final Map<UUID, Long> valkCooldown = new HashMap<>();
    private final Set<UUID> valkPending = new HashSet<>();
    private long vTick;

    private static final Map<String, List<String>> VALK_LINES = Map.ofEntries(
            Map.entry("arrive", List.of("Я бачила твою звитягу. Доведи, що вона не випадкова.", "Сонце помітило тебе. Стань у коло.",
                    "Небо шукало гідного. Покажи, що не помилилось.")),
            Map.entry("duel", List.of("Один на один. Так велить честь.", "Коло світла - наше поле. Ніхто інший сюди не ступить.")),
            Map.entry("thrust", List.of("Тримай стрій!", "Вістря не бреше.", "Ближче, ще ближче...")),
            Map.entry("block", List.of("Мій щит бачив і не таке.", "Слабко.", "Обійди мене, якщо зможеш.")),
            Map.entry("shieldoff", List.of("Добрий удар. Нарешті.", "Ти розбив мій захист... ненадовго.")),
            Map.entry("bash", List.of("Назад!", "Не стій так близько.")),
            Map.entry("flash", List.of("Не дивись на сонце!", "Світло судить!")),
            Map.entry("dive", List.of("Дивись угору.", "З неба!")),
            Map.entry("rage", List.of("Нарешті гідний бій!", "Сонце ще не сіло!")),
            Map.entry("interfere", List.of("Ви прийшли юрбою? Тут немає честі.", "Двоє на одного. Мені соромно за тебе.")),
            Map.entry("flee", List.of("Утікаєш? Тоді ти не той, кого я шукала.", "Коло порожнє. І твоя слава теж.")),
            Map.entry("take", List.of("Не сьогодні. Вальгалла почекає на тебе.", "Ти впав з честю. Повертайся сильнішим.")),
            Map.entry("defeat", List.of("Гідний... Візьми моє світло.", "Ти переміг чесно. Сонце пам'ятає таких.")));

    private String valkName() {
        return pl.getConfig().getString("creatures.valkyrie.name", "&#ffe08aВалькірія");
    }

    private double valkCfg(String k, double def) {
        return pl.getConfig().getDouble("creatures.valkyrie." + k, def);
    }

    private String valkLine(String key) {
        List<String> l = pl.getConfig().getStringList("creatures.valkyrie.lines." + key);
        if (l.isEmpty()) {
            l = VALK_LINES.getOrDefault(key, List.of("..."));
        }
        return l.get(ThreadLocalRandom.current().nextInt(l.size()));
    }

    private void valkSay(ValkDuel f, String key, boolean force) {
        long now = System.currentTimeMillis();
        if (!force && now < f.sayAt) {
            return;
        }
        f.sayAt = now + 5000;
        for (Player p : f.c.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(f.c) < (f.r + 24) * (f.r + 24)) {
                p.sendMessage(pl.text(valkName() + ": &f«" + valkLine(key) + "»"));
            }
        }
    }

    private static Particle.DustOptions sunDust(float size) {
        return new Particle.DustOptions(org.bukkit.Color.fromRGB(255, 214, 90), size);
    }

    private ValkDuel valkDuelOf(UUID player) {
        for (ValkDuel f : valkDuels.values()) {
            if (f.chosen.equals(player)) {
                return f;
            }
        }
        return null;
    }

    /** Чи бачить небо гравця: Валькірія спускається згори, під землю не прийде. */
    private static boolean underSky(Location l) {
        return l.getWorld().getEnvironment() == World.Environment.NORMAL
                && l.getWorld().getHighestBlockYAt(l) <= l.getBlockY() + 1;
    }

    /** Покликати Валькірію до гравця. force - з команди (без шансу, кулдауну і неба). */
    boolean valkCall(Player p, boolean force) {
        if (p == null || !fair(p) && !force) {
            return false;
        }
        if (valkPending.contains(p.getUniqueId()) || valkDuelOf(p.getUniqueId()) != null) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (!force) {
            Long cd = valkCooldown.get(p.getUniqueId());
            if (cd != null && now < cd) {
                return false;
            }
            if (valkDuels.size() >= (int) valkCfg("max-active", 2) || !underSky(p.getLocation())) {
                return false;
            }
        }
        Def vd = preset("valkyrie");
        defs.put(vd.id, vd);
        save();
        valkPending.add(p.getUniqueId());
        World w = p.getWorld();
        p.sendMessage(pl.text("&#ffe08aНебо над тобою світлішає. Хтось дивиться згори..."));
        w.playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 1.2f, 1.4f);
        for (int i = 0; i < 4; i++) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (p.isOnline()) {
                    w.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 8, 0), 25, 2.5, 1.5, 2.5, 0.02);
                }
            }, i * 10L);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            valkPending.remove(p.getUniqueId());
            if (!p.isOnline() || p.isDead()) {
                return;
            }
            Location pl0 = p.getLocation();
            Vector fwd = pl0.getDirection().setY(0);
            if (fwd.lengthSquared() < 0.01) {
                fwd = new Vector(0, 0, 1);
            }
            fwd.normalize();
            Location spot = null;
            for (double d = 6; d >= 2.5 && spot == null; d -= 1) {
                Location t = pl0.clone().add(fwd.clone().multiply(d));
                Location s2 = spotAround(t, 1);
                if (s2 != null && Math.abs(s2.getY() - pl0.getY()) < 4) {
                    spot = s2;
                }
            }
            if (spot == null) {
                spot = pl0.clone();
            }
            spot.setDirection(pl0.toVector().subtract(spot.toVector()).setY(0));
            LivingEntity v = spawn(defs.get("valkyrie"), spot, null, null);
            if (v == null) {
                return;
            }
            animate(v, "arrive");
            w.strikeLightningEffect(spot);
            w.spawnParticle(Particle.END_ROD, spot.clone().add(0, 1, 0), 80, 0.6, 3, 0.6, 0.05);
            w.playSound(spot, Sound.ITEM_TRIDENT_THUNDER, 1.0f, 1.3f);
            valkBegin(v, p, pl0.clone().add(spot).multiply(0.5), 3500);
        }, force ? 30L : 50L);
        return true;
    }

    /** Почати дуель Валькірії v з гравцем p: коло в c, бій через delayMs. */
    private void valkBegin(LivingEntity v, Player p, Location c, long delayMs) {
        ValkDuel f = new ValkDuel();
        f.valk = v.getUniqueId();
        f.chosen = p.getUniqueId();
        f.chosenName = p.getName();
        f.c = c;
        f.r = valkCfg("ring-radius", 30);
        long t0 = System.currentTimeMillis();
        f.startAt = t0 + delayMs;
        f.thrustAt = f.startAt;
        f.bashAt = f.startAt + 3000;
        f.diveAt = f.startAt + 9000;
        f.flashAt = f.startAt + 6000;
        valkDuels.put(f.valk, f);
        valkSay(f, "arrive", true);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (valkDuels.containsKey(f.valk)) {
                f.sayAt = 0;
                valkSay(f, "duel", true);
                Player ch = Bukkit.getPlayer(f.chosen);
                if (ch != null) {
                    ch.showTitle(net.kyori.adventure.title.Title.title(pl.text("&#ffe08aДуель Валькірії"),
                            pl.text("&7Один на один. Не виходь із кола.")));
                }
            }
        }, Math.max(1L, delayMs / 50 - 20));
    }

    /** Валькірія без дуелі (поставлена командою spawn, спавнером): кидає виклик найближчому гравцеві поруч. */
    private void valkAdopt() {
        for (UUID u : new ArrayList<>(live)) {
            if (valkDuels.containsKey(u)) {
                continue;
            }
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof LivingEntity v) || !v.isValid() || v.isDead() || !isDef(v, d -> d.valk)) {
                continue;
            }
            Player best = null;
            double bd = 16 * 16;
            for (Player p : v.getWorld().getPlayers()) {
                double dd = p.getLocation().distanceSquared(v.getLocation());
                if (dd < bd && fair(p) && valkDuelOf(p.getUniqueId()) == null) {
                    bd = dd;
                    best = p;
                }
            }
            if (best != null) {
                v.getWorld().spawnParticle(Particle.END_ROD, v.getLocation().add(0, 1, 0), 40, 0.5, 1.5, 0.5, 0.05);
                v.getWorld().playSound(v.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.8f, 1.4f);
                valkBegin(v, best, best.getLocation().clone().add(v.getLocation()).multiply(0.5), 2500);
            }
        }
    }

    /** Кінець дуелі без нагороди (втручання, втеча) або після того, як Валькірія «забрала» гравця. */
    private void valkLeave(ValkDuel f, String line) {
        if (f.over) {
            return;
        }
        f.over = true;
        valkCooldown.put(f.chosen, System.currentTimeMillis() + (long) (valkCfg("cooldown-minutes", 90) * 60000));
        if (line != null) {
            f.sayAt = 0;
            valkSay(f, line, true);
        }
        Entity en = Bukkit.getEntity(f.valk);
        if (en instanceof org.bukkit.entity.Mob v && v.isValid()) {
            v.setAI(false);
            v.setInvulnerable(true);
            animate(v, "vanish");
            v.getWorld().playSound(v.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1.2f, 0.8f);
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (v.isValid()) {
                    v.getWorld().spawnParticle(Particle.END_ROD, v.getLocation().add(0, 3, 0), 40, 0.6, 2, 0.6, 0.05);
                    v.remove();
                }
                live.remove(f.valk);
                BossBar bar = bars.remove(f.valk);
                if (bar != null) {
                    for (Player pp : Bukkit.getOnlinePlayers()) {
                        pp.hideBossBar(bar);
                    }
                }
            }, 24L);
        }
        valkDuels.remove(f.valk);
    }

    /** Висота землі під точкою кола (шукаємо поруч із висотою центру, щоб не вилізти на дах чи в печеру). */
    private static double valkGround(World w, double x, double y0, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y0);
        for (int dy = 4; dy >= -6; dy--) {
            Block b = w.getBlockAt(bx, by + dy, bz);
            if (b.getType().isSolid() && !b.getRelative(0, 1, 0).getType().isSolid()) {
                return by + dy + 1;
            }
        }
        return y0;
    }

    private void tickValk() {
        vTick++;
        if (vTick % 4 == 0) {
            valkAdopt();
        }
        if (valkDuels.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (ValkDuel f : new ArrayList<>(valkDuels.values())) {
            Entity en = Bukkit.getEntity(f.valk);
            if (!(en instanceof org.bukkit.entity.Mob v) || !v.isValid() || v.isDead()) {
                if (en == null || !en.isValid()) {
                    valkDuels.remove(f.valk);
                }
                continue;
            }
            World w = v.getWorld();
            Player p = Bukkit.getPlayer(f.chosen);
            if (p == null || !p.isOnline() || p.isDead() || p.getWorld() != w
                    || p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                valkLeave(f, null);
                continue;
            }
            // світлове коло: точки по рельєфу, щільно, і світлові стовпчики, щоб межу було видно здалеку
            int pts = (int) Math.max(48, f.r * 6);
            for (int a = 0; a < pts; a++) {
                double ang = Math.PI * 2 * a / pts + vTick * 0.01;
                double x = f.c.getX() + Math.cos(ang) * f.r;
                double z = f.c.getZ() + Math.sin(ang) * f.r;
                double y = valkGround(w, x, f.c.getY(), z);
                w.spawnParticle(Particle.DUST, x, y + 0.15, z, 1, 0, 0.05, 0, 0, sunDust(2.0f));
                if (a % 8 == (int) (vTick % 8)) {
                    w.spawnParticle(Particle.END_ROD, x, y + 0.2, z, 1, 0, 0.6, 0, 0.0);
                }
            }
            if (vTick % 4 == 0) {
                w.spawnParticle(Particle.END_ROD, v.getLocation().add(0, 1.6, 0), 2, 0.4, 0.5, 0.4, 0.01);
            }
            if (now < f.startAt) {
                v.setTarget(null);
                v.lookAt(p);
                continue;
            }
            v.getPersistentDataContainer().set(keyProvoked, PersistentDataType.BYTE, (byte) 1);
            Location pl0 = p.getLocation();
            double dc = Math.hypot(pl0.getX() - f.c.getX(), pl0.getZ() - f.c.getZ());
            if (dc > f.r + 0.5 && now - f.hitAt < 2500) {
                // вибило її ударом - не рахуємо втечею, м'яко повертаємо в коло
                f.outSince = 0;
                Vector back = f.c.toVector().subtract(pl0.toVector()).setY(0);
                if (back.lengthSquared() > 1e-4) {
                    p.setVelocity(p.getVelocity().add(back.normalize().multiply(0.35)));
                }
            } else if (dc > f.r + 0.5) {
                if (f.outSince == 0) {
                    f.outSince = now;
                }
                long left = (long) valkCfg("leave-seconds", 6) - (now - f.outSince) / 1000;
                p.sendActionBar(pl.text("&#ffe08aПовернись у коло! &7" + Math.max(0, left) + " с"));
                if (now - f.outSince > valkCfg("leave-seconds", 6) * 1000) {
                    valkLeave(f, "flee");
                    continue;
                }
            } else {
                f.outSince = 0;
            }
            if (now >= f.warnAt) {
                for (Player o : w.getPlayers()) {
                    if (!o.equals(p) && fair(o) && Math.hypot(o.getLocation().getX() - f.c.getX(), o.getLocation().getZ() - f.c.getZ()) < f.r) {
                        o.sendActionBar(pl.text("&#ffe08aЦе не твій бій. &7Удар по Валькірії зруйнує дуель."));
                        f.warnAt = now + 2500;
                    }
                }
            }
            if (f.airborne) {
                continue;
            }
            Location vl = v.getLocation();
            if (Math.hypot(vl.getX() - f.c.getX(), vl.getZ() - f.c.getZ()) > f.r - 1) {
                v.getPathfinder().moveTo(f.c, 1.3);
            } else {
                v.setTarget(p);
            }
            double max = v.getAttribute(Attribute.MAX_HEALTH).getValue();
            if (!f.phase2 && v.getHealth() <= max * valkCfg("rage-at", 0.4)) {
                f.phase2 = true;
                animate(v, "rage");
                f.sayAt = 0;
                valkSay(f, "rage", true);
                v.setHealth(Math.min(max, v.getHealth() + max * 0.05));
                AttributeInstance sp = v.getAttribute(Attribute.MOVEMENT_SPEED);
                if (sp != null) {
                    sp.setBaseValue(sp.getBaseValue() * 1.2);
                }
                v.setGlowing(true);
                w.playSound(vl, Sound.ENTITY_WARDEN_SONIC_CHARGE, 0.7f, 1.8f);
                w.spawnParticle(Particle.FLASH, vl.clone().add(0, 1.5, 0), 1, 0, 0, 0, 0, org.bukkit.Color.WHITE);
                w.spawnParticle(Particle.DUST, vl.clone().add(0, 1.2, 0), 120, 1.5, 1.2, 1.5, 0, sunDust(1.8f));
                f.thrustAt = now + 1700;
                continue;
            }
            double cd = f.phase2 ? 0.7 : 1.0;
            double d = vl.distance(pl0);
            if (d <= 2.6 && now >= f.bashAt) {
                f.bashAt = now + (long) (valkCfg("bash-seconds", 7) * 1000 * cd);
                f.thrustAt = Math.max(f.thrustAt, now + 900);
                valkBash(f, v, p);
            } else if (d <= 5.0 && now >= f.thrustAt) {
                f.thrustAt = now + (long) (valkCfg("thrust-seconds", 2.2) * 1000 * cd);
                valkThrust(f, v, p);
            } else if (d >= 5.5 && now >= f.diveAt) {
                f.diveAt = now + (long) (valkCfg("dive-seconds", 14) * 1000 * cd);
                f.thrustAt = Math.max(f.thrustAt, now + 2000);
                valkDive(f, v, p);
            } else if (now >= f.flashAt) {
                f.flashAt = now + (long) (valkCfg("flash-seconds", 16) * 1000 * cd);
                f.thrustAt = Math.max(f.thrustAt, now + 1400);
                valkFlash(f, v, p);
            }
        }
    }

    private double valkDmg(ValkDuel f, String k, double def) {
        return valkCfg(k, def) * (f.phase2 ? valkCfg("rage-damage", 1.3) : 1.0);
    }

    private static boolean inFront(LivingEntity who, Location of, double minDot) {
        Vector look = who.getLocation().getDirection().setY(0);
        Vector to = of.toVector().subtract(who.getLocation().toVector()).setY(0);
        if (look.lengthSquared() < 1e-4 || to.lengthSquared() < 1e-4) {
            return true;
        }
        return look.normalize().dot(to.normalize()) >= minDot;
    }

    /** Випад списом: короткий розгін і довгий укол по прямій. Щит гравця його приймає. */
    private void valkThrust(ValkDuel f, org.bukkit.entity.Mob v, Player p) {
        v.lookAt(p);
        animate(v, "attack");
        if (ThreadLocalRandom.current().nextInt(3) == 0) {
            valkSay(f, "thrust", false);
        }
        World w = v.getWorld();
        w.playSound(v.getLocation(), Sound.ITEM_CROSSBOW_LOADING_START, 1.0f, 1.4f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!v.isValid() || f.over) {
                return;
            }
            Location from = v.getLocation();
            Vector dir = p.getLocation().toVector().subtract(from.toVector()).setY(0);
            if (dir.lengthSquared() < 1e-4) {
                return;
            }
            dir.normalize();
            v.setVelocity(dir.clone().multiply(0.5).setY(0.05));
            w.playSound(from, Sound.ITEM_TRIDENT_THROW, 1.1f, 1.2f);
            double len = valkCfg("thrust-reach", 5.0);
            for (double t = 0.6; t <= len; t += 0.35) {
                w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)).add(0, 1.3, 0), 1, 0.02, 0.02, 0.02, 0,
                        t > len - 0.8 ? new Particle.DustOptions(org.bukkit.Color.WHITE, 1.1f) : sunDust(0.9f));
            }
            Vector rel = p.getLocation().toVector().subtract(from.toVector()).setY(0);
            double along = rel.dot(dir);
            double side = rel.clone().subtract(dir.clone().multiply(along)).length();
            if (along > 0 && along <= len + 0.4 && side <= 1.2 && v.hasLineOfSight(p)) {
                f.hitAt = System.currentTimeMillis();
                p.damage(valkDmg(f, "thrust-damage", 8), v);
                p.setVelocity(p.getVelocity().add(dir.clone().multiply(0.2).setY(0.1)));
            }
        }, 6L);
    }

    /** Удар щитом: відкидає і вибиває щит із рук на 5 с. */
    private void valkBash(ValkDuel f, org.bukkit.entity.Mob v, Player p) {
        v.lookAt(p);
        animate(v, "bash");
        valkSay(f, "bash", false);
        World w = v.getWorld();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!v.isValid() || f.over) {
                return;
            }
            w.playSound(v.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.3f, 0.6f);
            if (p.getLocation().distanceSquared(v.getLocation()) <= 3.4 * 3.4 && inFront(v, p.getLocation(), 0.2)) {
                Vector dir = p.getLocation().toVector().subtract(v.getLocation().toVector()).setY(0);
                if (dir.lengthSquared() > 1e-4) {
                    dir.normalize();
                }
                boolean had = p.isBlocking();
                f.hitAt = System.currentTimeMillis();
                p.damage(valkDmg(f, "bash-damage", 4), v);
                p.setVelocity(dir.multiply(0.75).setY(0.3));
                p.setCooldown(Material.SHIELD, (int) (valkCfg("shield-break-seconds", 5) * 20));
                if (had) {
                    p.clearActiveItem();
                    w.playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
                    p.sendActionBar(pl.text("&#ffe08aЩит вибито з рук!"));
                }
                w.spawnParticle(Particle.CRIT, p.getLocation().add(0, 1, 0), 18, 0.3, 0.4, 0.3, 0.2);
            }
        }, 6L);
    }

    /** Піке: злітає, коло на землі показує, куди впаде, за секунду - удар згори. */
    private void valkDive(ValkDuel f, org.bukkit.entity.Mob v, Player p) {
        animate(v, "dive");
        valkSay(f, "dive", false);
        World w = v.getWorld();
        f.airborne = true;
        v.setTarget(null);
        w.playSound(v.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1.4f, 0.7f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (v.isValid() && !f.over) {
                v.setVelocity(new Vector(0, 1.25, 0));
            }
        }, 4L);
        final Location[] spot = new Location[1];
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!v.isValid() || f.over) {
                f.airborne = false;
                return;
            }
            spot[0] = p.getLocation().clone();
        }, 9L);
        for (int t = 10; t <= 20; t += 2) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (spot[0] == null || f.over) {
                    return;
                }
                for (int a = 0; a < 24; a++) {
                    double ang = Math.PI * 2 * a / 24;
                    w.spawnParticle(Particle.DUST, spot[0].clone().add(Math.cos(ang) * 2.6, 0.15, Math.sin(ang) * 2.6), 1, 0, 0, 0, 0, sunDust(1.4f));
                }
                w.spawnParticle(Particle.END_ROD, spot[0].clone().add(0, 0.2, 0), 3, 0.6, 0, 0.6, 0);
            }, t);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!v.isValid() || spot[0] == null || f.over) {
                f.airborne = false;
                return;
            }
            Location above = spot[0].clone().add(0, 5, 0);
            above.setDirection(spot[0].toVector().subtract(above.toVector()));
            if (above.getBlock().isPassable() && above.clone().add(0, 1, 0).getBlock().isPassable()) {
                v.teleport(above);
            }
            v.setVelocity(new Vector(0, -1.8, 0));
        }, 20L);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            f.airborne = false;
            if (!v.isValid() || spot[0] == null || f.over) {
                return;
            }
            Location c = spot[0];
            w.playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.6f);
            w.playSound(c, Sound.ITEM_TRIDENT_HIT_GROUND, 1.4f, 0.7f);
            w.spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.4, 0), 2, 0.3, 0, 0.3, 0);
            w.spawnParticle(Particle.DUST, c.clone().add(0, 0.4, 0), 60, 2, 0.2, 2, 0, sunDust(1.6f));
            if (p.getLocation().distanceSquared(c) <= 2.8 * 2.8) {
                Vector out = p.getLocation().toVector().subtract(c.toVector()).setY(0);
                if (out.lengthSquared() < 1e-4) {
                    out = new Vector(0.3, 0, 0);
                }
                f.hitAt = System.currentTimeMillis();
                p.damage(valkDmg(f, "dive-damage", 11), v);
                p.setVelocity(out.normalize().multiply(0.5).setY(0.4));
            }
        }, 26L);
    }

    /** Спалах: блискавка б'є туди, де стояв гравець; хто дивиться на Валькірію в цю мить - засліплений. */
    private void valkFlash(ValkDuel f, org.bukkit.entity.Mob v, Player p) {
        animate(v, "flash");
        f.sayAt = 0;
        valkSay(f, "flash", true);
        World w = v.getWorld();
        Location at = p.getLocation().clone();
        w.playSound(v.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1.2f, 1.6f);
        for (int t = 0; t <= 14; t += 2) {
            final int k = t;
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (f.over) {
                    return;
                }
                double rr = 2.2 * (1 - k / 16.0) + 0.3;
                for (int a = 0; a < 16; a++) {
                    double ang = Math.PI * 2 * a / 16 + k * 0.2;
                    w.spawnParticle(Particle.DUST, at.clone().add(Math.cos(ang) * rr, 0.15, Math.sin(ang) * rr), 1, 0, 0, 0, 0, sunDust(1.2f));
                }
                w.spawnParticle(Particle.END_ROD, v.getLocation().add(0, 3.2, 0), 2, 0.1, 0.3, 0.1, 0.02);
            }, t);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!v.isValid() || f.over) {
                return;
            }
            w.strikeLightningEffect(at);
            w.spawnParticle(Particle.FLASH, v.getLocation().add(0, 2.5, 0), 1, 0, 0, 0, 0, org.bukkit.Color.WHITE);
            if (p.getLocation().distanceSquared(at) <= 2.2 * 2.2) {
                p.damage(valkDmg(f, "flash-damage", 7), v);
            }
            Vector look = p.getEyeLocation().getDirection();
            Vector to = v.getEyeLocation().toVector().subtract(p.getEyeLocation().toVector());
            if (to.lengthSquared() > 1e-4 && look.dot(to.normalize()) > 0.72 && p.hasLineOfSight(v)) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, (int) (valkCfg("blind-seconds", 2.5) * 20), 0, false, false));
                p.sendActionBar(pl.text("&#ffe08aТи подивився на сонце."));
            }
        }, 16L);
    }

    /** Чесність дуелі: б'є тільки обраний; щит Валькірії тримає удари спереду; падіння їй не шкодить. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onValkHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!isDef(e.getEntity(), d -> d.valk)) {
            return;
        }
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL) {
            e.setCancelled(true);
            return;
        }
        ValkDuel f = valkDuels.get(e.getEntity().getUniqueId());
        if (f == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < f.startAt || f.over) {
            e.setCancelled(true);
            return;
        }
        if (!(e instanceof EntityDamageByEntityEvent be)) {
            return;
        }
        Entity src = be.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : be.getDamager();
        if (src instanceof Player o && !o.getUniqueId().equals(f.chosen)) {
            e.setCancelled(true);
            for (Player pp : f.c.getWorld().getPlayers()) {
                if (pp.getLocation().distanceSquared(f.c) < (f.r + 24) * (f.r + 24)) {
                    pp.sendMessage(pl.text("&7" + o.getName() + " втрутився в чесну дуель."));
                }
            }
            valkLeave(f, "interfere");
            return;
        }
        if (!(src instanceof Player p)) {
            // чужі звірі, големи, моби - не рахуються
            e.setCancelled(true);
            return;
        }
        LivingEntity v = (LivingEntity) e.getEntity();
        if (f.airborne || !inFront(v, p.getLocation(), 0.35) || now < f.shieldOffUntil) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean axe = hand != null && hand.getType().name().endsWith("_AXE");
        boolean charge = p.isSprinting() && hand != null && hand.hasItemMeta() && hand.getItemMeta().hasItemModel()
                && "valk_spear".equals(hand.getItemMeta().getItemModel().getKey());
        boolean projectile = be.getDamager() instanceof Projectile;
        double chance = f.phase2 ? valkCfg("block-chance-rage", 0.35) : valkCfg("block-chance", 0.55);
        if (!projectile && !axe && !charge && ThreadLocalRandom.current().nextDouble() >= chance) {
            return;
        }
        World w = v.getWorld();
        if (axe || charge) {
            // сокира або натиск списом вибиває її щит - удар проходить
            f.shieldOffUntil = now + (long) (valkCfg("shield-break-seconds", 5) * 1000);
            w.playSound(v.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.2f, 0.9f);
            p.sendActionBar(pl.text("&#ffe08aЩит Валькірії вибито! &7" + (int) valkCfg("shield-break-seconds", 5) + " с"));
            valkSay(f, "shieldoff", false);
            return;
        }
        e.setCancelled(true);
        animate(v, "block");
        w.playSound(v.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.2f, 1.0f);
        w.spawnParticle(Particle.DUST, v.getLocation().add(v.getLocation().getDirection().setY(0).multiply(0.7)).add(0, 1.2, 0), 10, 0.3, 0.3, 0.3, 0,
                sunDust(1.2f));
        if (be.getDamager() instanceof Projectile pr) {
            pr.remove();
        }
        if (ThreadLocalRandom.current().nextInt(3) == 0) {
            valkSay(f, "block", false);
        }
        // відповідь після блоку
        f.thrustAt = Math.min(f.thrustAt, now + 350);
    }

    /** Обрана людина не гине в дуелі: Валькірія «забирає» її з поля бою. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onValkChosenHurt(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || valkDuels.isEmpty()) {
            return;
        }
        ValkDuel f = valkDuelOf(p.getUniqueId());
        if (f == null || f.over || e.getFinalDamage() < p.getHealth()) {
            return;
        }
        if (p.getInventory().getItemInMainHand().getType() == Material.TOTEM_OF_UNDYING
                || p.getInventory().getItemInOffHand().getType() == Material.TOTEM_OF_UNDYING) {
            return;
        }
        e.setCancelled(true);
        p.setHealth(Math.min(p.getAttribute(Attribute.MAX_HEALTH).getValue(), 6));
        p.setFireTicks(0);
        valkLeave(f, "take");
        Location home = p.getRespawnLocation();
        if (home == null) {
            home = p.getWorld().getSpawnLocation();
        }
        Location fromL = p.getLocation();
        p.getWorld().spawnParticle(Particle.END_ROD, fromL.clone().add(0, 1, 0), 40, 0.4, 1.2, 0.4, 0.05);
        p.teleport(home);
        p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, (int) (valkCfg("taken-weakness-seconds", 120) * 20), 0));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 200, 0));
        p.showTitle(net.kyori.adventure.title.Title.title(pl.text("&#ffe08aТебе забрали з поля бою"),
                pl.text("&7Вальгалла почекає. Повертайся сильнішим.")));
        p.getWorld().playSound(home, Sound.BLOCK_BEACON_DEACTIVATE, 1.0f, 1.2f);
    }

    /** Ціль Валькірії - лише обраний, і лише коли дуель почалась. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onValkTarget(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() == null || !isDef(e.getEntity(), d -> d.valk)) {
            return;
        }
        ValkDuel f = valkDuels.get(e.getEntity().getUniqueId());
        if (f == null) {
            e.setCancelled(true);
            return;
        }
        if (System.currentTimeMillis() < f.startAt || f.over || !e.getTarget().getUniqueId().equals(f.chosen)) {
            e.setCancelled(true);
        } else {
            e.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onValkDeath(EntityDeathEvent e) {
        if (!isDef(e.getEntity(), d -> d.valk)) {
            return;
        }
        ValkDuel f = valkDuels.remove(e.getEntity().getUniqueId());
        Location c = e.getEntity().getLocation();
        World w = c.getWorld();
        w.spawnParticle(Particle.END_ROD, c.clone().add(0, 1, 0), 120, 0.5, 2.5, 0.5, 0.08);
        w.spawnParticle(Particle.DUST, c.clone().add(0, 1, 0), 100, 1.2, 1.4, 1.2, 0, sunDust(1.8f));
        w.playSound(c, Sound.BLOCK_BEACON_DEACTIVATE, 1.3f, 0.8f);
        if (f == null) {
            return;
        }
        f.over = true;
        valkCooldown.put(f.chosen, System.currentTimeMillis() + (long) (valkCfg("cooldown-minutes", 90) * 60000));
        Player k = e.getEntity().getKiller();
        if (k == null || !k.getUniqueId().equals(f.chosen)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            return;
        }
        f.sayAt = 0;
        valkSay(f, "defeat", true);
        k.showTitle(net.kyori.adventure.title.Title.title(pl.text("&#ffe08aГідний"), pl.text("&7Ти переміг Валькірію в чесній дуелі.")));
        for (String cmd : pl.getConfig().getStringList("creatures.valkyrie.win-commands")) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", k.getName()));
        }
    }

    /** Слава кличе Валькірію: сильний ворог, убитий гравцем під відкритим небом - з невеликим шансом. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onGloryKill(EntityDeathEvent e) {
        Player k = e.getEntity().getKiller();
        if (k == null || !pl.getConfig().getBoolean("creatures.valkyrie.glory.enabled", true)) {
            return;
        }
        LivingEntity dead = e.getEntity();
        if (isDef(dead, d -> d.valk || d.ally) || dead instanceof Player) {
            return;
        }
        String did = defIdOf(dead);
        Def d = did == null ? null : defs.get(did);
        boolean strong = (d != null && (d.boss || d.health >= valkCfg("glory.min-health", 120)))
                || switch (dead.getType()) {
                    case WITHER, ENDER_DRAGON, WARDEN, ELDER_GUARDIAN, RAVAGER -> true;
                    default -> false;
                };
        if (!strong) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() * 100 >= valkCfg("glory.chance", 15)) {
            return;
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (k.isOnline() && fair(k) && !isAfk(k)) {
                valkCall(k, false);
            }
        }, 60L);
    }

    // ======================= 0.25: вихор =======================

    /** Що підхопив кожен вихор (падає, коли його вбʼють). */
    private final Map<UUID, List<ItemStack>> whirlLoot = new HashMap<>();
    /** Влучання кинутим поспіль; після N вихор спадає. */
    private final Map<UUID, Integer> whirlHits = new HashMap<>();
    /** Спалий вихор: до якого часу чортик стоїть беззахисний. */
    private final Map<UUID, Long> whirlDown = new HashMap<>();
    private final Map<UUID, Long> tossed = new HashMap<>();
    private long wTick;

    private boolean whirlFallen(UUID u) {
        return whirlDown.getOrDefault(u, 0L) > System.currentTimeMillis();
    }

    private void tickWhirl() {
        wTick++;
        long now = System.currentTimeMillis();
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || !isDef(mob, d -> d.whirl)) {
                continue;
            }
            Location c = mob.getLocation();
            World w = c.getWorld();
            Long down = whirlDown.get(u);
            if (down != null) {
                if (down > now) {
                    if (wTick % 4 == 0) {
                        w.spawnParticle(Particle.DUST_PLUME, c.clone().add(0, 0.3, 0), 3, 0.4, 0.1, 0.4, 0.01);
                    }
                    continue;
                }
                // знову здіймається
                whirlDown.remove(u);
                whirlHits.remove(u);
                mob.setAI(true);
                stopAnimation(mob, "fall");
                animate(mob, "idle");
                w.playSound(c, Sound.ENTITY_BREEZE_IDLE_GROUND, 1.2f, 0.6f);
            }
            // пиловий стовп
            double a0 = wTick * 0.6;
            for (int i = 0; i < 4; i++) {
                double h = (i + (wTick % 3) / 3.0) * 0.6;
                double r = 0.4 + h * 0.45;
                double a = a0 + i * 1.7;
                w.spawnParticle(Particle.DUST_PLUME, c.clone().add(Math.cos(a) * r, h, Math.sin(a) * r), 1, 0, 0, 0, 0.0);
            }
            if (wTick % 20 == 0) {
                w.playSound(c, Sound.ENTITY_BREEZE_WHIRL, 0.8f, 0.7f);
            }
            for (Entity near : mob.getNearbyEntities(2.6, 3.0, 2.6)) {
                if (near == mob) {
                    continue;
                }
                Vector to = c.toVector().subtract(near.getLocation().toVector()).setY(0);
                Vector tan = new Vector(-to.getZ(), 0, to.getX());
                if (tan.lengthSquared() > 0.01) {
                    tan.normalize();
                }
                if (near instanceof Item it) {
                    // підхоплює все, що лежить на землі
                    if (it.getTicksLived() > 20 && it.getPickupDelay() < 1000) {
                        whirlLoot.computeIfAbsent(u, k -> new ArrayList<>()).add(it.getItemStack());
                        w.spawnParticle(Particle.CLOUD, it.getLocation(), 4, 0.1, 0.1, 0.1, 0.02);
                        it.remove();
                    }
                } else if (near instanceof Player p) {
                    if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                        continue;
                    }
                    Long t = tossed.get(p.getUniqueId());
                    if (t == null || t < now) {
                        tossed.put(p.getUniqueId(), now + 3500);
                        p.setVelocity(tan.multiply(0.6).setY(pl.getConfig().getDouble("creatures.whirl.toss", 1.25)));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 80, 0, false, false));
                        Def wd = defs.get(String.valueOf(defIdOf(mob)));
                        if (wd != null) {
                            voice(mob, wd, "laugh", 1.0f);
                        }
                        w.playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.0f, 0.6f);
                    }
                } else if (near instanceof org.bukkit.entity.Animals || near instanceof org.bukkit.entity.Ambient) {
                    near.setVelocity(tan.multiply(0.45).add(to.normalize().multiply(0.15)).setY(0.35));
                }
            }
        }
        whirlLoot.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        whirlHits.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        tossed.values().removeIf(v -> v < now);
    }


    // ---------------- 0.26: Мара ----------------
    private static final NamespacedKey SEAL_ASLEEP = new NamespacedKey("questglyphs", "seal_asleep_until");
    private final NamespacedKey maraFakeKey = new NamespacedKey("questnpc", "mara_fake");
    private final Map<UUID, Long> maraBlinkCd = new HashMap<>();
    private final Map<UUID, Long> maraScareAt = new HashMap<>();
    private final Map<UUID, Long> maraFakes = new HashMap<>();
    private final Map<UUID, Location> maraStillPos = new HashMap<>();
    private final Map<UUID, Long> maraStillSince = new HashMap<>();
    private final Set<UUID> maraGone = new HashSet<>();
    private long mTick;

    private static boolean lightInOffhand(Player p) {
        Material m = p.getInventory().getItemInOffHand().getType();
        return m == Material.TORCH || m == Material.SOUL_TORCH || m == Material.LANTERN || m == Material.SOUL_LANTERN
                || m == Material.COPPER_TORCH || m.name().endsWith("_LANTERN");
    }

    /** Мара позаду гравця (гравець дивиться від неї). */
    private static boolean behind(Player p, Entity e) {
        Vector look = p.getLocation().getDirection().setY(0);
        Vector to = e.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        if (look.lengthSquared() < 1e-4 || to.lengthSquared() < 1e-4) {
            return false;
        }
        return look.normalize().dot(to.normalize()) < 0.2;
    }

    private boolean playerStill(Player p) {
        Long since = maraStillSince.get(p.getUniqueId());
        return since != null && System.currentTimeMillis() - since >= pl.getConfig().getLong("creatures.mara.still-seconds", 2) * 1000;
    }

    private void tickMara() {
        mTick++;
        long now = System.currentTimeMillis();
        Set<UUID> watched = new HashSet<>();
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || !isDef(mob, d -> d.mara) || maraGone.contains(u)) {
                continue;
            }
            Location c = mob.getLocation();
            World w = c.getWorld();
            // приспана печаткою Перто: сон і народжує, і розвіює її
            Long asleep = mob.getPersistentDataContainer().get(SEAL_ASLEEP, org.bukkit.persistence.PersistentDataType.LONG);
            if (asleep != null && asleep > now) {
                maraVanish(mob, "&8&oМара розвіялась уві сні.");
                continue;
            }
            // серпанок
            w.spawnParticle(Particle.DUST, c.clone().add(0, 0.4, 0), 3, 0.35, 0.25, 0.35, 0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(70, 68, 82), 1.4f));
            if (mTick % 3 == 0) {
                w.spawnParticle(Particle.SMOKE, c.clone().add(0, 1.2, 0), 1, 0.2, 0.5, 0.2, 0.005);
            }
            Player t = mob.getTarget() instanceof Player tp ? tp : null;
            if (t == null) {
                double best = 20 * 20;
                for (Player p : w.getPlayers()) {
                    if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                        continue;
                    }
                    double d2 = p.getLocation().distanceSquared(c);
                    if (d2 < best) {
                        best = d2;
                        t = p;
                    }
                }
                if (t != null) {
                    mob.setTarget(t);
                }
            }
            // коні лякаються й тікають
            if (mTick % 10 == 0) {
                for (Entity near : mob.getNearbyEntities(8, 4, 8)) {
                    if (near instanceof org.bukkit.entity.AbstractHorse h) {
                        Vector away = h.getLocation().toVector().subtract(c.toVector()).setY(0);
                        if (away.lengthSquared() > 0.01) {
                            h.setVelocity(away.normalize().multiply(0.9).setY(0.3));
                        }
                        w.playSound(h.getLocation(), Sound.ENTITY_HORSE_ANGRY, 1.0f, 1.2f);
                    }
                }
            }
            if (t == null || t.getWorld() != w) {
                continue;
            }
            watched.add(t.getUniqueId());
            double dist = t.getLocation().distance(c);
            // не дивись на неї: від погляду розчиняється й виринає за спиною
            if (dist < 24 && now >= maraBlinkCd.getOrDefault(u, 0L)) {
                Vector toMob = mob.getEyeLocation().toVector().subtract(t.getEyeLocation().toVector());
                if (toMob.lengthSquared() > 0.01 && t.getEyeLocation().getDirection().dot(toMob.normalize()) > 0.965 && t.hasLineOfSight(mob)) {
                    maraBlinkCd.put(u, now + pl.getConfig().getLong("creatures.mara.blink-cooldown", 3) * 1000);
                    maraBlinkBehind(mob, t);
                    continue;
                }
            }
            // смолоскип у лівій руці не пускає її до спини
            if (dist < 3.5 && lightInOffhand(t) && behind(t, mob)) {
                Vector away = c.toVector().subtract(t.getLocation().toVector()).setY(0);
                if (away.lengthSquared() > 0.01) {
                    mob.setVelocity(away.normalize().multiply(0.7).setY(0.15));
                }
                w.spawnParticle(Particle.SMOKE, c.clone().add(0, 1, 0), 8, 0.3, 0.5, 0.3, 0.02);
            }
            // жахи: фантомні звуки, примари, шепіт
            if (dist < 20) {
                Long at = maraScareAt.get(t.getUniqueId());
                if (at == null) {
                    maraScareAt.put(t.getUniqueId(), now + 6000);
                } else if (now >= at) {
                    maraScareAt.put(t.getUniqueId(), now + pl.getConfig().getLong("creatures.mara.scare-seconds", 20) * 1000);
                    maraScare(t);
                }
            }
        }
        // хто стоїть на місці - на того Мара тисне сильніше
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID pu = p.getUniqueId();
            if (!watched.contains(pu)) {
                maraStillPos.remove(pu);
                maraStillSince.remove(pu);
                continue;
            }
            Location last = maraStillPos.get(pu);
            if (last == null || last.getWorld() != p.getWorld() || last.distanceSquared(p.getLocation()) > 0.09) {
                maraStillPos.put(pu, p.getLocation());
                maraStillSince.put(pu, now);
            }
        }
        maraFakes.entrySet().removeIf(e -> {
            Entity f = Bukkit.getEntity(e.getKey());
            if (f == null || !f.isValid()) {
                return true;
            }
            if (e.getValue() < now) {
                f.getWorld().spawnParticle(Particle.SMOKE, f.getLocation().add(0, 1, 0), 15, 0.3, 0.6, 0.3, 0.02);
                f.remove();
                return true;
            }
            return false;
        });
        maraBlinkCd.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        maraGone.removeIf(k -> Bukkit.getEntity(k) == null);
        maraScareAt.keySet().removeIf(k -> Bukkit.getPlayer(k) == null);
    }

    /** Розчиняється й виринає за спиною гравця. */
    private void maraBlinkBehind(org.bukkit.entity.Mob mob, Player t) {
        Location from = mob.getLocation();
        World w = from.getWorld();
        Vector back = t.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 1e-4) {
            back = new Vector(0, 0, 1);
        }
        back.normalize().multiply(-3.2);
        Location to = null;
        Location base = t.getLocation().add(back);
        for (int dy = 0; dy <= 3 && to == null; dy++) {
            for (int sgn : new int[]{1, -1}) {
                Block feet = base.clone().add(0, dy * sgn, 0).getBlock();
                if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable()
                        && feet.getRelative(0, -1, 0).getType().isSolid()) {
                    to = feet.getLocation().add(0.5, 0, 0.5);
                    break;
                }
            }
        }
        animate(mob, "vanish");
        w.spawnParticle(Particle.DUST, from.clone().add(0, 1, 0), 40, 0.4, 0.9, 0.4, 0,
                new Particle.DustOptions(org.bukkit.Color.fromRGB(60, 58, 72), 1.8f));
        w.playSound(from, Sound.ENTITY_VEX_CHARGE, 0.6f, 0.5f);
        if (to == null) {
            return;
        }
        Location dest = to;
        dest.setDirection(t.getLocation().toVector().subtract(dest.toVector()));
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!mob.isValid()) {
                return;
            }
            mob.teleport(dest);
            animate(mob, "idle");
            w.spawnParticle(Particle.DUST, dest.clone().add(0, 1, 0), 30, 0.3, 0.8, 0.3, 0,
                    new Particle.DustOptions(org.bukkit.Color.fromRGB(60, 58, 72), 1.6f));
            t.playSound(dest, Sound.ENTITY_ALLAY_AMBIENT_WITHOUT_ITEM, 0.5f, 0.4f);
        }, 8L);
    }

    private void maraScare(Player t) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Vector back = t.getLocation().getDirection().setY(0);
        if (back.lengthSquared() < 1e-4) {
            back = new Vector(0, 0, 1);
        }
        Location behindLoc = t.getLocation().add(back.normalize().multiply(-4));
        Sound[] sounds = {Sound.ENTITY_CREEPER_PRIMED, Sound.BLOCK_WOODEN_DOOR_OPEN, Sound.BLOCK_STONE_STEP,
                Sound.ENTITY_ZOMBIE_AMBIENT, Sound.ENTITY_SPIDER_AMBIENT, Sound.BLOCK_GRAVEL_STEP};
        Sound snd = sounds[r.nextInt(sounds.length)];
        t.playSound(behindLoc, snd, 0.9f, 0.9f);
        if (snd == Sound.BLOCK_STONE_STEP || snd == Sound.BLOCK_GRAVEL_STEP) {
            for (int i = 1; i <= 3; i++) {
                Bukkit.getScheduler().runTaskLater(pl, () -> t.playSound(behindLoc, snd, 0.8f, 0.9f), i * 6L);
            }
        }
        if (r.nextDouble() < 0.35) {
            t.sendMessage(pl.text("&8&o...чому ти не спиш?.."));
        }
        if (r.nextDouble() * 100 < pl.getConfig().getDouble("creatures.mara.phantom-chance", 30)) {
            // несправжній моб: бачить лише цей гравець, зникає від першого удару
            Location at = t.getLocation().add(back.normalize().multiply(-6));
            Block feet = at.getBlock();
            if (!feet.isPassable() || !feet.getRelative(0, 1, 0).isPassable() || !feet.getRelative(0, -1, 0).getType().isSolid()) {
                return;
            }
            EntityType type = r.nextBoolean() ? EntityType.ZOMBIE : EntityType.SKELETON;
            Entity f = at.getWorld().spawn(feet.getLocation().add(0.5, 0, 0.5), type.getEntityClass(), e -> {
                e.setVisibleByDefault(false);
                e.setPersistent(false);
                e.setSilent(true);
                e.getPersistentDataContainer().set(maraFakeKey, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                if (e instanceof LivingEntity le) {
                    le.setAI(false);
                    le.setCollidable(false);
                }
                e.setRotation(t.getLocation().getYaw() + 180, 0);
            });
            t.showEntity(pl, f);
            maraFakes.put(f.getUniqueId(), System.currentTimeMillis() + 10000);
        }
    }

    private void maraVanish(org.bukkit.entity.Mob mob, String msg) {
        maraGone.add(mob.getUniqueId());
        mob.setAI(false);
        animate(mob, "vanish");
        Location l = mob.getLocation().add(0, 1, 0);
        l.getWorld().spawnParticle(Particle.DUST, l, 60, 0.5, 1.0, 0.5, 0,
                new Particle.DustOptions(org.bukkit.Color.fromRGB(70, 68, 82), 2.0f));
        l.getWorld().playSound(l, Sound.ENTITY_VEX_DEATH, 0.8f, 0.5f);
        if (msg != null) {
            for (Player p : l.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(l) < 24 * 24) {
                    p.sendActionBar(pl.text(msg));
                }
            }
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (mob.isValid()) {
                mob.remove();
            }
        }, 8L);
    }

    /** Удар Мари: зі спини - сліпота й «важкість»; хто стоїть на місці, тому гірше. Смолоскип у лівій руці захищає. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMaraHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isDef(e.getDamager(), d -> d.mara)) {
            return;
        }
        Entity mara = e.getDamager();
        if (!behind(p, mara)) {
            return;
        }
        if (lightInOffhand(p)) {
            e.setCancelled(true);
            Vector away = mara.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (away.lengthSquared() > 0.01) {
                mara.setVelocity(away.normalize().multiply(0.8).setY(0.2));
            }
            p.sendActionBar(pl.text("&eСвітло в лівій руці відігнало Мару."));
            return;
        }
        boolean still = playerStill(p);
        int amp = still ? 1 : 0;
        int dur = still ? 90 : 60;
        p.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, dur, 0, false, false));
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, dur, amp, false, true));
        p.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, dur + 40, amp, false, true));
        p.sendActionBar(pl.text(still ? "&7Мара всілась на груди... &8рухайся!" : "&7Щось важке тисне на груди..."));
        animate(mara, "attack");
    }

    /** Залізо Мара не любить: залізна зброя б'є сильніше. Примари зникають від першого удару. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onHitMara(EntityDamageByEntityEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(maraFakeKey, org.bukkit.persistence.PersistentDataType.BYTE)) {
            e.setCancelled(true);
            Entity f = e.getEntity();
            f.getWorld().spawnParticle(Particle.SMOKE, f.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
            if (e.getDamager() instanceof Player p) {
                p.playSound(f.getLocation(), Sound.ENTITY_VEX_DEATH, 0.6f, 1.6f);
            }
            maraFakes.remove(f.getUniqueId());
            f.remove();
            return;
        }
        if (!isDef(e.getEntity(), d -> d.mara) || !(e.getDamager() instanceof Player p)) {
            return;
        }
        Material hand = p.getInventory().getItemInMainHand().getType();
        if (hand == Material.IRON_SWORD || hand == Material.IRON_AXE) {
            e.setDamage(e.getDamage() * (1 + pl.getConfig().getDouble("creatures.mara.iron-bonus", 30) / 100.0));
            Location l = e.getEntity().getLocation().add(0, 1.2, 0);
            l.getWorld().spawnParticle(Particle.CRIT, l, 6, 0.3, 0.4, 0.3, 0.1);
        }
    }

    /** Ліг у ліжко - усі Мари довкола розсипаються. */
    @EventHandler
    public void onBedMara(org.bukkit.event.player.PlayerBedEnterEvent e) {
        Player p = e.getPlayer();
        boolean any = false;
        for (Entity en : p.getNearbyEntities(48, 24, 48)) {
            if (en instanceof org.bukkit.entity.Mob mob && isDef(mob, d -> d.mara) && !maraGone.contains(mob.getUniqueId())) {
                maraVanish(mob, null);
                any = true;
            }
        }
        if (any) {
            p.sendMessage(pl.text("&8&oМари довкола розсипаються сірим пилом. Спи спокійно."));
        }
    }


    // ---------------- 0.27: Дівча Трояндового Куща (Печать Виклику) ----------------
    /** Бій з Леді: центр арени, кущ, фаза, таймери, червона стежка. Ключ - UUID Леді. */
    private static final class RoseFight {
        Location c;
        UUID lady;
        UUID bush;
        boolean phase2;
        boolean prisonDone;
        long phase2At;
        long sweepAt;
        long thornAt;
        long dashAt;
        long healAt;
        long sayAt;
        long emptySince;
        final List<double[]> trail = new ArrayList<>();
        final Set<UUID> inside = new HashSet<>();
        final Map<UUID, Long> trailHurt = new HashMap<>();
        UUID prisoner;
        Location prisonAt;
        long prisonUntil;
    }

    private final Map<UUID, RoseFight> roseFights = new HashMap<>();
    /** Кущі, з яких Леді ще не вийшла. */
    private final List<Location> rosePending = new ArrayList<>();
    private long rTick;

    private double roseCfg(String k, double def) {
        return pl.getConfig().getDouble("creatures.rose." + k, def);
    }

    private static Particle.DustOptions roseDust(int r, int g, int b, float size) {
        return new Particle.DustOptions(org.bukkit.Color.fromRGB(r, g, b), size);
    }

    private List<Player> roseFighters(RoseFight f, double r) {
        List<Player> out = new ArrayList<>();
        for (Player p : f.c.getWorld().getPlayers()) {
            if (fair(p) && p.getLocation().distanceSquared(f.c) <= r * r) {
                out.add(p);
            }
        }
        return out;
    }

    /** Печать Виклику: кущ проростає, колючки замикають арену, за кілька секунд з бутона виходить Дівча. */
    boolean roseSummon(Location at, Player by) {
        List<Location> busy = new ArrayList<>(rosePending);
        for (RoseFight f : roseFights.values()) {
            busy.add(f.c);
        }
        for (Location bc : busy) {
            if (bc.getWorld() == at.getWorld() && bc.distanceSquared(at) < 40 * 40) {
                if (by != null) {
                    by.sendMessage(pl.text("&7Тут уже росте трояндовий кущ. Спершу розберіться з Дівчам."));
                }
                return false;
            }
        }
        // заготовки оновлюємо щоразу: ім'я й цифри беруться з creatures.rose.*
        Def ld = preset("rose_lady");
        Def bd = preset("rose_bush");
        defs.put(ld.id, ld);
        defs.put(bd.id, bd);
        save();
        Location c = at.clone().add(0.5, 0, 0.5);
        World w = c.getWorld();
        LivingEntity bush = spawn(bd, c, null, null);
        if (bush == null) {
            return false;
        }
        if (bush instanceof org.bukkit.entity.Mob bm) {
            bm.setAI(false);
        }
        bush.setSilent(true);
        double radius = roseCfg("arena-radius", 15);
        w.playSound(c, Sound.BLOCK_SWEET_BERRY_BUSH_PLACE, 1.5f, 0.5f);
        w.playSound(c, Sound.AMBIENT_CAVE, 1.0f, 0.6f);
        for (Player p : w.getPlayers()) {
            if (p.getLocation().distanceSquared(c) < (radius + 20) * (radius + 20)) {
                p.sendMessage(pl.text("&#ff4a5eЗ-під землі проростає трояндовий кущ, і колючки замикають коло..."));
            }
        }
        final Def ladyDef = ld;
        rosePending.add(c);
        for (int i = 0; i < 6; i++) {
            final int k = i;
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                double rr = radius * (k + 1) / 6.0;
                for (int a = 0; a < 48; a++) {
                    double ang = Math.PI * 2 * a / 48;
                    w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(ang) * rr, 0.3, Math.sin(ang) * rr), 1, 0, 0.2, 0, 0, roseDust(40, 90, 30, 1.4f));
                }
                w.spawnParticle(Particle.DUST, c.clone().add(0, 1.2, 0), 20, 0.5, 0.6, 0.5, 0, roseDust(220, 30, 50, 1.6f));
                w.playSound(c, Sound.BLOCK_GRASS_BREAK, 1.0f, 0.6f);
            }, i * 10L);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            rosePending.remove(c);
            if (!bush.isValid()) {
                return;
            }
            animate(bush, "bloom");
            Location out = c.clone().add(0, 0, -1.6);
            LivingEntity lady = spawn(ladyDef, out, null, null);
            if (lady == null) {
                return;
            }
            RoseFight f = new RoseFight();
            f.c = c;
            f.lady = lady.getUniqueId();
            f.bush = bush.getUniqueId();
            long now = System.currentTimeMillis();
            f.sweepAt = now + 2000;
            f.thornAt = now + 4000;
            f.healAt = now + 2000;
            roseFights.put(f.lady, f);
            w.spawnParticle(Particle.DUST, out.clone().add(0, 1, 0), 80, 0.6, 1.0, 0.6, 0, roseDust(220, 30, 50, 1.8f));
            w.playSound(out, Sound.ITEM_TRIDENT_RETURN, 1.0f, 0.6f);
            for (Player p : roseFighters(f, radius + 20)) {
                p.sendMessage(pl.text(roseName() + ": &f«" + roseLine("spawn") + "»"));
            }
        }, 70L);
        return true;
    }

    private void tickRose() {
        rTick++;
        if (roseFights.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean second = rTick % 4 == 0;
        double radius = roseCfg("arena-radius", 15);
        for (Iterator<Map.Entry<UUID, RoseFight>> it = roseFights.entrySet().iterator(); it.hasNext(); ) {
            RoseFight f = it.next().getValue();
            Entity le = Bukkit.getEntity(f.lady);
            if (!(le instanceof org.bukkit.entity.Mob lady) || !lady.isValid()) {
                // Леді зникла не через смерть (вивантажився чанк, прибрали командою)
                if (le == null || !le.isValid()) {
                    roseWither(f, false);
                    it.remove();
                }
                continue;
            }
            World w = f.c.getWorld();
            Entity bushE = f.bush == null ? null : Bukkit.getEntity(f.bush);
            boolean bushAlive = bushE != null && bushE.isValid() && !bushE.isDead();
            // колюча огорожа
            if (rTick % 2 == 0) {
                for (int a = 0; a < 40; a++) {
                    double ang = Math.PI * 2 * (a + (rTick % 8) / 8.0) / 40;
                    Location r = f.c.clone().add(Math.cos(ang) * radius, 0.2 + (a % 3) * 0.5, Math.sin(ang) * radius);
                    w.spawnParticle(Particle.DUST, r, 1, 0.05, 0.1, 0.05, 0, a % 5 == 0 ? roseDust(210, 30, 50, 1.3f) : roseDust(40, 80, 30, 1.2f));
                }
            }
            List<Player> in = roseFighters(f, radius + 6);
            for (Player p : in) {
                double d2 = p.getLocation().distanceSquared(f.c);
                if (d2 <= radius * radius) {
                    f.inside.add(p.getUniqueId());
                } else if (f.inside.remove(p.getUniqueId())) {
                    p.damage(roseCfg("thorn-fence-damage", 4), lady);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, false, true));
                    w.playSound(p.getLocation(), Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1.0f, 0.7f);
                    p.sendActionBar(pl.text("&cКолючки рвуть одяг і шкіру: ти вирвався з арени."));
                }
            }
            // нікого немає довго - кущ в'яне, Леді йде
            if (roseFighters(f, radius).isEmpty()) {
                if (f.emptySince == 0) {
                    f.emptySince = now;
                } else if (now - f.emptySince > roseCfg("empty-seconds", 60) * 1000) {
                    lady.remove();
                    live.remove(f.lady);
                    BossBar bar = bars.remove(f.lady);
                    if (bar != null) {
                        for (Player p : Bukkit.getOnlinePlayers()) {
                            p.hideBossBar(bar);
                        }
                    }
                    roseWither(f, false);
                    it.remove();
                    continue;
                }
            } else {
                f.emptySince = 0;
            }
            double max = lady.getAttribute(Attribute.MAX_HEALTH).getValue();
            // кущ лікує
            if (bushAlive && now >= f.healAt) {
                f.healAt = now + 2000;
                if (lady.getHealth() < max) {
                    lady.setHealth(Math.min(max, lady.getHealth() + max * roseCfg("bush-heal-percent", 1.0) / 100.0));
                    Location from = bushE.getLocation().add(0, 1, 0);
                    Vector dir = lady.getLocation().add(0, 1, 0).toVector().subtract(from.toVector());
                    for (double t = 0; t < 1; t += 0.12) {
                        w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)), 1, 0, 0, 0, 0, roseDust(240, 70, 90, 1.0f));
                    }
                }
            }
            // друга фаза
            if (!f.phase2 && lady.getHealth() <= max * 0.5) {
                f.phase2 = true;
                f.phase2At = now;
                f.dashAt = now + 1500;
                animate(lady, "cast");
                w.playSound(lady.getLocation(), Sound.ENTITY_WARDEN_ROAR, 0.6f, 1.6f);
                w.spawnParticle(Particle.DUST, lady.getLocation().add(0, 1, 0), 120, 2, 1, 2, 0, roseDust(200, 20, 40, 1.8f));
                roseSay(f, "phase2");
                for (Player p : in) {
                    p.sendMessage(pl.text("&7Кущ кровоточить пелюстками."));
                }
            }
            // повідець: у першій фазі - біля куща, у другій - в межах арени
            double leash = f.phase2 ? radius - 1.5 : roseCfg("guard-radius", 5);
            if (lady.getLocation().distanceSquared(f.c) > leash * leash) {
                lady.getPathfinder().moveTo(f.c, 1.3);
                if (!f.phase2) {
                    lady.setTarget(null);
                }
            }
            // ціль - найближчий гравець в арені
            Player near = null;
            double nd = Double.MAX_VALUE;
            for (Player p : in) {
                if (!f.inside.contains(p.getUniqueId())) {
                    continue;
                }
                double d2 = p.getLocation().distanceSquared(lady.getLocation());
                if (d2 < nd) {
                    nd = d2;
                    near = p;
                }
            }
            if (near != null && (f.phase2 || nd < 7 * 7)) {
                lady.setTarget(near);
            }
            // атаки мечем: зблизька - вихор або удар у землю, на середній відстані - випад
            double reachR = roseCfg("sweep-radius", 5.5);
            if (now >= f.sweepAt && near != null && nd <= 10 * 10) {
                if (nd <= 3.8 * 3.8) {
                    f.sweepAt = now + (long) (roseCfg("sweep-seconds", 3) * 1000);
                    if (ThreadLocalRandom.current().nextBoolean()) {
                        roseSpin(f, lady, reachR);
                    } else {
                        roseSlam(f, lady);
                    }
                } else if (nd <= reachR * reachR || (f.phase2 && nd <= 9 * 9)) {
                    f.sweepAt = now + (long) (roseCfg("sweep-seconds", 3) * 1000);
                    roseThrust(f, lady, near);
                }
            }
            // тернові пагони з-під ніг тих, хто тримається далеко
            if (now >= f.thornAt) {
                f.thornAt = now + (long) (roseCfg("thorn-seconds", 4) * 1000);
                int n = 0;
                boolean anyFar = false;
                for (Player p : in) {
                    if (f.inside.contains(p.getUniqueId()) && p.getLocation().distanceSquared(lady.getLocation()) >= 7 * 7) {
                        anyFar = true;
                    }
                }
                if (anyFar) {
                    animate(lady, "cast");
                    roseSay(f, "cast");
                }
                for (Player p : in) {
                    if (n >= 2 || !f.inside.contains(p.getUniqueId()) || p.getLocation().distanceSquared(lady.getLocation()) < 7 * 7) {
                        continue;
                    }
                    n++;
                    roseThorn(lady, p.getLocation());
                }
            }
            if (f.phase2) {
                roseDash(f, lady, near, now);
                // терновий полон: раз за фазу
                if (!f.prisonDone && now - f.phase2At > 4000 && near != null) {
                    f.prisonDone = true;
                    f.prisoner = near.getUniqueId();
                    f.prisonAt = near.getLocation();
                    f.prisonUntil = now + (long) (roseCfg("prison-seconds", 2.5) * 1000);
                    animate(lady, "cast");
                    roseSay(f, "prison");
                    w.playSound(f.prisonAt, Sound.BLOCK_VINE_STEP, 1.5f, 0.5f);
                    near.sendActionBar(pl.text("&cТерновий полон! &7Пагони тримають тебе."));
                }
            }
            // утримання в полоні
            if (f.prisoner != null) {
                Player pr = Bukkit.getPlayer(f.prisoner);
                if (pr == null || now >= f.prisonUntil) {
                    f.prisoner = null;
                } else {
                    Location hold = f.prisonAt.clone();
                    hold.setYaw(pr.getLocation().getYaw());
                    hold.setPitch(pr.getLocation().getPitch());
                    if (pr.getLocation().distanceSquared(hold) > 0.04) {
                        pr.teleport(hold);
                    }
                    for (int a = 0; a < 8; a++) {
                        double ang = Math.PI * 2 * a / 8 + rTick * 0.3;
                        w.spawnParticle(Particle.DUST, hold.clone().add(Math.cos(ang) * 0.6, 0.2 + (a % 4) * 0.45, Math.sin(ang) * 0.6), 1, 0, 0, 0, 0, roseDust(40, 90, 30, 1.2f));
                    }
                }
            }
            // червона стежка: світиться й ранить, поки не вицвіте
            f.trail.removeIf(t -> t[2] < now);
            for (double[] t : f.trail) {
                if (rTick % 2 == 0) {
                    w.spawnParticle(Particle.DUST, new Location(w, t[0], t[3] + 0.1, t[1]), 1, 0.25, 0, 0.25, 0, roseDust(200, 20, 40, 1.5f));
                }
            }
            if (!f.trail.isEmpty()) {
                for (Player p : in) {
                    Location pl0 = p.getLocation();
                    for (double[] t : f.trail) {
                        double dx = pl0.getX() - t[0], dz = pl0.getZ() - t[1];
                        if (dx * dx + dz * dz < 0.8 && Math.abs(pl0.getY() - t[3]) < 1.5) {
                            if (now >= f.trailHurt.getOrDefault(p.getUniqueId(), 0L)) {
                                f.trailHurt.put(p.getUniqueId(), now + 1000);
                                p.damage(roseCfg("trail-damage", 2), lady);
                                p.sendActionBar(pl.text("&cЧервона стежка пече ноги."));
                            }
                            break;
                        }
                    }
                }
            }
            if (second && lady.getFireTicks() > 0) {
                lady.setFireTicks(0);
            }
        }
    }

    /** Фрази-відсилки: власні рядки, кожен ключ можна перевизначити в creatures.rose.lines.<ключ>. */
    private static final Map<String, List<String>> ROSE_LINES = Map.of(
            "spawn", List.of("Ще хтось забрів у мій сон? Тут кожен гість стає казкою.", "Хто знову прийшов до мого куща?"),
            "spin", List.of("Червоний - мій колір. Скоро він стане й твоїм.", "Танцюй зі мною, поки троянди не зів'януть."),
            "thrust", List.of("Перша завжди приходить з мечем.", "Я вже раз прорубала собі дорогу. Прорубаю й крізь тебе."),
            "slam", List.of("Ліс пам'ятає кожен мій крок.", "Земля тут червона не від троянд."),
            "cast", List.of("Троянди, тримайте їх. Як колись тримали мене.", "Не стій так далеко. Ліс однаково дотягнеться."),
            "phase2", List.of("Тоді я знову прорубаю собі стежку.", "Червона стежка ще не скінчилася."),
            "dash", List.of("Біжи! Усі тікали від мене.", "Від червоної стежки не сховаєшся."),
            "prison", List.of("Тепер ти знаєш, як це - бути замкненою в лісі.", "Ліс не відпускає. Мене не відпустив."),
            "death", List.of("Стежка... нарешті... закінчилася.", "Хто ж буде наступним у цьому сні?.."));

    private String roseName() {
        return pl.getConfig().getString("creatures.rose.name", "&#ff4a5eДівча Трояндового Куща");
    }

    private String roseLine(String key) {
        List<String> l = pl.getConfig().getStringList("creatures.rose.lines." + key);
        if (l.isEmpty()) {
            l = ROSE_LINES.getOrDefault(key, List.of("..."));
        }
        return l.get(ThreadLocalRandom.current().nextInt(l.size()));
    }

    /** Фраза в чат усім в арені; не частіше, ніж раз на кілька секунд. */
    private void roseSay(RoseFight f, String key) {
        long now = System.currentTimeMillis();
        if (now < f.sayAt && !key.equals("phase2") && !key.equals("prison")) {
            return;
        }
        f.sayAt = now + (long) (roseCfg("say-seconds", 9) * 1000);
        String msg = roseName() + ": &f«" + roseLine(key) + "»";
        for (Player p : roseFighters(f, roseCfg("arena-radius", 15) + 6)) {
            p.sendMessage(pl.text(msg));
        }
    }

    /** Трояндовий вихор: оберт з мечем у витягнутій руці, ранить усіх довкола. */
    private void roseSpin(RoseFight f, org.bukkit.entity.Mob lady, double r) {
        animate(lady, "spin");
        roseSay(f, "spin");
        World w = lady.getWorld();
        w.playSound(lady.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, 1.0f, 1.3f);
        for (int i = 0; i < 4; i++) {
            final int k = i;
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (!lady.isValid()) {
                    return;
                }
                Location lc = lady.getLocation();
                for (int a = 0; a < 10; a++) {
                    double ang = Math.PI * 2 * a / 10 + k * 0.6;
                    w.spawnParticle(Particle.SWEEP_ATTACK, lc.clone().add(Math.cos(ang) * 2.8, 1.1, Math.sin(ang) * 2.8), 1);
                    w.spawnParticle(Particle.DUST, lc.clone().add(Math.cos(ang) * 3.4, 1.0, Math.sin(ang) * 3.4), 2, 0.1, 0.1, 0.1, 0, roseDust(220, 30, 50, 1.4f));
                }
                w.playSound(lc, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.8f + k * 0.15f);
            }, 6L + i * 3L);
        }
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!lady.isValid()) {
                return;
            }
            Location lc = lady.getLocation();
            for (Player p : roseFighters(f, roseCfg("arena-radius", 15) + 2)) {
                if (p.getLocation().distanceSquared(lc) <= r * r) {
                    p.damage(roseCfg("sweep-damage", 9), lady);
                    p.setVelocity(p.getLocation().toVector().subtract(lc.toVector()).setY(0).normalize().multiply(0.9).setY(0.35));
                }
            }
        }, 10L);
    }

    /** Корінь: удар мечем у землю, кільце тернів підкидає всіх поруч. */
    private void roseSlam(RoseFight f, org.bukkit.entity.Mob lady) {
        animate(lady, "slam");
        roseSay(f, "slam");
        World w = lady.getWorld();
        w.playSound(lady.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 0.6f, 1.4f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!lady.isValid()) {
                return;
            }
            Location lc = lady.getLocation();
            w.playSound(lc, Sound.BLOCK_ROOTED_DIRT_BREAK, 1.5f, 0.5f);
            w.playSound(lc, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.6f);
            double r = roseCfg("slam-radius", 4.5);
            for (int ring = 1; ring <= 3; ring++) {
                final double rr = r * ring / 3.0;
                Bukkit.getScheduler().runTaskLater(pl, () -> {
                    for (int a = 0; a < 24; a++) {
                        double ang = Math.PI * 2 * a / 24;
                        Location sp = lc.clone().add(Math.cos(ang) * rr, 0, Math.sin(ang) * rr);
                        for (int k = 0; k < 3; k++) {
                            w.spawnParticle(Particle.DUST, sp.clone().add(0, 0.2 + k * 0.35, 0), 1, 0.05, 0.05, 0.05, 0, roseDust(40, 90, 30, 1.4f));
                        }
                        if (a % 4 == 0) {
                            w.spawnParticle(Particle.DUST, sp.clone().add(0, 1.2, 0), 2, 0.1, 0.1, 0.1, 0, roseDust(220, 30, 50, 1.5f));
                        }
                    }
                }, ring * 2L);
            }
            for (Player p : roseFighters(f, roseCfg("arena-radius", 15) + 2)) {
                if (p.getLocation().distanceSquared(lc) <= r * r) {
                    p.damage(roseCfg("slam-damage", 7), lady);
                    p.setVelocity(new Vector(0, 0.75, 0).add(p.getLocation().toVector().subtract(lc.toVector()).setY(0).normalize().multiply(0.4)));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, false, true));
                }
            }
        }, 12L);
    }

    /** Випад: замах назад і довгий укол уперед; ранить усіх на лінії удару. */
    private void roseThrust(RoseFight f, org.bukkit.entity.Mob lady, Player target) {
        animate(lady, "thrust");
        roseSay(f, "thrust");
        World w = lady.getWorld();
        Location tl = target.getLocation();
        lady.lookAt(tl);
        w.playSound(lady.getLocation(), Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 1.0f, 0.6f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!lady.isValid()) {
                return;
            }
            Location from = lady.getLocation();
            Vector dir = tl.toVector().subtract(from.toVector()).setY(0);
            if (dir.lengthSquared() < 0.01) {
                return;
            }
            dir.normalize();
            lady.setVelocity(dir.clone().multiply(1.1).setY(0.1));
            w.playSound(from, Sound.ITEM_TRIDENT_THROW, 1.2f, 0.7f);
            double len = roseCfg("thrust-length", 6);
            for (double t = 0.5; t <= len; t += 0.4) {
                w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)).add(0, 1.2, 0), 1, 0.03, 0.03, 0.03, 0,
                        t > len - 1 ? roseDust(255, 255, 255, 1.0f) : roseDust(220, 30, 50, 1.2f));
            }
            for (Player p : roseFighters(f, roseCfg("arena-radius", 15) + 2)) {
                Vector rel = p.getLocation().toVector().subtract(from.toVector()).setY(0);
                double along = rel.dot(dir);
                double side = rel.clone().subtract(dir.clone().multiply(along)).length();
                if (along > 0 && along <= len && side <= 1.3) {
                    p.damage(roseCfg("thrust-damage", 10), lady);
                    p.setVelocity(dir.clone().multiply(0.7).setY(0.25));
                }
            }
        }, 8L);
    }

    /** Секунду під ногами тремтить земля, потім б'ють пагони. */
    private void roseThorn(org.bukkit.entity.Mob lady, Location at) {
        Location spot = at.clone();
        World w = spot.getWorld();
        for (int i = 0; i < 4; i++) {
            Bukkit.getScheduler().runTaskLater(pl, () -> w.spawnParticle(Particle.DUST, spot.clone().add(0, 0.1, 0), 18, 0.6, 0.05, 0.6, 0,
                    roseDust(60, 110, 40, 1.3f)), i * 5L);
        }
        w.playSound(spot, Sound.BLOCK_ROOTED_DIRT_BREAK, 1.0f, 0.6f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!lady.isValid()) {
                return;
            }
            for (int k = 0; k < 6; k++) {
                w.spawnParticle(Particle.DUST, spot.clone().add(0, 0.3 + k * 0.35, 0), 6, 0.35, 0.1, 0.35, 0, roseDust(40, 90, 30, 1.5f));
            }
            w.spawnParticle(Particle.DUST, spot.clone().add(0, 2.2, 0), 8, 0.3, 0.2, 0.3, 0, roseDust(220, 30, 50, 1.5f));
            w.playSound(spot, Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1.2f, 0.5f);
            for (Player p : w.getPlayers()) {
                if (fair(p) && p.getLocation().distanceSquared(spot) <= 1.4 * 1.4) {
                    p.damage(roseCfg("thorn-damage", 5), lady);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 2, false, true));
                }
            }
        }, 20L);
    }

    /** Ривок крізь арену: за Леді лишається смуга пелюсток. */
    private void roseDash(RoseFight f, org.bukkit.entity.Mob lady, Player target, long now) {
        if (target == null || now < f.dashAt) {
            return;
        }
        f.dashAt = now + (long) (roseCfg("dash-seconds", 5) * 1000);
        Location from = lady.getLocation();
        Vector dir = target.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (dir.lengthSquared() < 4) {
            return;
        }
        double len = Math.min(dir.length() + 2, 10);
        dir.normalize();
        animate(lady, "dash");
        if (ThreadLocalRandom.current().nextInt(3) == 0) {
            roseSay(f, "dash");
        }
        lady.getWorld().playSound(from, Sound.ENTITY_BREEZE_JUMP, 1.0f, 0.7f);
        long until = now + (long) (roseCfg("trail-seconds", 6) * 1000);
        for (double t = 0; t < len; t += 0.8) {
            Location p = from.clone().add(dir.clone().multiply(t));
            if (p.distanceSquared(f.c) > roseCfg("arena-radius", 15) * roseCfg("arena-radius", 15)) {
                break;
            }
            f.trail.add(new double[]{p.getX(), p.getZ(), until, from.getY()});
        }
        lady.setVelocity(dir.clone().multiply(Math.min(2.2, 0.35 * len)).setY(0.25));
    }

    /** Кущ в'яне; якщо Леді переможено - вона розсипається пелюстками. */
    private void roseWither(RoseFight f, boolean defeated) {
        Entity bush = f.bush == null ? null : Bukkit.getEntity(f.bush);
        World w = f.c.getWorld();
        if (bush != null && bush.isValid()) {
            animate(bush, "wither");
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                live.remove(bush.getUniqueId());
                bush.remove();
            }, 24L);
        }
        w.spawnParticle(Particle.DUST, f.c.clone().add(0, 1, 0), 60, 1.2, 0.8, 1.2, 0, roseDust(120, 40, 50, 1.4f));
        w.playSound(f.c, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.2f, 0.5f);
        if (defeated) {
            for (Player p : roseFighters(f, roseCfg("arena-radius", 15) + 20)) {
                p.sendMessage(pl.text(roseName() + ": &f«" + roseLine("death") + "» &7Вона розсипається пелюстками, кущ в'яне."));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRoseDeath(EntityDeathEvent e) {
        UUID u = e.getEntity().getUniqueId();
        RoseFight f = roseFights.remove(u);
        if (f != null) {
            animate(e.getEntity(), "vanish");
            Location l = e.getEntity().getLocation();
            l.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 1, 0), 150, 0.8, 1.2, 0.8, 0, roseDust(220, 30, 50, 1.8f));
            roseWither(f, true);
            // меч Леді лишає QuestGlyphs (magic.lady-sword.drop-chance)
            return;
        }
        // зрубали кущ: Леді більше не лікується
        for (RoseFight rf : roseFights.values()) {
            if (u.equals(rf.bush)) {
                rf.bush = null;
                Location l = e.getEntity().getLocation();
                l.getWorld().playSound(l, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.2f, 0.5f);
                for (Player p : roseFighters(rf, roseCfg("arena-radius", 15) + 6)) {
                    p.sendMessage(pl.text("&7Кущ зрубано. &#ff4a5eДівча &7більше не черпає з нього сили."));
                }
                e.getDrops().clear();
            }
        }
    }

    /** Кущ і Леді не ранять одне одного і не зачіпають кущ замахом. */
    @EventHandler(ignoreCancelled = true)
    public void onRoseFriendly(EntityDamageByEntityEvent e) {
        if (roseFights.containsKey(e.getDamager().getUniqueId())) {
            for (RoseFight f : roseFights.values()) {
                if (e.getEntity().getUniqueId().equals(f.bush)) {
                    e.setCancelled(true);
                }
            }
        }
    }

    // ---------------- 0.26: Грозовий Блукач ----------------
    private final Map<UUID, Integer> stormUnder = new HashMap<>();
    private final Map<UUID, Long> stormBoltAt = new HashMap<>();
    private final Map<UUID, Integer> stormChainHits = new HashMap<>();
    private final Map<UUID, Long> stormFreed = new HashMap<>();
    private long sTick;

    private static boolean metalArmor(Player p) {
        for (ItemStack a : p.getInventory().getArmorContents()) {
            if (a != null && (a.getType().name().startsWith("IRON_") || a.getType().name().startsWith("COPPER_")
                    || a.getType() == Material.CHAINMAIL_HELMET || a.getType() == Material.CHAINMAIL_CHESTPLATE
                    || a.getType() == Material.CHAINMAIL_LEGGINGS || a.getType() == Material.CHAINMAIL_BOOTS)) {
                return true;
            }
        }
        return false;
    }

    /** Гравець під відкритим небом (над головою немає блоку). */
    private static boolean underSky(Player p) {
        Block head = p.getEyeLocation().getBlock();
        return p.getWorld().getHighestBlockYAt(head.getX(), head.getZ()) <= head.getY();
    }

    private Location nearestRod(Location at, int r) {
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (int x = -r; x <= r; x++) {
            for (int y = -4; y <= 6; y++) {
                for (int z = -r; z <= r; z++) {
                    Block b = at.getWorld().getBlockAt(at.getBlockX() + x, at.getBlockY() + y, at.getBlockZ() + z);
                    if (b.getType().name().endsWith("LIGHTNING_ROD")) {
                        double d2 = b.getLocation().distanceSquared(at);
                        if (d2 < bd) {
                            bd = d2;
                            best = b.getLocation().add(0.5, 1, 0.5);
                        }
                    }
                }
            }
        }
        return best;
    }

    private void tickStorm() {
        sTick++;
        long now = System.currentTimeMillis();
        boolean second = sTick % 4 == 0;
        double radius = pl.getConfig().getDouble("creatures.storm.radius", 3.5);
        for (UUID u : live) {
            Entity en = Bukkit.getEntity(u);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid() || !isDef(mob, d -> d.storm)) {
                continue;
            }
            Location c = mob.getLocation();
            World w = c.getWorld();
            Long freedAt = stormFreed.get(u);
            if (freedAt != null) {
                if (sTick % 4 == 0) {
                    w.spawnParticle(Particle.END_ROD, c.clone().add(0, 2.2, 0), 2, 0.3, 0.3, 0.3, 0.01);
                }
                if (now - freedAt >= pl.getConfig().getLong("creatures.storm.thank-seconds", 20) * 1000) {
                    stormThank(mob);
                }
                continue;
            }
            boolean thunder = w.isThundering();
            // дощ з-під плаща-хмари
            for (int i = 0; i < 6; i++) {
                double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
                double r = ThreadLocalRandom.current().nextDouble(radius);
                w.spawnParticle(Particle.FALLING_WATER, c.clone().add(Math.cos(a) * r, 3.0, Math.sin(a) * r), 1, 0, 0, 0, 0);
            }
            if (sTick % 3 == 0) {
                w.spawnParticle(Particle.ELECTRIC_SPARK, c.clone().add(0, 2.4, 0), 4, 0.4, 0.3, 0.4, 0.05);
            }
            if (sTick % 16 == 0) {
                w.playSound(c, Sound.WEATHER_RAIN, 0.6f, 0.8f);
            }
            // струм під дощем: що довше стоїш, то сильніше
            if (second) {
                for (Player p : w.getPlayers()) {
                    if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                        continue;
                    }
                    Location pl0 = p.getLocation();
                    double dx = pl0.getX() - c.getX(), dz = pl0.getZ() - c.getZ(), dy = pl0.getY() - c.getY();
                    boolean under = dx * dx + dz * dz <= radius * radius && dy > -2 && dy < 3 && underSky(p);
                    if (!under) {
                        stormUnder.remove(p.getUniqueId());
                        continue;
                    }
                    int secs = stormUnder.merge(p.getUniqueId(), 1, Integer::sum);
                    double dmg = Math.min(pl.getConfig().getDouble("creatures.storm.shock-max", 6),
                            pl.getConfig().getDouble("creatures.storm.shock", 1) + 0.5 * (secs - 1));
                    if (p.isInWater() || metalArmor(p)) {
                        dmg *= 2;
                    }
                    if (!thunder) {
                        dmg *= 0.5;
                    }
                    p.damage(dmg, mob);
                    w.spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1, 0), 10, 0.3, 0.6, 0.3, 0.1);
                    p.sendActionBar(pl.text("&eСтрум під грозою Блукача! &7Вийди з-під дощу або сховайся під дах."));
                    mob.getPersistentDataContainer().set(keyProvoked, PersistentDataType.BYTE, (byte) 1);
                    if (!(mob.getTarget() instanceof Player)) {
                        mob.setTarget(p);
                    }
                }
            }
            // блискавка з попередженням
            long every = pl.getConfig().getLong("creatures.storm.bolt-seconds", 8) * 1000 * (thunder ? 1 : 2);
            if (mob.getTarget() instanceof Player t && t.getWorld() == w && t.getLocation().distanceSquared(c) < 14 * 14
                    && now >= stormBoltAt.getOrDefault(u, now + 3000)) {
                stormBoltAt.put(u, now + every);
                stormBolt(mob, t.getLocation());
            } else {
                stormBoltAt.putIfAbsent(u, now + 3000);
            }
            if (!thunder && sTick % 40 == 0) {
                mob.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 220, 0, false, false));
            }
        }
        stormUnder.keySet().removeIf(k -> Bukkit.getPlayer(k) == null);
        stormBoltAt.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        stormChainHits.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        stormFreed.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
    }

    private void stormBolt(org.bukkit.entity.Mob mob, Location target) {
        Location spot = target.clone();
        World w = spot.getWorld();
        animate(mob, "attack");
        // секунду іскри на землі: можна відскочити
        for (int i = 0; i < 4; i++) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                w.spawnParticle(Particle.ELECTRIC_SPARK, spot.clone().add(0, 0.1, 0), 25, 0.6, 0.05, 0.6, 0.02);
                w.spawnParticle(Particle.DUST, spot.clone().add(0, 0.1, 0), 8, 0.5, 0.05, 0.5, 0,
                        new Particle.DustOptions(org.bukkit.Color.fromRGB(255, 240, 120), 1.2f));
            }, i * 5L);
        }
        w.playSound(spot, Sound.BLOCK_BEACON_POWER_SELECT, 0.6f, 2.0f);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (!mob.isValid()) {
                return;
            }
            // громовідвід поруч перехоплює удар
            Location rod = nearestRod(spot, pl.getConfig().getInt("creatures.storm.rod-radius", 8));
            Location hit = rod != null ? rod : spot;
            w.strikeLightningEffect(hit);
            if (rod != null) {
                return;
            }
            double dmg = pl.getConfig().getDouble("creatures.storm.bolt-damage", 6);
            for (Player p : w.getPlayers()) {
                if (p.getLocation().distanceSquared(hit) <= 1.6 * 1.6 && p.getGameMode() != org.bukkit.GameMode.CREATIVE
                        && p.getGameMode() != org.bukkit.GameMode.SPECTATOR) {
                    p.damage(metalArmor(p) || p.isInWater() ? dmg * 2 : dmg, mob);
                    p.setFireTicks(Math.max(p.getFireTicks(), 40));
                }
            }
        }, 20L);
    }

    /** Удари зблизька рвуть ланцюги; після N гроза відпускає Блукача. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onStormChain(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Mob mob) || !isDef(mob, d -> d.storm) || !(e.getDamager() instanceof Player p)
                || stormFreed.containsKey(mob.getUniqueId())) {
            return;
        }
        if (p.getLocation().distanceSquared(mob.getLocation()) > 2.8 * 2.8) {
            return;
        }
        int need = pl.getConfig().getInt("creatures.storm.chain-hits", 6);
        int h = stormChainHits.merge(mob.getUniqueId(), 1, Integer::sum);
        Location l = mob.getLocation().add(0, 2.2, 0);
        l.getWorld().playSound(l, Sound.BLOCK_CHAIN_BREAK, 1.0f, 0.8f);
        l.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, l, 12, 0.4, 0.4, 0.4, 0.1);
        if (h < need) {
            p.sendActionBar(pl.text("&eЛанцюг тріщить: &f" + h + "/" + need));
            return;
        }
        stormFreed.put(mob.getUniqueId(), System.currentTimeMillis());
        stormChainHits.remove(mob.getUniqueId());
        mob.getPersistentDataContainer().remove(keyProvoked);
        mob.setTarget(null);
        mob.removePotionEffect(PotionEffectType.WEAKNESS);
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 20 * 60, 2, false, false));
        animate(mob, "freed");
        l.getWorld().playSound(l, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 0.8f, 1.6f);
        l.getWorld().spawnParticle(Particle.CLOUD, l.clone().add(0, 0.6, 0), 60, 0.8, 0.5, 0.8, 0.03);
        for (Player near : l.getWorld().getPlayers()) {
            if (near.getLocation().distanceSquared(l) < 24 * 24) {
                near.sendMessage(pl.text("&7Ланцюги падають, хмара розвіюється. Старий випростується й мовчки дивиться на вас... "
                        + "&8(не добивай його " + pl.getConfig().getLong("creatures.storm.thank-seconds", 20) + " с)"));
            }
        }
    }

    /** Звільненого не добили: дякує, лишає дар і йде. */
    private void stormThank(org.bukkit.entity.Mob mob) {
        stormFreed.remove(mob.getUniqueId());
        Location l = mob.getLocation();
        Player best = null;
        double bd = 24 * 24;
        for (Player p : l.getWorld().getPlayers()) {
            double d2 = p.getLocation().distanceSquared(l);
            if (d2 < bd) {
                bd = d2;
                best = p;
            }
        }
        if (best != null) {
            for (Player p : l.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(l) < 24 * 24) {
                    p.sendMessage(pl.text("&#ffe680Грозовий Блукач: &f«Сто років я не бачив сонця... Дякую. Візьми, тобі знадобиться.»"));
                }
            }
            String cmd = pl.getConfig().getString("creatures.storm.gift-command", "glyphs give {player} amethyst 60");
            if (cmd != null && !cmd.isBlank()) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", best.getName()));
            }
        }
        l.getWorld().spawnParticle(Particle.END_ROD, l.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.05);
        l.getWorld().playSound(l, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, 0.8f);
        live.remove(mob.getUniqueId());
        mob.remove();
    }

    /** Звільнений нікого не чіпає. */
    @EventHandler(ignoreCancelled = true)
    public void onStormTarget(EntityTargetLivingEntityEvent e) {
        if (stormFreed.containsKey(e.getEntity().getUniqueId())) {
            e.setCancelled(true);
        }
    }

    private void whirlFall(org.bukkit.entity.Mob mob) {
        long secs = pl.getConfig().getLong("creatures.whirl.down-seconds", 5);
        whirlDown.put(mob.getUniqueId(), System.currentTimeMillis() + secs * 1000);
        mob.setAI(false);
        mob.setTarget(null);
        stopAnimation(mob, "idle");
        animate(mob, "fall");
        Location l = mob.getLocation().add(0, 1, 0);
        l.getWorld().spawnParticle(Particle.CLOUD, l, 50, 0.8, 1.0, 0.8, 0.05);
        l.getWorld().playSound(l, Sound.ENTITY_BREEZE_DEATH, 1.0f, 0.8f);
        // що крутилося в повітрі, падає
        List<ItemStack> loot = whirlLoot.remove(mob.getUniqueId());
        if (loot != null) {
            for (ItemStack it : loot) {
                l.getWorld().dropItemNaturally(l, it);
            }
        }
    }

    /** Меч проходить крізь пил; шкодить лише кинуте. Після кількох влучань вихор спадає. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onWhirlHit(org.bukkit.event.entity.EntityDamageEvent e) {
        if (!(e.getEntity() instanceof org.bukkit.entity.Mob mob) || !isDef(mob, d -> d.whirl)) {
            return;
        }
        UUID u = mob.getUniqueId();
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL
                || e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.SUFFOCATION) {
            e.setCancelled(true);
            return;
        }
        if (whirlFallen(u)) {
            e.setDamage(e.getDamage() * 1.5);
            return;
        }
        if (e instanceof EntityDamageByEntityEvent be && be.getDamager() instanceof Projectile) {
            return;
        }
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.CUSTOM) {
            return;
        }
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK
                || e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK
                || e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.MAGIC
                || e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_EXPLOSION) {
            e.setCancelled(true);
            Location l = mob.getLocation().add(0, 1.2, 0);
            l.getWorld().spawnParticle(Particle.DUST_PLUME, l, 10, 0.4, 0.6, 0.4, 0.02);
            if (e instanceof EntityDamageByEntityEvent be && be.getDamager() instanceof Player p) {
                p.sendActionBar(pl.text("&eМеч проходить крізь пил. Кинь у нього щось!"));
            }
        }
    }

    /**
     * Влучання кинутим. Стріла часто влучає не в самого моба, а в хітбокс моделі BetterModel,
     * тож шукаємо вихор поруч із місцем влучання.
     */
    @EventHandler(ignoreCancelled = true)
    public void onWhirlProjectile(org.bukkit.event.entity.ProjectileHitEvent e) {
        Location at = e.getHitEntity() != null ? e.getHitEntity().getLocation() : e.getEntity().getLocation();
        org.bukkit.entity.Mob whirl = null;
        if (e.getHitEntity() instanceof org.bukkit.entity.Mob m0 && isDef(m0, d -> d.whirl)) {
            whirl = m0;
        } else {
            for (Entity near : at.getWorld().getNearbyEntities(at, 1.8, 3.0, 1.8)) {
                if (near instanceof org.bukkit.entity.Mob m1 && isDef(m1, d -> d.whirl)) {
                    whirl = m1;
                    break;
                }
            }
        }
        if (whirl == null || whirlFallen(whirl.getUniqueId())) {
            return;
        }
        org.bukkit.entity.Mob mob = whirl;
        UUID u = mob.getUniqueId();
        int h = whirlHits.merge(u, 1, Integer::sum);
        int need = pl.getConfig().getInt("creatures.whirl.hits-to-fall", 3);
        Location l = mob.getLocation().add(0, 1.2, 0);
        l.getWorld().spawnParticle(Particle.CLOUD, l, 20, 0.4, 0.6, 0.4, 0.04);
        l.getWorld().playSound(l, Sound.ENTITY_BREEZE_HURT, 1.0f, 0.7f);
        if (e.getEntity().getShooter() instanceof Player p && h < need) {
            p.sendActionBar(pl.text("&eВлучив у вихор: &f" + h + "/" + need));
        }
        if (e.getEntity() instanceof org.bukkit.entity.Snowball || e.getEntity() instanceof org.bukkit.entity.Egg) {
            Bukkit.getScheduler().runTask(pl, () -> {
                if (mob.isValid()) {
                    mob.damage(2.0);
                }
            });
        }
        if (h >= need) {
            Bukkit.getScheduler().runTask(pl, () -> {
                if (mob.isValid() && !whirlFallen(u)) {
                    whirlFall(mob);
                    if (e.getEntity().getShooter() instanceof Player p) {
                        p.sendActionBar(pl.text("&eВихор стих! Бий чортика, поки він на землі."));
                    }
                }
            });
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onWhirlDeath(EntityDeathEvent e) {
        UUID u = e.getEntity().getUniqueId();
        whirlDown.remove(u);
        whirlHits.remove(u);
        List<ItemStack> loot = whirlLoot.remove(u);
        if (loot != null) {
            e.getDrops().addAll(loot);
        }
    }

    // ======================= 0.25: водяні атаки =======================

    /** Згусток води летить у ціль: шкода, відкидання, сповільнення, гасить вогонь. Стіни його зупиняють. */
    private void spit(org.bukkit.entity.Mob mob, Player target, double dmg) {
        Location from = mob.getEyeLocation();
        from.getWorld().playSound(from, Sound.ENTITY_LLAMA_SPIT, 1.0f, 0.6f);
        from.getWorld().playSound(from, Sound.ENTITY_GENERIC_SPLASH, 0.8f, 1.2f);
        final Location pos = from.clone();
        final org.bukkit.util.Vector dir = target.getEyeLocation().toVector().subtract(from.toVector()).normalize().multiply(0.9);
        final int[] life = {24};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (life[0]-- <= 0 || !target.isOnline() || pos.getWorld() != target.getWorld()) {
                task.cancel();
                return;
            }
            pos.add(dir);
            World w = pos.getWorld();
            w.spawnParticle(Particle.SPLASH, pos, 10, 0.12, 0.12, 0.12, 0.0);
            w.spawnParticle(Particle.BUBBLE, pos, 3, 0.08, 0.08, 0.08, 0.0);
            w.spawnParticle(Particle.FALLING_WATER, pos, 2, 0.1, 0.1, 0.1, 0.0);
            if (pos.getBlock().getType().isSolid()) {
                w.spawnParticle(Particle.SPLASH, pos, 40, 0.4, 0.4, 0.4, 0.1);
                task.cancel();
                return;
            }
            if (pos.distanceSquared(target.getLocation().add(0, 1, 0)) < 1.3 * 1.3) {
                target.damage(dmg, mob);
                target.setFireTicks(0);
                target.setVelocity(dir.clone().normalize().multiply(0.7).setY(0.25));
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1));
                w.spawnParticle(Particle.SPLASH, pos, 60, 0.5, 0.5, 0.5, 0.2);
                w.playSound(pos, Sound.ENTITY_PLAYER_SPLASH, 1.0f, 1.0f);
                task.cancel();
            }
        }, 1L, 1L);
    }

    /** Кільце води розходиться від істоти на 6 блоків і відкидає всіх гравців, яких зачепило. */
    private void wave(org.bukkit.entity.Mob mob, double dmg) {
        Location c = mob.getLocation();
        c.getWorld().playSound(c, Sound.ENTITY_PLAYER_SPLASH_HIGH_SPEED, 1.2f, 0.7f);
        Set<UUID> hit = new HashSet<>();
        final double[] r = {0.8};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (r[0] > 6.0 || !mob.isValid()) {
                task.cancel();
                return;
            }
            World w = c.getWorld();
            int steps = (int) (r[0] * 10);
            for (int i = 0; i < steps; i++) {
                double a = Math.PI * 2 * i / steps;
                Location l = c.clone().add(Math.cos(a) * r[0], 0.3, Math.sin(a) * r[0]);
                w.spawnParticle(Particle.SPLASH, l, 3, 0.1, 0.2, 0.1, 0.0);
                if (i % 3 == 0) {
                    w.spawnParticle(Particle.BUBBLE_POP, l, 1, 0.1, 0.1, 0.1, 0.0);
                }
            }
            for (Player p : w.getPlayers()) {
                double dd = p.getLocation().distance(c);
                if (Math.abs(dd - r[0]) < 0.9 && Math.abs(p.getLocation().getY() - c.getY()) < 2.5 && hit.add(p.getUniqueId())) {
                    org.bukkit.util.Vector away = p.getLocation().toVector().subtract(c.toVector()).setY(0);
                    if (away.lengthSquared() < 0.01) {
                        away = new org.bukkit.util.Vector(1, 0, 0);
                    }
                    p.damage(dmg, mob);
                    p.setFireTicks(0);
                    p.setVelocity(away.normalize().multiply(1.1).setY(0.4));
                }
            }
            r[0] += 0.6;
        }, 0L, 1L);
    }

    // ======================= 0.25: моделі BetterModel =======================

    private Boolean bmOk;
    private java.lang.reflect.Method bmModel;
    private java.lang.reflect.Method bmAdapt;
    private java.lang.reflect.Method bmCreate;
    private java.lang.reflect.Method bmRegistry;

    private boolean bm() {
        if (bmOk != null) {
            return bmOk;
        }
        org.bukkit.plugin.Plugin bp = Bukkit.getPluginManager().getPlugin("BetterModel");
        if (bp == null || !bp.isEnabled()) {
            return false;
        }
        bmOk = false;
        try {
            ClassLoader cl = bp.getClass().getClassLoader();
            Class<?> api = Class.forName("kr.toxicity.model.api.BetterModel", true, cl);
            Class<?> adapter = Class.forName("kr.toxicity.model.api.bukkit.platform.BukkitAdapter", true, cl);
            Class<?> renderer = Class.forName("kr.toxicity.model.api.data.renderer.ModelRenderer", true, cl);
            Class<?> platEnt = Class.forName("kr.toxicity.model.api.platform.PlatformEntity", true, cl);
            bmModel = api.getMethod("modelOrNull", String.class);
            bmRegistry = api.getMethod("registryOrNull", UUID.class);
            bmAdapt = adapter.getMethod("adapt", Entity.class);
            bmCreate = renderer.getMethod("create", platEnt);
            bmOk = true;
            pl.getLogger().info("BetterModel знайдено: вороги можуть мати 3D-моделі.");
        } catch (ReflectiveOperationException ex) {
            pl.getLogger().warning("BetterModel: не вдалося підключитися (" + ex.getMessage() + ")");
        }
        return bmOk;
    }

    /** Накладає модель BetterModel на істоту. Повертає трекер (Object) або null. */
    Object applyModel(LivingEntity le, String model) {
        if (!bm()) {
            return null;
        }
        try {
            Object r = bmModel.invoke(null, model);
            if (r == null) {
                pl.getLogger().warning("BetterModel: моделі «" + model + "» немає (поклади " + model + ".bbmodel у plugins/BetterModel/models і перезапусти).");
                return null;
            }
            return bmCreate.invoke(r, bmAdapt.invoke(null, le));
        } catch (ReflectiveOperationException | RuntimeException ex) {
            pl.getLogger().warning("BetterModel: не вдалося накласти модель " + model + ": " + ex);
            return null;
        }
    }

    /** Чи треба знову накласти модель (BetterModel не відновив її після завантаження чанка). */
    boolean modelMissing(Entity en) {
        if (!bm()) {
            return false;
        }
        try {
            return bmRegistry.invoke(null, en.getUniqueId()) == null;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    /** Програє анімацію (напр. attack) на моделі істоти, якщо вона є. */
    void animate(Entity en, String anim) {
        if (!bm()) {
            return;
        }
        try {
            Object reg = bmRegistry.invoke(null, en.getUniqueId());
            if (reg == null) {
                return;
            }
            for (java.lang.reflect.Method m : reg.getClass().getMethods()) {
                if (m.getName().equals("trackers") && m.getParameterCount() == 0) {
                    Object col = m.invoke(reg);
                    if (col instanceof Iterable<?> it) {
                        for (Object t : it) {
                            t.getClass().getMethod("animate", String.class).invoke(t, anim);
                        }
                    }
                    return;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /** Свої вороги не перетворюються (зомбі в утопленика, хаск у зомбі): інакше губиться шкала боса й модель. */
    @EventHandler(ignoreCancelled = true)
    public void onTransform(org.bukkit.event.entity.EntityTransformEvent e) {
        if (defIdOf(e.getEntity()) != null) {
            e.setCancelled(true);
        }
    }

    /** Бос із вивантаженого чанка знову отримує шкалу здоров'я. */
    @EventHandler
    public void onBossLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            String did = defIdOf(en);
            Def d = did == null ? null : defs.get(did);
            if (d != null && !d.ally && en instanceof LivingEntity) {
                live.add(en.getUniqueId());
            }
            if (d != null && d.boss && !d.ally && en instanceof LivingEntity && !bars.containsKey(en.getUniqueId())) {
                bars.put(en.getUniqueId(), BossBar.bossBar(QuestNPC.colored(d.name), 1.0f, BossBar.Color.RED, BossBar.Overlay.PROGRESS));
            }
        }
    }

    /** Після завантаження чанка повертаємо моделі, якщо BetterModel їх не відновив сам. */
    @EventHandler
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent e) {
        if (!bm()) {
            return;
        }
        for (Entity en : e.getEntities()) {
            if (!(en instanceof LivingEntity le)) {
                continue;
            }
            String did = le.getPersistentDataContainer().get(keyDef, PersistentDataType.STRING);
            Def d = did == null ? null : defs.get(did);
            if (d == null || d.model.isBlank()) {
                continue;
            }
            try {
                if (bmRegistry.invoke(null, le.getUniqueId()) == null) {
                    applyModel(le, d.model);
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onModelAttack(EntityDamageByEntityEvent e) {
        Entity dm = e.getDamager();
        String did = dm.getPersistentDataContainer().get(keyDef, PersistentDataType.STRING);
        Def d = did == null ? null : defs.get(did);
        if (dance != null && dance.owns(dm)) {
            return;     // Претенденти Танцю самі вирішують, яку анімацію удару грати
        }
        if (d != null && !d.model.isBlank()) {
            animate(dm, "attack");
        }
    }

    // ======================= 0.25: природний спавн =======================

    private final Set<UUID> natural = new HashSet<>();
    /** Усі живі вороги плагіна (зі спавнерів, команд, природні): для здібностей і поведінки. */
    private final Set<UUID> live = new HashSet<>();

    private static boolean biomeOk(String biome, String spec) {
        return biomeOk(biome, spec, null);
    }

    private static final Set<Material> MOUNTAIN_TOP = java.util.EnumSet.of(Material.STONE, Material.ANDESITE, Material.DIORITE,
            Material.GRANITE, Material.TUFF, Material.CALCITE, Material.DEEPSLATE, Material.GRAVEL, Material.SNOW_BLOCK,
            Material.POWDER_SNOW, Material.PACKED_ICE, Material.COBBLESTONE, Material.MOSSY_COBBLESTONE, Material.DRIPSTONE_BLOCK);
    private static final Set<Material> OPEN_TOP = java.util.EnumSet.of(Material.GRASS_BLOCK, Material.SAND, Material.RED_SAND,
            Material.COARSE_DIRT, Material.DIRT, Material.TERRACOTTA, Material.RED_TERRACOTTA, Material.ORANGE_TERRACOTTA,
            Material.YELLOW_TERRACOTTA, Material.BROWN_TERRACOTTA, Material.WHITE_TERRACOTTA, Material.LIGHT_GRAY_TERRACOTTA,
            Material.SANDSTONE, Material.RED_SANDSTONE);

    /**
     * Перевірка біому за назвою (працює і з біомами Terralith, Tectonic, Incendium тощо: береться частина ключа після «:»)
     * плюс ознаки місцевості, щоб не залежати від назв біомів плагінів:
     * {@code ~mountain} - висота від 100 або кам'яна поверхня вище 85; {@code ~open} - тепла відкрита рівнина/пустеля;
     * {@code ~shallow} (умова) - вода не глибша за 8 блоків (річки, озера, болота, а не море);
     * {@code ~clear} (умова) - ясний день.
     */
    private static boolean biomeOk(String biome, String spec, Location at) {
        boolean any = false;
        boolean hit = false;
        for (String raw : spec.toLowerCase(Locale.ROOT).split("[,;\\s]+")) {
            if (raw.isBlank()) {
                continue;
            }
            if (raw.startsWith("~")) {
                if (at == null) {
                    continue;
                }
                World w = at.getWorld();
                Block below = at.getBlock().getRelative(0, -1, 0);
                switch (raw) {
                    case "~shallow" -> {
                        int depth = 0;
                        Block b = at.getBlock();
                        while (depth < 12 && (b.getType() == Material.WATER || b.getRelative(0, 1, 0).getType() == Material.WATER)) {
                            depth++;
                            b = b.getRelative(0, -1, 0);
                        }
                        if (depth > 8) {
                            return false;
                        }
                    }
                    case "~clear" -> {
                        long t = w.getTime();
                        if (w.hasStorm() || (t > 12300 && t < 23850)) {
                            return false;
                        }
                    }
                    case "~mountain" -> {
                        any = true;
                        hit |= at.getBlockY() >= 100 || (at.getBlockY() >= 85 && MOUNTAIN_TOP.contains(below.getType()));
                    }
                    case "~open" -> {
                        any = true;
                        double temp = w.getTemperature(at.getBlockX(), at.getBlockY(), at.getBlockZ());
                        hit |= temp >= 0.7 && OPEN_TOP.contains(below.getType()) && at.getBlock().getLightFromSky() >= 15
                                && at.getBlockY() < 110;
                    }
                    default -> {
                    }
                }
                continue;
            }
            if (raw.startsWith("!")) {
                if (biome.contains(raw.substring(1))) {
                    return false;
                }
            } else {
                any = true;
                hit |= raw.equals("*") || biome.contains(raw);
            }
        }
        return !any || hit;
    }

    private void tickNatural() {
        if (!pl.getConfig().getBoolean("creatures.natural-spawn", true)) {
            return;
        }
        natural.removeIf(u -> {
            Entity en = Bukkit.getEntity(u);
            if (en == null || !en.isValid()) {
                return true;
            }
            for (Player p : en.getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(en.getLocation()) < 96 * 96) {
                    return false;
                }
            }
            en.remove();
            return true;
        });
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (Def d : defs.values()) {
            if (d.naturalBiomes.isBlank() || d.ally) {
                continue;
            }
            for (Player p : Bukkit.getOnlinePlayers()) {
                World.Environment env = p.getWorld().getEnvironment();
                if (p.getGameMode() == org.bukkit.GameMode.SPECTATOR || env == World.Environment.THE_END
                        || (env == World.Environment.NETHER && !d.naturalLava)) {
                    continue;
                }
                int near = 0;
                for (UUID u : natural) {
                    Entity en = Bukkit.getEntity(u);
                    if (en != null && en.getWorld() == p.getWorld() && d.id.equals(defIdOf(en))
                            && en.getLocation().distanceSquared(p.getLocation()) < 64 * 64) {
                        near++;
                    }
                }
                if (near >= d.naturalMax || r.nextDouble() * 100.0 >= d.naturalChance) {
                    continue;
                }
                if (d.storm && !p.getWorld().isThundering()) {
                    continue;
                }
                if (d.lost && (env != World.Environment.NORMAL || p.getWorld().getTime() < 13000 || p.getWorld().getTime() > 23000)) {
                    continue;
                }
                boolean maraTired = false;
                if (d.mara) {
                    long tm = p.getWorld().getTime();
                    if (env != World.Environment.NORMAL || tm < 13000 || tm > 23000) {
                        continue;
                    }
                    maraTired = p.getStatistic(org.bukkit.Statistic.TIME_SINCE_REST)
                            >= pl.getConfig().getInt("creatures.mara.sleepless-days", 3) * 24000;
                    if (!maraTired && !biomeOk(p.getLocation().getBlock().getBiome().getKey().getKey(), d.naturalBiomes)) {
                        continue;
                    }
                }
                double ang = r.nextDouble(Math.PI * 2);
                double dist = 20 + r.nextDouble() * 28;
                int x = (int) Math.floor(p.getLocation().getX() + Math.cos(ang) * dist);
                int z = (int) Math.floor(p.getLocation().getZ() + Math.sin(ang) * dist);
                World w = p.getWorld();
                if (!w.isChunkLoaded(x >> 4, z >> 4)) {
                    continue;
                }
                Block top = w.getHighestBlockAt(x, z, org.bukkit.HeightMap.MOTION_BLOCKING);
                Location at;
                boolean anyBiome = false;
                if (d.naturalCave) {
                    at = null;
                    long time = w.getTime();
                    boolean night = time >= 13000 && time <= 23000;
                    int py = p.getLocation().getBlockY();
                    // спершу печера: темна порожнина під землею
                    for (int yy = py + 6; yy >= py - 12 && at == null; yy--) {
                        Block feet = w.getBlockAt(x, yy, z);
                        if (feet.getRelative(0, -1, 0).getType().isSolid() && feet.isPassable() && !feet.isLiquid()
                                && feet.getRelative(0, 1, 0).isPassable() && feet.getRelative(0, 2, 0).isPassable()
                                && feet.getLightFromSky() == 0 && feet.getLightLevel() <= 7) {
                            at = feet.getLocation().add(0.5, 0, 0.5);
                            anyBiome = true;
                        }
                    }
                    // вночі - ще й на поверхні в своїх біомах (гори)
                    if (at == null && night && top.getType().isSolid()) {
                        Block feet = top.getRelative(0, 1, 0);
                        if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable() && feet.getRelative(0, 2, 0).isPassable()) {
                            at = feet.getLocation().add(0.5, 0, 0.5);
                        }
                    }
                    if (at == null) {
                        continue;
                    }
                } else if (d.naturalLava) {
                    at = null;
                    int py = p.getLocation().getBlockY();
                    for (int yy = py + 8; yy >= py - 12 && at == null; yy--) {
                        Block lb = w.getBlockAt(x, yy, z);
                        if (lb.getType() == Material.LAVA && lb.getRelative(0, 1, 0).getType().isAir()) {
                            // ставимо на берег поруч, а якщо берега немає - на саму лаву (вогню він не боїться)
                            at = lb.getRelative(0, 1, 0).getLocation().add(0.5, 0, 0.5);
                            for (org.bukkit.block.BlockFace f : new org.bukkit.block.BlockFace[]{org.bukkit.block.BlockFace.NORTH,
                                    org.bukkit.block.BlockFace.SOUTH, org.bukkit.block.BlockFace.EAST, org.bukkit.block.BlockFace.WEST}) {
                                Block side = lb.getRelative(f);
                                if (side.getType().isSolid() && side.getRelative(0, 1, 0).isPassable() && !side.getRelative(0, 1, 0).isLiquid()
                                        && side.getRelative(0, 2, 0).isPassable()) {
                                    at = side.getRelative(0, 1, 0).getLocation().add(0.5, 0, 0.5);
                                    break;
                                }
                            }
                        }
                    }
                    if (at == null) {
                        continue;
                    }
                } else if (d.naturalWater) {
                    if (top.getType() != Material.WATER || top.getRelative(0, -1, 0).getType() != Material.WATER) {
                        continue;
                    }
                    at = top.getRelative(0, -1, 0).getLocation().add(0.5, 0, 0.5);
                } else {
                    if (!top.getType().isSolid()) {
                        continue;
                    }
                    Block feet = top.getRelative(0, 1, 0);
                    if (!feet.isPassable() || feet.isLiquid() || !feet.getRelative(0, 1, 0).isPassable()) {
                        continue;
                    }
                    at = feet.getLocation().add(0.5, 0, 0.5);
                }
                if (d.mara) {
                    // світло її не пускає; безсонного знайде будь-де
                    if (at.getBlock().getLightFromBlocks() >= pl.getConfig().getInt("creatures.mara.max-light", 10)) {
                        continue;
                    }
                    anyBiome |= maraTired;
                }
                if (!anyBiome && !biomeOk(at.getBlock().getBiome().getKey().getKey(), d.naturalBiomes, at)) {
                    continue;
                }
                LivingEntity le = spawn(d, at, null, null);
                if (le != null) {
                    natural.add(le.getUniqueId());
                    le.setPersistent(false);
                }
            }
        }
    }

    /** Готові вороги, які адмін створює однією командою. */
    Def preset(String id) {
        if (id.equals("valkyrie")) {
            Def d = new Def();
            d.id = id;
            d.name = pl.getConfig().getString("creatures.valkyrie.name", "&#ffe08aВалькірія");
            d.type = "ZOMBIE";
            d.behavior = "aggressive";
            d.boss = true;
            d.health = pl.getConfig().getDouble("creatures.valkyrie.health", 220);
            d.damage = 6;
            d.armor = 12;
            d.speed = 0.27;
            d.xp = 300;
            d.noBurn = true;
            d.valk = true;
            d.model = "valkyrie";
            d.voice = "ambient=entity.allay.ambient_without_item:0.3;hurt=item.armor.equip_iron:0.9;death=block.beacon.deactivate:1.0";
            d.drops.add(Drop.parse("100|4|8||GOLD_INGOT||"));
            d.drops.add(Drop.parse("60|4|10||GLOWSTONE_DUST||"));
            d.drops.add(Drop.parse("25|1|1||DIAMOND||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("lost_one")) {
            Def d = new Def();
            d.id = id;
            d.name = pl.getConfig().getString("creatures.lost.name", "&#bfe8ffЗаблудлий");
            d.type = "ZOMBIE";
            d.behavior = "neutral";
            d.health = pl.getConfig().getDouble("creatures.lost.health", 44);
            d.damage = 4;
            d.armor = 2;
            d.speed = 0.17;
            d.xp = 35;
            d.noBurn = true;
            d.lost = true;
            d.model = "lost_one";
            d.voice = "ambient=entity.villager.ambient:0.4;hurt=entity.player.hurt_freeze:0.7;death=block.powder_snow.break:1.0";
            d.naturalBiomes = "snow,frozen,ice_spikes,grove,jagged_peaks";
            d.naturalChance = 5.0;
            d.naturalMax = 1;
            d.drops.add(Drop.parse("80|2|5||SNOWBALL||"));
            d.drops.add(Drop.parse("30|1|2||PACKED_ICE||"));
            d.drops.add(Drop.parse("10|1|1||LANTERN||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("rose_lady")) {
            Def d = new Def();
            d.id = id;
            d.name = pl.getConfig().getString("creatures.rose.name", "&#ff4a5eДівча Трояндового Куща");
            d.type = "ZOMBIE";
            d.behavior = "aggressive";
            d.boss = true;
            d.health = pl.getConfig().getDouble("creatures.rose.health", 300);
            d.damage = 9;
            d.armor = 8;
            d.speed = 0.26;
            d.xp = 250;
            d.noBurn = true;
            d.rose = true;
            d.model = "lady_rose";
            d.voice = "ambient=entity.allay.ambient_without_item:0.4;hurt=entity.player.hurt_sweet_berry_bush:0.8;death=block.azalea_leaves.break:1.0";
            d.drops.add(Drop.parse("100|2|4||ROSE_BUSH||"));
            d.drops.add(Drop.parse("60|1|2||DIAMOND||"));
            d.drops.add(Drop.parse("100|6|12||GOLD_INGOT||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("rose_bush")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#3a8a3aТрояндовий Кущ";
            d.type = "ZOMBIE";
            d.behavior = "guard";
            d.health = 80;
            d.armor = 6;
            d.speed = 0;
            d.xp = 0;
            d.noBurn = true;
            d.model = "rose_bush";
            return d;
        }
        if (id.equals("storm_wanderer")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#ffe680Грозовий Блукач";
            d.type = "ZOMBIE";
            d.behavior = "neutral";
            d.health = 70;
            d.damage = 5;
            d.armor = 4;
            d.speed = 0.2;
            d.xp = 45;
            d.noBurn = true;
            d.storm = true;
            d.model = "storm_wanderer";
            d.voice = "ambient=entity.witch.ambient:0.6;hurt=entity.villager.hurt:0.5;death=entity.villager.death:0.5";
            d.naturalBiomes = "peak,slope,meadow,windswept,highland,plateau,cliff,summit,ridge,alps,grove,plains,steppe,prairie,~mountain";
            d.naturalChance = 4.0;
            d.naturalMax = 1;
            d.sayAttack = new ArrayList<>(List.of("&e*не стій під моєю грозою...*", "&e*вона не відпускає... нікого*", "&e*грім... завжди грім*"));
            d.sayDeath = new ArrayList<>(List.of("&e*гроза стихає*"));
            d.drops.add(Drop.parse("80|1|3||COPPER_INGOT||"));
            d.drops.add(Drop.parse("40|1|2||IRON_NUGGET||"));
            d.drops.add(Drop.parse("15|1|1||LIGHTNING_ROD||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("mara")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#a8a4c0Мара";
            d.type = "ZOMBIE";
            d.health = 34;
            d.damage = 4;
            d.speed = 0.27;
            d.xp = 30;
            d.noBurn = true;
            d.mara = true;
            d.model = "mara";
            d.voice = "ambient=entity.allay.ambient_without_item:0.45;hurt=entity.vex.hurt:0.6;death=entity.vex.death:0.5";
            d.naturalBiomes = "dark_forest,pale_garden,deep_dark,spooky,haunted,cursed,gloom,shadow";
            d.naturalChance = 4.0;
            d.naturalMax = 1;
            d.sayAttack = new ArrayList<>(List.of("&8&o...чому ти не спиш?..", "&8&o...тихо... тихо...", "&8&o...лежи... не рухайся..."));
            d.sayDeath = new ArrayList<>(List.of("&8&o*зітхання, ніби хтось нарешті заснув*"));
            d.drops.add(Drop.parse("60|1|2||PHANTOM_MEMBRANE||"));
            d.drops.add(Drop.parse("40|1|3||STRING||"));
            d.drops.add(Drop.parse("25|1|1||INK_SAC||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("whirlwind")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#d8c89aВихор";
            d.type = "ZOMBIE";
            d.health = 40;
            d.damage = 3;
            d.speed = 0.3;
            d.xp = 25;
            d.noBurn = true;
            d.whirl = true;
            d.model = "whirlwind";
            d.voice = "ambient=entity.breeze.idle_air:0.6;hurt=entity.breeze.hurt:0.7;death=entity.breeze.death:0.6;laugh=entity.witch.celebrate:1.9";
            d.naturalBiomes = "plains,savanna,desert,badlands,meadow,sunflower,steppe,shrubland,brushland,mesa,prairie,dunes,~open,"
                    + "!snowy,!frozen,!ice,~clear";
            d.naturalChance = 3.0;
            d.naturalMax = 1;
            d.sayAttack = new ArrayList<>(List.of("&e*хі-хі-хі*", "&e*покручу, покручу!*", "&e*ууууу*"));
            d.sayDeath = new ArrayList<>(List.of("&e*вітер стих*"));
            d.drops.add(Drop.parse("100|1|3||FEATHER||"));
            d.drops.add(Drop.parse("50|1|3||STRING||"));
            d.drops.add(Drop.parse("30|1|2||GUNPOWDER||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("stone_troll")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#9aa38cКам'яний Троль";
            d.type = "ZOMBIE";
            d.health = 120;
            d.damage = 12;
            d.armor = 10;
            d.speed = 0.19;
            d.scale = 1.2;
            d.xp = 40;
            d.noBurn = true;
            d.troll = true;
            d.model = "stone_troll";
            d.voice = "ambient=entity.ravager.ambient:0.55;hurt=entity.iron_golem.hurt:0.5;death=entity.iron_golem.death:0.45;step=entity.iron_golem.step:0.6";
            d.abilities = "boulder,smash";
            d.abilityCd = 7;
            d.naturalBiomes = "peak,slope,windswept,stony,grove,meadow,badlands,mountain,cliff,spire,highland,crag,alps,canyon,"
                    + "volcan,summit,ridge,~mountain";
            d.naturalCave = true;
            d.naturalChance = 3.0;
            d.naturalMax = 1;
            d.sayAttack = new ArrayList<>(List.of("&7*ГРРРМ*", "&7*моя гора*", "&7*розчавлю*"));
            d.sayDeath = new ArrayList<>(List.of("&7*кам'яний гуркіт*"));
            d.drops.add(Drop.parse("60|1|3||FLINT||"));
            d.drops.add(Drop.parse("40|1|2||AMETHYST_SHARD||"));
            d.drops.add(Drop.parse("30|1|2||RAW_IRON||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (id.equals("fire_imp")) {
            Def d = new Def();
            d.id = id;
            d.name = "&#ff8a18Жаринка";
            d.type = "ZOMBIE";
            d.baby = true;
            d.health = 14;
            d.damage = 2;
            d.speed = 0.36;
            d.xp = 8;
            d.noBurn = true;
            d.fiery = true;
            d.thief = true;
            d.model = "fire_imp";
            d.voice = "ambient=entity.blaze.ambient:1.9;hurt=entity.blaze.hurt:1.9;death=entity.blaze.death:1.9";
            d.effects = "FIRE_RESISTANCE:0";
            d.abilities = "leap";
            d.abilityCd = 4;
            d.naturalBiomes = "*";
            d.naturalLava = true;
            d.naturalChance = 4.0;
            d.naturalMax = 2;
            d.sayAttack = new ArrayList<>(List.of("&6*хі-хі*", "&6*це тепер моє!*", "&6*блищить - значить моє*"));
            d.sayDeath = new ArrayList<>(List.of("&6*пшшш...*"));
            d.drops.add(Drop.parse("100|1|3||COAL||"));
            d.drops.add(Drop.parse("30|1|2||CHARCOAL||"));
            d.drops.add(Drop.parse("25|1|1||BLAZE_POWDER||"));
            d.drops.removeIf(java.util.Objects::isNull);
            return d;
        }
        if (!id.equals("water_elemental")) {
            return null;
        }
        Def d = new Def();
        d.id = id;
        d.name = "&#3aa0e0Дух Ріки";
        d.type = "DROWNED";
        d.behavior = "neutral";
        d.health = 80;
        d.damage = 7;
        d.armor = 6;
        d.speed = 0.26;
        d.xp = 30;
        d.noBurn = true;
        d.hitEffect = "SLOWNESS:3:1";
        d.abilities = "spit,wave,pull,snare";
        d.abilityCd = 6;
        d.model = "water_elemental";
        d.effects = "DOLPHINS_GRACE:0,WATER_BREATHING:0";
        d.naturalBiomes = "!ocean,!beach,!sea,!shore,!coast,~shallow";
        d.naturalWater = true;
        d.aquatic = true;
        d.naturalChance = 6.0;
        d.naturalMax = 2;
        d.sayAttack = new ArrayList<>(List.of("&3*булькає й закручує воду*", "&3*вода довкола тебе стає важкою*"));
        d.sayDeath = new ArrayList<>(List.of("&3*розпадається на бризки*"));
        d.drops.add(Drop.parse("100|1|3||PRISMARINE_SHARD||"));
        d.drops.add(Drop.parse("45|1|2||PRISMARINE_CRYSTALS||"));
        d.drops.add(Drop.parse("30|1|1||GLOW_INK_SAC||"));
        d.drops.add(Drop.parse("15|1|2||AMETHYST_SHARD||"));
        d.drops.add(Drop.parse("4|1|1||NAUTILUS_SHELL||"));
        d.drops.add(Drop.parse("0.5|1|1||HEART_OF_THE_SEA||"));
        d.drops.removeIf(java.util.Objects::isNull);
        return d;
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

    // ======================= v0.13.0: здібності боса =======================

    private final Map<UUID, Long> abilityReady = new HashMap<>();

    static String abilitiesClean(String raw) {
        List<String> ok = new ArrayList<>();
        for (String a : raw.toLowerCase(Locale.ROOT).split("[,;\\s]+")) {
            if (a.equals("push") || a.equals("pull") || a.equals("smash") || a.equals("teleport") || a.equals("snare")
                || a.equals("leap") || a.equals("heal") || a.equals("shield") || a.equals("bolt")
                || a.equals("spit") || a.equals("wave") || a.equals("boulder")) {
                if (!ok.contains(a)) {
                    ok.add(a);
                }
            }
        }
        return String.join(",", ok);
    }

    private final Map<UUID, Set<Integer>> phaseDone = new HashMap<>();
    private final Map<UUID, String> abilOverride = new HashMap<>();

    private void shield(org.bukkit.entity.Mob mob, int seconds) {
        mob.setInvulnerable(true);
        mob.getWorld().spawnParticle(Particle.ENCHANT, mob.getLocation().add(0, 1.0, 0), 40, 0.6, 0.9, 0.6);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (mob.isValid()) {
                mob.setInvulnerable(false);
            }
        }, Math.max(1, seconds) * 20L);
    }

    private void runPhases(org.bukkit.entity.Mob mob, Def d) {
        if (d.phases.isEmpty()) {
            return;
        }
        AttributeInstance mh = mob.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 20.0 : mh.getValue();
        double pct = mob.getHealth() / max * 100.0;
        UUID id = mob.getUniqueId();
        Set<Integer> done = phaseDone.computeIfAbsent(id, k -> new HashSet<>());
        for (int i = 0; i < d.phases.size(); i++) {
            if (done.contains(i)) {
                continue;
            }
            String[] ph = d.phases.get(i).split("\\|", 3);
            if (ph.length < 3) {
                done.add(i);
                continue;
            }
            double th;
            try {
                th = Double.parseDouble(ph[0].trim());
            } catch (NumberFormatException ex) {
                done.add(i);
                continue;
            }
            if (pct > th) {
                continue;
            }
            done.add(i);
            String arg = ph[2].trim();
            switch (ph[1].trim().toLowerCase(Locale.ROOT)) {
                case "summon" -> {
                    String[] sp = arg.split(":");
                    Def hd = defs.get(sp[0].trim());
                    int cnt = sp.length > 1 ? Math.max(1, Math.min(8, intOf(sp[1], 1))) : 1;
                    if (hd != null && !hd.ally) {
                        for (int k = 0; k < cnt; k++) {
                            Location at = mob.getLocation().clone().add(ThreadLocalRandom.current().nextDouble(-3, 3), 0, ThreadLocalRandom.current().nextDouble(-3, 3));
                            spawn(hd, at, null, null);
                        }
                        mob.getWorld().playSound(mob.getLocation(), org.bukkit.Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1.0f, 1.0f);
                    }
                }
                case "say" -> say(mob, d, List.of(arg), "");
                case "abilities" -> abilOverride.put(id, abilitiesClean(arg));
                case "speed" -> {
                    AttributeInstance sa = mob.getAttribute(Attribute.MOVEMENT_SPEED);
                    if (sa != null) {
                        sa.setBaseValue(sa.getBaseValue() * Math.max(0.2, Math.min(4.0, dbl(arg, 1.0))));
                    }
                }
                case "heal" -> mob.setHealth(Math.min(max, mob.getHealth() + max * Math.max(0.0, Math.min(100.0, dbl(arg, 10.0))) / 100.0));
                case "shield" -> shield(mob, Math.max(1, intOf(arg, 3)));
                default -> {
                }
            }
        }
    }

    private void tickAbilities() {
        java.util.Set<UUID> ids = new java.util.HashSet<>(bars.keySet());
        ids.addAll(natural);
        live.removeIf(u -> Bukkit.getEntity(u) == null);
        ids.addAll(live);
        for (Spawner sp : spawners.values()) {
            ids.addAll(sp.alive);
        }
        long now = System.currentTimeMillis();
        for (UUID id : ids) {
            Entity en = Bukkit.getEntity(id);
            if (!(en instanceof org.bukkit.entity.Mob mob) || !mob.isValid()) {
                continue;
            }
            String did = defIdOf(mob);
            Def d = did == null ? null : defs.get(did);
            if (d == null || d.ally) {
                continue;
            }
            // скам'янілий троль, спалий вихор, погасла Жаринка: жодних здібностей
            if (!mob.hasAI() || petrified.containsKey(id) || whirlFallen(id)
                    || doused.getOrDefault(id, 0L) > System.currentTimeMillis()) {
                mob.setTarget(null);
                continue;
            }
            runPhases(mob, d);
            if ((d.boss || bars.containsKey(id)) && !d.rose && !d.valk && pl.getConfig().getBoolean("creatures.boss-ai.enabled", true)) {
                bossBrain(mob, d);
            }
            String abil = abilOverride.getOrDefault(id, d.abilities);
            if (abil.isEmpty()) {
                continue;
            }
            LivingEntity tg = mob.getTarget();
            if (!(tg instanceof Player target) || !target.isOnline() || target.getWorld() != mob.getWorld()
                || target.getLocation().distanceSquared(mob.getLocation()) > 14.0 * 14.0) {
                continue;
            }
            Long ready = abilityReady.get(id);
            if (ready != null && now < ready) {
                continue;
            }
            String[] list = abil.split(",");
            String a = list[ThreadLocalRandom.current().nextInt(list.length)];
            Location ml = mob.getLocation();
            org.bukkit.util.Vector away = target.getLocation().toVector().subtract(ml.toVector());
            away.setY(0);
            if (away.lengthSquared() < 0.01) {
                away = new org.bukkit.util.Vector(0, 0, 1);
            }
            away.normalize();
            switch (a) {
                case "push" -> {
                    if (target.getLocation().distanceSquared(ml) > 36.0) {
                        continue;
                    }
                    target.setVelocity(away.clone().multiply(1.4).setY(0.45));
                    ml.getWorld().playSound(ml, org.bukkit.Sound.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 0.8f);
                }
                case "pull" -> {
                    target.setVelocity(away.clone().multiply(-1.2).setY(0.3));
                    ml.getWorld().playSound(ml, org.bukkit.Sound.ENTITY_FISHING_BOBBER_RETRIEVE, 1.0f, 0.6f);
                }
                case "smash" -> {
                    double dmg = d.damage > 0 ? d.damage : 6.0;
                    ml.getWorld().spawnParticle(Particle.EXPLOSION, ml, 1);
                    ml.getWorld().playSound(ml, org.bukkit.Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 1.2f);
                    for (Entity near : mob.getNearbyEntities(4.0, 2.0, 4.0)) {
                        if (near instanceof Player pn) {
                            pn.damage(dmg, mob);
                            pn.setVelocity(new org.bukkit.util.Vector(0, 0.6, 0));
                        }
                    }
                }
                case "teleport" -> {
                    Location behind = target.getLocation().clone().subtract(target.getLocation().getDirection().setY(0).normalize().multiply(2.0));
                    behind.setYaw(target.getLocation().getYaw() + 180.0f);
                    ml.getWorld().spawnParticle(Particle.PORTAL, ml, 40, 0.4, 0.8, 0.4);
                    mob.teleport(behind);
                    behind.getWorld().playSound(behind, org.bukkit.Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                }
                case "leap" -> {
                    org.bukkit.util.Vector dir = target.getLocation().toVector().subtract(ml.toVector());
                    mob.setVelocity(dir.setY(0).normalize().multiply(1.1).setY(0.65));
                    ml.getWorld().playSound(ml, org.bukkit.Sound.ENTITY_RAVAGER_ROAR, 1.0f, 1.3f);
                }
                case "heal" -> {
                    AttributeInstance mh = mob.getAttribute(Attribute.MAX_HEALTH);
                    double max = mh == null ? 20.0 : mh.getValue();
                    mob.setHealth(Math.min(max, mob.getHealth() + max * 0.1));
                    ml.getWorld().spawnParticle(Particle.HEART, ml.clone().add(0, 1.5, 0), 6, 0.4, 0.4, 0.4);
                }
                case "shield" -> shield(mob, 3);
                case "bolt" -> {
                    target.getWorld().strikeLightningEffect(target.getLocation());
                    target.damage(d.damage > 0 ? d.damage : 6.0, mob);
                }
                case "spit" -> {
                    spit(mob, target, d.damage > 0 ? d.damage * 0.8 : 5.0);
                    animate(mob, "attack");
                }
                case "boulder" -> {
                    if (target.getLocation().distanceSquared(ml) > 16) {
                        boulder(mob, target, d.damage > 0 ? d.damage * 0.7 : 6.0);
                        animate(mob, "attack");
                    }
                }
                case "wave" -> {
                    wave(mob, d.damage > 0 ? d.damage * 0.6 : 4.0);
                    animate(mob, "attack");
                }
                case "snare" -> {
                    target.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS, 80, 3));
                    target.getWorld().playSound(target.getLocation(), org.bukkit.Sound.ENTITY_SPIDER_AMBIENT, 1.0f, 0.5f);
                }
                default -> {
                }
            }
            abilityReady.put(id, now + d.abilityCd * 1000L);
        }
        abilityReady.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        phaseDone.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        abilOverride.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
        stuck.keySet().removeIf(k -> Bukkit.getEntity(k) == null);
    }

    // ======================= 0.25: розумніший бос (не застрягає, не «тупить») =======================

    private static final class StuckState {
        Location last;
        int still;
        int noPath;
    }

    private final Map<UUID, StuckState> stuck = new HashMap<>();

    private static boolean fair(Player p) {
        return p.isOnline() && !p.isDead() && (p.getGameMode() == org.bukkit.GameMode.SURVIVAL || p.getGameMode() == org.bukkit.GameMode.ADVENTURE)
                && !p.isInvisible();
    }

    /** Раз на секунду: шукає ціль, обходить перешкоди, а якщо бос довго стоїть або не може дійти - переносить його до гравця. */
    private void bossBrain(org.bukkit.entity.Mob mob, Def d) {
        StuckState st = stuck.computeIfAbsent(mob.getUniqueId(), k -> new StuckState());
        Location ml = mob.getLocation();
        // 1. Застряг у блоці або в лаві - одразу виходимо.
        Block feet = ml.getBlock();
        Block head = mob.getEyeLocation().getBlock();
        if (feet.getType().isOccluding() || head.getType().isOccluding() || mob.isInLava()) {
            Location out = spotAround(ml, 4);
            if (out != null) {
                mob.teleport(out);
                ml.getWorld().spawnParticle(Particle.LARGE_SMOKE, out.clone().add(0, 1, 0), 15, 0.4, 0.6, 0.4, 0.01);
                st.still = 0;
                st.last = out;
                return;
            }
        }
        // 2. Ціль: якщо немає або вона нечесна (креатив, спектатор, мертва, далеко) - найближчий гравець, якого бачить.
        LivingEntity tg = mob.getTarget();
        boolean badTarget = !(tg instanceof Player tp) || !fair(tp) || tp.getWorld() != mob.getWorld()
                || tp.getLocation().distanceSquared(ml) > 40.0 * 40.0;
        if (badTarget && !"neutral".equals(d.behavior) && !"coward".equals(d.behavior)) {
            double range = pl.getConfig().getDouble("creatures.boss-ai.aggro-range", 16.0);
            Player best = null;
            double bd = range * range;
            for (Player p : mob.getWorld().getPlayers()) {
                double dd = p.getLocation().distanceSquared(ml);
                if (dd < bd && fair(p) && mob.hasLineOfSight(p)) {
                    bd = dd;
                    best = p;
                }
            }
            if (best != null) {
                mob.setTarget(best);
                tg = best;
            } else if (tg instanceof Player) {
                mob.setTarget(null);
                tg = null;
            }
        }
        if (!(tg instanceof Player target) || target.getWorld() != mob.getWorld()) {
            st.still = 0;
            st.noPath = 0;
            st.last = ml;
            return;
        }
        Location tl = target.getLocation();
        double dist = tl.distance(ml);
        boolean moved = st.last == null || st.last.getWorld() != ml.getWorld() || st.last.distanceSquared(ml) > 0.5 * 0.5;
        st.last = ml;
        if (dist <= 2.8) {
            st.still = 0;
            st.noPath = 0;
            return;
        }
        st.still = moved ? 0 : st.still + 1;
        // 3. Чи взагалі можна дійти? Рахуємо шлях не щосекунди, а коли бос стоїть або раз на 3 с.
        if (st.still >= 2 || ThreadLocalRandom.current().nextInt(3) == 0) {
            com.destroystokyo.paper.entity.Pathfinder.PathResult path = mob.getPathfinder().findPath(target);
            Location fin = path == null ? null : path.getFinalPoint();
            boolean reach = fin != null && fin.distanceSquared(tl) <= 3.0 * 3.0;
            st.noPath = reach ? 0 : st.noPath + 1;
            if (reach && st.still >= 2) {
                mob.getPathfinder().moveTo(path, 1.15);
            }
        }
        // 4. Маленька перешкода попереду - підстрибнути.
        if (st.still >= 2 && mob.isOnGround()) {
            org.bukkit.util.Vector dir = tl.toVector().subtract(ml.toVector()).setY(0);
            if (dir.lengthSquared() > 0.01) {
                dir.normalize();
                Block ahead = ml.clone().add(dir.clone().multiply(1.0)).getBlock();
                if (ahead.getType().isSolid() && ahead.getRelative(0, 1, 0).isPassable() && ahead.getRelative(0, 2, 0).isPassable()) {
                    mob.setVelocity(dir.multiply(0.3).setY(0.5));
                }
            }
        }
        // 5. Довго стоїть або шляху немає (гравець на стовпі, за стіною, через ущелину) - переносимо поруч із ціллю.
        int maxStill = Math.max(3, pl.getConfig().getInt("creatures.boss-ai.stuck-seconds", 6));
        if ((st.still >= maxStill || st.noPath >= maxStill) && dist <= pl.getConfig().getDouble("creatures.boss-ai.follow-range", 40.0)) {
            Location to = spotAround(tl, 3);
            if (to != null) {
                ml.getWorld().spawnParticle(Particle.LARGE_SMOKE, ml.clone().add(0, 1, 0), 20, 0.4, 0.8, 0.4, 0.02);
                mob.teleport(to);
                to.getWorld().spawnParticle(Particle.LARGE_SMOKE, to.clone().add(0, 1, 0), 20, 0.4, 0.8, 0.4, 0.02);
                to.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.6f);
                mob.setTarget(target);
            }
            st.still = 0;
            st.noPath = 0;
            st.last = mob.getLocation();
        }
    }

    // ======================= 0.25: меню вибору здібностей =======================

    static final String[][] ABILITY_INFO = {
        {"push", "Відштовхування", "відкидає ціль назад, якщо вона ближче 6 блоків"},
        {"pull", "Притягування", "підтягує ціль до боса (проти лучників)"},
        {"smash", "Удар об землю", "вибух: шкода й підкидання всім гравцям у 4 блоках"},
        {"teleport", "Телепорт", "бос зʼявляється в цілі за спиною"},
        {"snare", "Пастка", "сильне сповільнення цілі на 4 секунди"},
        {"leap", "Стрибок", "бос стрибає до цілі"},
        {"heal", "Зцілення", "бос відновлює 10% здоровʼя"},
        {"shield", "Щит", "3 секунди невразливості"},
        {"bolt", "Блискавка", "удар блискавкою по цілі зі шкодою боса"},
        {"spit", "Плювок водою", "згусток води летить у ціль: шкода, відкидання, сповільнення, гасить вогонь"},
        {"wave", "Хвиля", "кільце води розходиться на 6 блоків і відкидає всіх гравців"},
        {"boulder", "Брила", "кидає камінь у ціль, якщо вона далі 4 блоків: шкода, відкидання, сповільнення"},
    };

    static String abilityLabel(String code) {
        for (String[] a : ABILITY_INFO) {
            if (a[0].equals(code)) {
                return a[1];
            }
        }
        return code;
    }

    void openAbilities(Player p, Def d) {
        List<String> on = new ArrayList<>(List.of(d.abilities.isEmpty() ? new String[0] : d.abilities.split(",")));
        StringBuilder body = new StringBuilder("Натискай, щоб увімкнути або вимкнути. Раз на &f" + d.abilityCd
                + " с&r бос випадково бере одну з увімкнених, якщо ціль ближче 14 блоків.\n");
        List<ActionButton> b = new ArrayList<>();
        for (String[] a : ABILITY_INFO) {
            boolean has = on.contains(a[0]);
            body.append("\n").append(has ? "&a■ " : "&8□ ").append("&f").append(a[1]).append(" &7(").append(a[0]).append(") - ").append(a[2]);
            b.add(pl.btn((has ? "&a✔ " : "&7✘ ") + a[1] + " &8" + a[0], v -> pl.sync(() -> {
                List<String> cur = new ArrayList<>(List.of(d.abilities.isEmpty() ? new String[0] : d.abilities.split(",")));
                if (!cur.remove(a[0])) {
                    cur.add(a[0]);
                }
                d.abilities = abilitiesClean(String.join(",", cur));
                save();
                openAbilities(p, d);
            })));
        }
        int[] cds = {4, 6, 8, 12, 20};
        for (int c : cds) {
            b.add(pl.btn((d.abilityCd == c ? "&e▶ " : "&7") + "Перезарядка " + c + " с", v -> pl.sync(() -> {
                d.abilityCd = c;
                save();
                openAbilities(p, d);
            })));
        }
        b.add(pl.btn("&cВимкнути всі", v -> pl.sync(() -> {
            d.abilities = "";
            save();
            openAbilities(p, d);
        })));
        pl.showMenu(p, "&5Здібності: " + stripName(d), body.toString(), List.of(), b, () -> openEditor(p, d));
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
    void applySkinHead(LivingEntity le, String nick) {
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

    /** Повна модель гравця: Mannequin зі скіном за ніком. */
    void applyPlayerProfile(Mannequin mq, String nick) {
        if (nick == null || nick.isBlank()) {
            return;
        }
        com.destroystokyo.paper.profile.PlayerProfile profile = Bukkit.createProfile(nick);
        profile.update().thenAccept(res -> pl.sync(() -> {
            if (mq.isValid()) {
                mq.setProfile(ResolvableProfile.resolvableProfile(res == null ? profile : res));
            }
        })).exceptionally(ex -> {
            pl.getLogger().warning("Не вдалося завантажити скін '" + nick + "': " + ex.getMessage());
            return null;
        });
    }

    // ---- керування моделями-гравцями (Mannequin не має AI, тож рухаємо кодом) ----

    private final Map<UUID, UUID> mqTarget = new HashMap<>();
    private final Map<UUID, Long> mqSwing = new HashMap<>();
    private int mqTick;

    private void tickMannequins() {
        mqTick++;
        cleanDrivers();
        Set<UUID> ids = new HashSet<>();
        for (List<Contract> l : contracts.values()) {
            for (Contract c : l) {
                if (c.entity != null) {
                    ids.add(c.entity);
                }
            }
        }
        for (Spawner sp : spawners.values()) {
            ids.addAll(sp.alive);
        }
        long now = System.currentTimeMillis();
        for (UUID id : ids) {
            Entity e = Bukkit.getEntity(id);
            if (!(e instanceof Mannequin mq) || !mq.isValid()) {
                continue;
            }
            String did = defIdOf(mq);
            Def d = did == null ? null : defs.get(did);
            if (d == null) {
                continue;
            }
            Player owner = null;
            Contract ctr = d.ally ? contractOf(id) : null;
            boolean stayMode = ctr != null && ctr.mode.equals("stay");
            boolean passiveMode = ctr != null && ctr.mode.equals("passive");
            if (d.ally) {
                UUID ou = ownerOf(mq);
                owner = ou == null ? null : Bukkit.getPlayer(ou);
                if (owner == null || !owner.isOnline()) {
                    continue;
                }
            }
            LivingEntity target = null;
            UUID tid = mqTarget.get(id);
            if (tid != null) {
                Entity t = Bukkit.getEntity(tid);
                if (t instanceof LivingEntity tl && tl.isValid() && !tl.isDead() && tl.getWorld().equals(mq.getWorld())) {
                    target = tl;
                } else {
                    mqTarget.remove(id);
                }
            }
            if (passiveMode) {
                target = null;
                mqTarget.remove(id);
            }
            if (target != null && owner != null && target.getLocation().distanceSquared((stayMode ? mq.getLocation() : owner.getLocation())) > 22 * 22) {
                target = null;
                mqTarget.remove(id);
            }
            if (target != null && target instanceof Player tp && (tp.getGameMode() == org.bukkit.GameMode.CREATIVE
                    || tp.getGameMode() == org.bukkit.GameMode.SPECTATOR)) {
                target = null;
                mqTarget.remove(id);
            }
            if (target == null && !passiveMode && mqTick % 3 == 0) {
                if (owner != null) {
                    target = findTarget(stayMode ? mq.getLocation() : owner.getLocation(), mq, stayMode ? 9 : 12);
                } else if (d.behavior.equals("aggressive") || d.behavior.equals("guard")) {
                    double range = d.behavior.equals("guard") ? 4.0 : 16.0;
                    Player best = null;
                    double bd = range * range;
                    for (Player p : mq.getWorld().getPlayers()) {
                        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                            continue;
                        }
                        double dd = p.getLocation().distanceSquared(mq.getLocation());
                        if (dd <= bd) {
                            bd = dd;
                            best = p;
                        }
                    }
                    target = best;
                }
                if (target != null) {
                    mqTarget.put(id, target.getUniqueId());
                }
            }
            double speed = (d.speed >= 0 ? d.speed : 0.23) * 0.9;
            if (target != null) {
                Location tl = target.getLocation();
                double reach2 = 2.7 * 2.7;
                if (tl.distanceSquared(mq.getLocation()) <= reach2) {
                    face(mq, tl);
                    Long last = mqSwing.get(id);
                    if (last == null || now - last >= 1000L) {
                        mqSwing.put(id, now);
                        mq.swingMainHand();
                        double dmg = (d.damage >= 0 ? d.damage : 1.0) + weaponBonus(mq);
                        target.damage(dmg, mq);
                    }
                } else if (!d.behavior.equals("guard") || d.ally) {
                    driveToward(mq, tl, speed);
                }
            } else if (owner != null && !stayMode) {
                double dd = owner.getLocation().distanceSquared(mq.getLocation());
                if (dd > 4.5 * 4.5) {
                    driveToward(mq, owner.getLocation(), dd > 12 * 12 ? speed * 1.4 : speed);
                }
            }
        }
        mqSwing.keySet().removeIf(u -> Bukkit.getEntity(u) == null);
    }

    /** Додаткова шкода від зброї в руці (як у гравця: меч 6 = 1 + 5) і Гострота. */
    private double weaponBonus(LivingEntity le) {
        EntityEquipment eq = le.getEquipment();
        if (eq == null) {
            return 0.0;
        }
        ItemStack it = eq.getItemInMainHand();
        if (it == null || it.getType().isAir()) {
            return 0.0;
        }
        String n = it.getType().name();
        double total;
        if (n.endsWith("_SWORD")) {
            total = tier(n, 4, 4, 5, 6, 7, 8, 9);
        } else if (n.endsWith("_AXE")) {
            total = tier(n, 7, 7, 9, 9, 9, 10, 9);
        } else if (n.endsWith("_PICKAXE")) {
            total = tier(n, 2, 2, 3, 4, 5, 6, 5);
        } else if (n.endsWith("_SHOVEL")) {
            total = tier(n, 2.5, 2.5, 3.5, 4.5, 5.5, 6.5, 5.5);
        } else if (n.endsWith("_HOE")) {
            total = 1.0;
        } else if (n.equals("TRIDENT")) {
            total = 9.0;
        } else if (n.equals("MACE")) {
            total = 6.0;
        } else {
            total = 1.0;
        }
        double bonus = total - 1.0;
        int sharp = it.getEnchantmentLevel(org.bukkit.enchantments.Enchantment.SHARPNESS);
        if (sharp > 0) {
            bonus += 0.5 + 0.5 * sharp;
        }
        return Math.max(0.0, bonus);
    }

    private static double tier(String n, double wood, double gold, double stone, double iron, double diamond, double netherite, double other) {
        if (n.startsWith("WOODEN_")) {
            return wood;
        }
        if (n.startsWith("GOLDEN_")) {
            return gold;
        }
        if (n.startsWith("STONE_")) {
            return stone;
        }
        if (n.startsWith("IRON_")) {
            return iron;
        }
        if (n.startsWith("DIAMOND_")) {
            return diamond;
        }
        if (n.startsWith("NETHERITE_")) {
            return netherite;
        }
        return other;
    }

    private void face(Entity e, Location to) {
        double dx = to.getX() - e.getLocation().getX();
        double dz = to.getZ() - e.getLocation().getZ();
        e.setRotation((float) Math.toDegrees(Math.atan2(-dx, dz)), 0f);
    }

    // ======================= v0.13.1: водій-моб (pathfinding для манекенів) =======================

    /** Манекен не має AI, тож його «веде» невидимий Husk без цілей: ванільний pathfinding, а манекен стає в його позицію. */
    private final Map<UUID, UUID> drivers = new HashMap<>();

    private void cleanDrivers() {
        if (drivers.isEmpty()) {
            return;
        }
        java.util.Iterator<Map.Entry<UUID, UUID>> it = drivers.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, UUID> en = it.next();
            Entity mq = Bukkit.getEntity(en.getKey());
            if (mq == null || !mq.isValid()) {
                removeEntity(en.getValue());
                it.remove();
            }
        }
    }

    /** Невидимий водій не повинен мати броні/предметів: інакше вони висять у повітрі (ванільний спавн зомбі дає випадкову екіпіровку). */
    private static void stripGear(org.bukkit.entity.Mob x) {
        org.bukkit.inventory.EntityEquipment eq = x.getEquipment();
        if (eq != null) {
            eq.clear();
        }
    }

    private org.bukkit.entity.Mob driverOf(Mannequin mq) {
        UUID did = drivers.get(mq.getUniqueId());
        if (did != null) {
            Entity e = Bukkit.getEntity(did);
            if (e instanceof org.bukkit.entity.Mob m && m.isValid()) {
                return m;
            }
            drivers.remove(mq.getUniqueId());
        }
        try {
            org.bukkit.entity.Husk h = mq.getWorld().spawn(mq.getLocation(), org.bukkit.entity.Husk.class, x -> {
                x.setInvulnerable(true);
                x.setInvisible(true);
                x.setSilent(true);
                x.setCollidable(false);
                x.setPersistent(false);
                x.setCanPickupItems(false);
                x.setAdult();
                x.setShouldBurnInDay(false);
                x.setRemoveWhenFarAway(false);
                stripGear(x);
            });
            stripGear(h);
            Bukkit.getMobGoals().removeAllGoals(h);
            drivers.put(mq.getUniqueId(), h.getUniqueId());
            return h;
        } catch (RuntimeException ex) {
            pl.getLogger().warning("Не вдалося створити водія для найманця: " + ex.getMessage());
            return null;
        }
    }

    /** Для NPC: вести манекена до точки (pathfinding через водія). */
    void walk(Mannequin mq, Location dest, double speed) {
        driveToward(mq, dest, speed);
    }

    /** Для NPC: зупинитись і прибрати водія. */
    void stopWalk(Mannequin mq) {
        UUID did = drivers.remove(mq.getUniqueId());
        if (did != null) {
            removeEntity(did);
        }
    }

    private void driveToward(Mannequin mq, Location dest, double speed) {
        org.bukkit.entity.Mob dr = driverOf(mq);
        if (dr == null) {
            moveToward(mq, dest, speed);
            return;
        }
        stripGear(dr);
        Location ml = mq.getLocation();
        if (dr.getWorld() != mq.getWorld() || dr.getLocation().distanceSquared(ml) > 2.5 * 2.5) {
            dr.teleport(ml);
        }
        org.bukkit.attribute.AttributeInstance a = dr.getAttribute(Attribute.MOVEMENT_SPEED);
        if (a != null) {
            a.setBaseValue(Math.max(0.05, speed));
        }
        boolean ok = dr.getPathfinder().moveTo(dest, 1.0);
        if (!ok) {
            moveToward(mq, dest, speed);
            return;
        }
        Location to = dr.getLocation().clone();
        to.setYaw(ml.getYaw());
        to.setPitch(0f);
        mq.teleport(to);
        face(mq, dest);
    }

    private void moveToward(Mannequin mq, Location dest, double speed) {
        Location l = mq.getLocation();
        double dx = dest.getX() - l.getX();
        double dz = dest.getZ() - l.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.5) {
            return;
        }
        double sp = Math.min(dist, speed);
        Vector v = new Vector(dx / dist * sp, mq.getVelocity().getY(), dz / dist * sp);
        if (mq.isOnGround()) {
            Block ahead = l.clone().add(dx / dist * 0.8, 0, dz / dist * 0.8).getBlock();
            if (!ahead.isPassable() && ahead.getRelative(0, 1, 0).isPassable() && ahead.getRelative(0, 2, 0).isPassable()) {
                v.setY(0.42);
            }
        }
        mq.setVelocity(v);
        face(mq, dest);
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
            if (!(e instanceof LivingEntity le) || !le.isValid() || le.isDead()) {
                // Мертвий чи вивантажений бос: шкалу ховаємо завжди (раніше вона «зависала» після смерті).
                for (Player p : Bukkit.getOnlinePlayers()) {
                    p.hideBossBar(en.getValue());
                }
                if (e != null || !keepBar(en.getKey())) {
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

    /** Чи тримати шкалу боса, якого зараз не видно (чанк вивантажено): так, якщо він живе у спавнері. */
    private boolean keepBar(UUID id) {
        for (Spawner sp : spawners.values()) {
            if (sp.alive.contains(id)) {
                return true;
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        LivingEntity le = e.getEntity();
        String id = defIdOf(le);
        if (id == null) {
            return;
        }
        BossBar dead = bars.remove(le.getUniqueId());
        if (dead != null) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.hideBossBar(dead);
            }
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
        if (!d.repFaction.isEmpty() && d.repGain != 0 && pl.reputation != null) {
            for (Player cp : credit) {
                pl.reputation.add(cp, d.repFaction, d.repGain);
            }
        }
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Map<String, List<Drop>> groups = new java.util.LinkedHashMap<>();
        for (Drop dr : d.drops) {
            if (!dr.group.isBlank()) {
                groups.computeIfAbsent(dr.group, k -> new ArrayList<>()).add(dr);
                continue;
            }
            if (rnd.nextDouble() * 100.0 >= dr.chance) {
                continue;
            }
            giveDrop(dr, le, e, credit, rnd);
        }
        for (List<Drop> g : groups.values()) {
            double total = 0.0;
            for (Drop dr : g) {
                total += Math.max(0.0, dr.chance);
            }
            if (total <= 0.0) {
                continue;
            }
            double roll = rnd.nextDouble() * total;
            for (Drop dr : g) {
                roll -= Math.max(0.0, dr.chance);
                if (roll < 0.0) {
                    giveDrop(dr, le, e, credit, rnd);
                    break;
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

    private void giveDrop(Drop dr, LivingEntity le, EntityDeathEvent e, List<Player> credit, ThreadLocalRandom rnd) {
        int amount = dr.min + rnd.nextInt(Math.max(0, dr.max - dr.min) + 1);
        ItemStack it = dropItem(dr, amount);
        if (it == null) {
            return;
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
        if (src instanceof Mannequin sm && defIdOf(sm) != null && victim instanceof Mob vm && !(victim instanceof Mannequin)) {
            vm.setTarget(sm);
        }
        if (victim instanceof Mannequin && vid != null && who != null && defs.get(vid) != null && !defs.get(vid).ally) {
            mqTarget.put(victim.getUniqueId(), who.getUniqueId());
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
        return hire(p, defId, charge, false);
    }

    boolean hire(Player p, String defId, boolean charge, boolean ignoreLimit) {
        Def d = defs.get(defId);
        if (d == null || !d.ally) {
            p.sendMessage(pl.text("&cТакого найманця немає."));
            return false;
        }
        int max = pl.getConfig().getInt("mercs.max-per-player", 2);
        if (!ignoreLimit && activeContracts(p.getUniqueId()) >= max) {
            p.sendMessage(pl.text("&cУ тебе вже є максимум найманців (" + max + "). Звільни когось: /mercs"));
            return false;
        }
        if (charge) {
            String missing = missingPrice(p, d);
            if (missing != null) {
                p.sendMessage(pl.text("&cНе вистачає: &f" + missing));
                return false;
            }
            takePrice(p, d);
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

    /** Усі предмети ціни (нові з вікна + старі рядки МАТЕРІАЛ:кількість) з потрібною кількістю. */
    private List<ItemStack> priceStacks(Def d) {
        List<ItemStack> out = new ArrayList<>();
        for (String raw : d.priceItems) {
            int i = raw.indexOf('|');
            if (i < 0) {
                continue;
            }
            try {
                ItemStack it = pl.decode(raw.substring(i + 1));
                it.setAmount(Math.max(1, Integer.parseInt(raw.substring(0, i))));
                out.add(it);
            } catch (RuntimeException ignored) {
            }
        }
        for (String s : d.price) {
            String[] a = s.split(":");
            Material m = Material.matchMaterial(a[0].trim());
            if (m != null) {
                out.add(new ItemStack(m, a.length > 1 ? Math.max(1, intOf(a[1], 1)) : 1));
            }
        }
        return out;
    }

    private static int countOf(Player p, ItemStack ref) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && it.isSimilar(ref)) {
                n += it.getAmount();
            }
        }
        return n;
    }

    /** Повертає опис того, чого не вистачає, або null, якщо гравець може заплатити. */
    private String missingPrice(Player p, Def d) {
        for (ItemStack need : priceStacks(d)) {
            int have = countOf(p, need);
            if (have < need.getAmount()) {
                return (need.getAmount() - have) + " x " + pl.itemNameStr(need);
            }
        }
        return null;
    }

    private void takePrice(Player p, Def d) {
        for (ItemStack need : priceStacks(d)) {
            int left = need.getAmount();
            ItemStack[] inv = p.getInventory().getStorageContents();
            for (int i = 0; i < inv.length && left > 0; i++) {
                ItemStack it = inv[i];
                if (it != null && it.isSimilar(need)) {
                    int take = Math.min(left, it.getAmount());
                    left -= take;
                    if (take >= it.getAmount()) {
                        p.getInventory().setItem(i, null);
                    } else {
                        it.setAmount(it.getAmount() - take);
                    }
                }
            }
        }
    }

    String priceText(Def d) {
        List<ItemStack> l = priceStacks(d);
        if (l.isEmpty()) {
            return "безкоштовно";
        }
        List<String> out = new ArrayList<>();
        for (ItemStack it : l) {
            out.add(it.getAmount() + " x " + pl.itemNameStr(it));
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
                    if (!ent.getWorld().equals(o.getWorld())
                            || (!c.mode.equals("stay") && ent.getLocation().distanceSquared(o.getLocation()) > 30 * 30)) {
                        ent.teleport(o.getLocation().add(1.2, 0, 1.2));
                    }
                    if (ent instanceof LivingEntity mle) {
                        regen(c, mle, now, !mqTarget.containsKey(ent.getUniqueId()));
                    }
                    continue;
                }
                double dist2 = ent.getWorld().equals(o.getWorld()) ? ent.getLocation().distanceSquared(o.getLocation()) : -1;
                boolean stay = c.mode.equals("stay");
                if (dist2 < 0 || (dist2 > 30 * 30 && !stay)) {
                    ent.teleport(o.getLocation().add(1.2, 0, 1.2));
                    continue;
                }
                if (c.mode.equals("passive")) {
                    m.setTarget(null);
                } else {
                    Location center = stay ? ent.getLocation() : o.getLocation();
                    LivingEntity tgt = m.getTarget();
                    boolean bad = tgt == null || !tgt.isValid() || tgt instanceof Player
                            || tgt.getLocation().distanceSquared(center) > 20 * 20;
                    if (bad) {
                        m.setTarget(null);
                        LivingEntity found = findTarget(center, ent, stay ? 9 : 12);
                        if (found != null) {
                            m.setTarget(found);
                        }
                    }
                }
                if (m.getTarget() == null) {
                    regen(c, m, now, true);
                    if (!stay && dist2 > 25) {
                        m.getPathfinder().moveTo(o.getLocation(), 1.2);
                    }
                }
            }
            if (en.getValue().isEmpty()) {
                contracts.remove(en.getKey());
            }
        }
    }

    private void regen(Contract c, LivingEntity le, long now, boolean calm) {
        double amount = pl.getConfig().getDouble("mercs.regen", 1.0);
        if (!calm || amount <= 0 || now - c.lastRegen < 5000L) {
            return;
        }
        c.lastRegen = now;
        AttributeInstance mh = le.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 20.0 : mh.getValue();
        if (le.getHealth() < max) {
            le.setHealth(Math.min(max, le.getHealth() + amount));
        }
    }

    private Contract contractOf(UUID entity) {
        for (List<Contract> l : contracts.values()) {
            for (Contract c : l) {
                if (entity.equals(c.entity)) {
                    return c;
                }
            }
        }
        return null;
    }

    private LivingEntity findTarget(Location center, Entity merc, double radius) {
        LivingEntity best = null;
        double bd = Double.MAX_VALUE;
        for (Entity n : center.getWorld().getNearbyEntities(center, radius, 6, radius)) {
            if (!(n instanceof LivingEntity le) || n == merc || n instanceof Player || drivers.containsValue(n.getUniqueId())) {
                continue;
            }
            boolean hostile = le instanceof Enemy || (defIdOf(le) != null && ownerOf(le) == null
                    && !isAllyDef(defIdOf(le)));
            if (!hostile) {
                continue;
            }
            double d = n.getLocation().distanceSquared(center);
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

    // ---- меню найму ----

    private String describeDef(Def d) {
        StringBuilder sb = new StringBuilder();
        sb.append("&7Здоров'я: &f").append(fmt(d.health));
        sb.append("\n&7Шкода: &f").append(d.damage >= 0 ? fmt(d.damage) : "стандартна");
        if (!d.gear[4].isBlank()) {
            try {
                sb.append(" &7+ зброя &f").append(pl.itemNameStr(pl.decode(d.gear[4])));
            } catch (RuntimeException ignored) {
            }
        }
        sb.append("\n&7Ціна: &6").append(priceText(d));
        sb.append("\n&7Термін: &f").append(d.duration > 0 ? QuestNPC.fmtDuration(d.duration) : "безстроково, поки не звільниш");
        return sb.toString();
    }

    /** spec: id одного найманця, список через кому або all/* (усі найманці). */
    void openHire(Player p, String spec, Runnable back) {
        List<Def> list = new ArrayList<>();
        String sp = spec == null ? "all" : spec.trim().toLowerCase(Locale.ROOT);
        if (sp.equals("all") || sp.equals("*") || sp.isEmpty()) {
            for (Def d : defs.values()) {
                if (d.ally) {
                    list.add(d);
                }
            }
        } else {
            for (String id : sp.split(",")) {
                Def d = defs.get(id.trim());
                if (d != null && d.ally) {
                    list.add(d);
                }
            }
        }
        if (list.isEmpty()) {
            p.sendMessage(pl.text("&cНайманців для найму немає."));
            return;
        }
        if (list.size() == 1) {
            openHireOne(p, list.get(0), back, back);
            return;
        }
        List<ActionButton> b = new ArrayList<>();
        for (Def d : list) {
            b.add(pl.btn("&6" + stripName(d) + " &8- " + priceText(d), v -> pl.sync(() -> openHireOne(p, d, () -> openHire(p, spec, back), back))));
        }
        int max = pl.getConfig().getInt("mercs.max-per-player", 2);
        pl.showMenu(p, "&6Найм найманців", "Обери, кого найняти. Твої найманці: " + activeContracts(p.getUniqueId()) + " з " + max
                + ". Керувати ними можна командою /mercs.", List.of(), b, back);
    }

    private void openHireOne(Player p, Def d, Runnable backToList, Runnable close) {
        String missing = missingPrice(p, d);
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn(missing == null ? "&aНайняти" : "&7Найняти (не вистачає: " + missing + ")", v -> pl.sync(() -> {
            if (hire(p, d.id, true)) {
                if (backToList != null) {
                    backToList.run();
                }
            } else {
                openHireOne(p, d, backToList, close);
            }
        })));
        pl.showMenu(p, "&6Найняти: " + stripName(d), describeDef(d) + (missing == null ? "" : "\n&cНе вистачає: " + missing),
                List.of(), b, backToList == null ? close : backToList);
    }

    // ---- мої найманці ----

    private static String modeLabel(String m) {
        return switch (m) {
            case "stay" -> "стоїть тут";
            case "passive" -> "не нападає";
            default -> "слідує за мною";
        };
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
                String left = c.until > 0 ? ", " + QuestNPC.fmtDuration(Math.max(0, (c.until - System.currentTimeMillis()) / 1000)) : "";
                buttons.add(pl.btn("&f" + stripName(d) + " &8(" + modeLabel(c.mode) + left + ")", v -> pl.sync(() -> openMerc(p, c))));
            }
            if (list.size() > 1) {
                buttons.add(pl.btn("&eУсіх до мене", v -> pl.sync(() -> {
                    for (Contract c : list) {
                        Entity en = c.entity == null ? null : Bukkit.getEntity(c.entity);
                        if (en != null) {
                            en.teleport(p.getLocation().add(1.2, 0, 1.2));
                        }
                    }
                    openMercs(p);
                })));
                buttons.add(pl.btn("&cЗвільнити всіх", v -> pl.sync(() -> {
                    dismissAll(p);
                    p.sendMessage(pl.text("&7Усіх найманців звільнено."));
                    openMercs(p);
                })));
            }
        }
        if (buttons.isEmpty()) {
            buttons.add(pl.btn("&7У тебе немає найманців", null));
        }
        pl.showMenu(p, "&6Мої найманці", "Найманців: " + (list == null ? 0 : list.size())
                + " з " + pl.getConfig().getInt("mercs.max-per-player", 2)
                + ". Клацни на найманця, щоб керувати ним. Найняти нових можна в NPC.", List.of(), buttons, null);
    }

    private void openMerc(Player p, Contract c) {
        Def d = defs.get(c.def);
        List<Contract> mine = contracts.get(p.getUniqueId());
        if (d == null || mine == null || !mine.contains(c)) {
            openMercs(p);
            return;
        }
        List<ActionButton> b = new ArrayList<>();
        b.add(pl.btn((c.mode.equals("follow") ? "&a» " : "") + "Слідувати за мною і битись", v -> pl.sync(() -> {
            c.mode = "follow";
            dirty = true;
            openMerc(p, c);
        })));
        b.add(pl.btn((c.mode.equals("stay") ? "&a» " : "") + "Стояти тут (охороняти місце)", v -> pl.sync(() -> {
            c.mode = "stay";
            dirty = true;
            openMerc(p, c);
        })));
        b.add(pl.btn((c.mode.equals("passive") ? "&a» " : "") + "Слідувати, але не нападати", v -> pl.sync(() -> {
            c.mode = "passive";
            dirty = true;
            openMerc(p, c);
        })));
        b.add(pl.btn("&eПокликати до мене", v -> pl.sync(() -> {
            Entity en = c.entity == null ? null : Bukkit.getEntity(c.entity);
            if (en != null) {
                en.teleport(p.getLocation().add(1.2, 0, 1.2));
            } else {
                summon(p, c);
            }
            openMerc(p, c);
        })));
        if (c.until > 0 && d.duration > 0) {
            String missing = missingPrice(p, d);
            b.add(pl.btn("&6Продовжити на " + QuestNPC.fmtDuration(d.duration) + " (" + priceText(d) + ")"
                    + (missing == null ? "" : " &c- не вистачає"), v -> pl.sync(() -> {
                String miss = missingPrice(p, d);
                if (miss != null) {
                    p.sendMessage(pl.text("&cНе вистачає: &f" + miss));
                } else {
                    takePrice(p, d);
                    c.until = Math.max(c.until, System.currentTimeMillis()) + d.duration * 1000L;
                    dirty = true;
                    p.sendMessage(pl.text("&aКонтракт продовжено."));
                }
                openMerc(p, c);
            })));
        }
        b.add(pl.btn("&cЗвільнити", v -> pl.sync(() -> {
            if (mine.remove(c)) {
                removeEntity(c.entity);
                dirty = true;
                p.sendMessage(pl.text("&7Ти звільнив найманця: &f" + stripName(d)));
            }
            openMercs(p);
        })));
        String left = c.until > 0 ? "\n&7Залишилось: &f" + QuestNPC.fmtDuration(Math.max(0, (c.until - System.currentTimeMillis()) / 1000)) : "\n&7Термін: &fбезстроково";
        pl.showMenu(p, "&6" + stripName(d), "&7Режим: &f" + modeLabel(c.mode) + left + "\n&7Сам відновлює здоров'я, коли не б'ється.",
                List.of(), b, () -> openMercs(p));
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
        d.health = Math.max(1.0, Math.min(1_000_000.0, dbl(v.apply("hp"), d.health)));
        double cap = Bukkit.spigot().getConfig().getDouble("settings.attribute.maxHealth.max", 1024.0);
        if (d.health > cap) {
            p.sendMessage(pl.text("&eУвага: сервер обмежує здоровʼя до &f" + fmt(cap) + "&e (spigot.yml → settings.attribute.maxHealth.max)."
                    + " Підніми там ліміт, інакше бос матиме лише " + fmt(cap) + "."));
        }
        d.damage = dbl(v.apply("dmg"), -1.0);
        d.speed = dbl(v.apply("spd"), -1.0);
        d.armor = dbl(v.apply("arm"), -1.0);
        d.scale = Math.max(0.0625, Math.min(16.0, dbl(v.apply("scl"), 1.0)));
        d.xp = Math.max(0, intOf(v.apply("xp"), 0));
        d.hitEffect = hit;
        d.abilities = abilitiesClean(QuestNPC.clean(v.apply("abil"), ""));
        List<String> ph = new ArrayList<>();
        for (String line : QuestNPC.lines(QuestNPC.clean(v.apply("phases"), ""))) {
            String[] part = line.split("\\|", 3);
            boolean good = part.length == 3;
            if (good) {
                try {
                    Double.parseDouble(part[0].trim());
                } catch (NumberFormatException ex) {
                    good = false;
                }
                String act = part[1].trim().toLowerCase(Locale.ROOT);
                good = good && (act.equals("summon") || act.equals("say") || act.equals("abilities") || act.equals("speed") || act.equals("heal") || act.equals("shield"));
            }
            if (good) {
                ph.add(line.trim());
            } else {
                p.sendMessage(pl.text("&cФазу пропущено (формат: 50|summon|id:2): &f" + line));
            }
        }
        d.phases = ph;
        d.abilityCd = Math.max(2, intOf(v.apply("abilcd"), 8));
        d.model = QuestNPC.clean(v.apply("model"), "").toLowerCase(Locale.ROOT);
        d.effects = QuestNPC.clean(v.apply("effs"), "").toUpperCase(Locale.ROOT);
        if (!d.ally) {
            d.naturalBiomes = QuestNPC.clean(v.apply("nat"), "").toLowerCase(Locale.ROOT);
            d.naturalChance = Math.max(0.0, Math.min(100.0, dbl(v.apply("natc"), d.naturalChance)));
            d.naturalMax = Math.max(1, Math.min(20, intOf(v.apply("natm"), d.naturalMax)));
        }
        d.repFaction = Reputation.key(QuestNPC.clean(v.apply("repf"), ""));
        d.repGain = intOf(v.apply("repg"), 0);
        d.skin = QuestNPC.clean(v.apply("cskin"), "");
        d.commands = new ArrayList<>(QuestNPC.lines(QuestNPC.clean(v.apply("cmds"), "")));
        if (d.ally) {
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
        in.add(pl.line("hp", "Здоров'я (до 1 000 000)", fmt(d.health), 9));
        in.add(pl.line("dmg", "Шкода (порожньо = стандартна)", d.damage < 0 ? "" : fmt(d.damage), 8));
        in.add(pl.line("spd", "Швидкість (порожньо = стандартна, звичайна ~0.23)", d.speed < 0 ? "" : fmt(d.speed), 8));
        in.add(pl.line("arm", "Броня (порожньо = стандартна)", d.armor < 0 ? "" : fmt(d.armor), 8));
        in.add(pl.line("scl", "Розмір (1 = звичайний, 2 = удвічі більший)", fmt(d.scale), 6));
        in.add(pl.line("beh", "Поведінка: aggressive / guard / neutral / coward", d.behavior, 12));
        in.add(pl.line("xp", "Досвід за вбивство", String.valueOf(d.xp), 6));
        in.add(pl.line("hit", "Ефект при ударі (напр. POISON:5:0 = отрута 5 с, рівень 1)", d.hitEffect, 40));
        in.add(pl.line("abil", "Здібності (зручніше - кнопкою «Здібності боса»): push відштовх., pull притяг., smash удар, teleport, snare пастка, leap стрибок, heal, shield щит, bolt блискавка, spit плювок, wave хвиля", d.abilities, 80));
        in.add(pl.block("phases", "Фази боса, по рядку: % здоров'я|дія|значення. Дії: summon (id ворога:кількість), say (текст), abilities (список), speed (множник), heal (% здоров'я), shield (секунди). Приклад: 50|summon|zombie_guard:2", String.join("\n", d.phases), 600));
        in.add(pl.line("abilcd", "Перезарядка здібностей, секунди", String.valueOf(d.abilityCd), 4));
        in.add(pl.line("model", "3D-модель BetterModel: назва .bbmodel (порожньо = ванільний вигляд)", d.model, 40));
        in.add(pl.line("effs", "Постійні ефекти через кому (напр. DOLPHINS_GRACE:0, FIRE_RESISTANCE:0)", d.effects, 120));
        if (!d.ally) {
            in.add(pl.line("nat", "Природний спавн: біоми через кому (river, swamp...; !ocean виключає; * = будь-який; порожньо = вимкнено)", d.naturalBiomes, 80));
            in.add(pl.line("natc", "Природний спавн: шанс кожні 10 с біля гравця, %", fmt(d.naturalChance), 6));
            in.add(pl.line("natm", "Природний спавн: максимум біля одного гравця", String.valueOf(d.naturalMax), 3));
        }
        in.add(pl.line("repf", "Репутація за вбивство: фракція (порожньо = без)", d.repFaction, 30));
        in.add(pl.line("repg", "Репутація за вбивство: очки (може бути від'ємним)", String.valueOf(d.repGain), 6));
        in.add(pl.block("cmds", "Команди при смерті ({player} = той, хто бив), по рядку", String.join("\n", d.commands), 400));
        if (d.ally) {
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
        b.add(pl.btn("Модель гравця (повний скін): " + onOff(d.playerModel), v -> pl.sync(() -> {
            applyFields(p, d, v);
            d.playerModel = !d.playerModel;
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
        if (!d.ally) {
            b.add(pl.btn("Водяна істота (швидка у воді, висихає на суші, мститься за риб): " + onOff(d.aquatic), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.aquatic = !d.aquatic;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Вогняна істота (не горить, гасне від води, вугілля - підкуп): " + onOff(d.fiery), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.fiery = !d.fiery;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Злодій (краде річ і тікає в лаву): " + onOff(d.thief), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.thief = !d.thief;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Природний спавн біля лави (і в Незері): " + onOff(d.naturalLava), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.naturalLava = !d.naturalLava;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Троль (на сонці кам'яніє, статую б'ють киркою): " + onOff(d.troll), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.troll = !d.troll;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Природний спавн у печерах (вночі й на поверхні): " + onOff(d.naturalCave), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.naturalCave = !d.naturalCave;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Вихор (меч не бере, лише кинуте; підхоплює речі й мобів): " + onOff(d.whirl), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.whirl = !d.whirl;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Мара (вночі до безсонних, тікає від погляду, боїться світла й ліжка): " + onOff(d.mara), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.mara = !d.mara;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Грозовий Блукач (дощ-струм, блискавки, ланцюги; спавн лише в грозу): " + onOff(d.storm), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.storm = !d.storm;
                save();
                openEditor(p, d);
            })));
            b.add(pl.btn("Природний спавн у воді: " + onOff(d.naturalWater), v -> pl.sync(() -> {
                applyFields(p, d, v);
                d.naturalWater = !d.naturalWater;
                save();
                openEditor(p, d);
            })));
        }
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
        if (d.ally) {
            b.add(pl.btn("&6Ціна найму: " + priceText(d), v -> pl.sync(() -> {
                applyFields(p, d, v);
                save();
                openPriceBox(p, d);
            })));
            b.add(pl.btn("&6Показати меню найму як гравець", v -> pl.sync(() -> {
                applyFields(p, d, v);
                save();
                openHire(p, d.id, () -> openEditor(p, d));
            })));
        }
        b.add(pl.btn("&dФрази в чаті (" + (d.sayAttack.size() + d.sayDeath.size() + d.sayIdle.size() + d.sayHire.size()) + ")", v -> pl.sync(() -> {
            applyFields(p, d, v);
            save();
            openSay(p, d);
        })));
        if (!d.ally) {
            b.add(pl.btn("&dЗдібності боса (" + (d.abilities.isEmpty() ? "немає" : d.abilities.split(",").length + "") + ")", v -> pl.sync(() -> {
                applyFields(p, d, v);
                save();
                openAbilities(p, d);
            })));
        }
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
        b.add(pl.btn("&eТест: показати тут" + (d.ally ? " / найняти безкоштовно" : ""), v -> pl.sync(() -> {
            applyFields(p, d, v);
            save();
            if (d.ally) {
                hire(p, d.id, false, true);
            } else {
                LivingEntity le = safeSpawn(p, d, p.getLocation().add(p.getLocation().getDirection().multiply(3)), null);
                if (le != null) {
                    p.sendMessage(pl.text("&aТестову істоту створено (спавнера в неї немає, прибери командою /kill)."));
                }
            }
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

    private static final class PriceHolder implements InventoryHolder {
        final Def def;
        Inventory inv;

        PriceHolder(Def def) {
            this.def = def;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private void openPriceBox(Player p, Def d) {
        PriceHolder h = new PriceHolder(d);
        Inventory inv = Bukkit.createInventory(h, 27, Component.text("Ціна найму: клади предмети"));
        h.inv = inv;
        for (ItemStack it : priceStacks(d)) {
            ItemStack rest = it.clone();
            while (rest.getAmount() > 0) {
                int n = Math.min(rest.getAmount(), rest.getMaxStackSize());
                ItemStack part = rest.clone();
                part.setAmount(n);
                inv.addItem(part);
                rest.setAmount(rest.getAmount() - n);
            }
        }
        p.openInventory(inv);
        p.sendMessage(pl.text("&7Поклади у вікно предмети, які гравець має віддати за найм (можна кілька видів). Закрий вікно, щоб зберегти. Порожньо = безкоштовно."));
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
        } else if (holder instanceof PriceHolder ph) {
            List<ItemStack> merged = new ArrayList<>();
            for (ItemStack it : e.getInventory().getContents()) {
                if (it == null || it.getType().isAir()) {
                    continue;
                }
                boolean found = false;
                for (ItemStack m : merged) {
                    if (m.isSimilar(it)) {
                        m.setAmount(m.getAmount() + it.getAmount());
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    merged.add(it.clone());
                }
            }
            ph.def.price = new ArrayList<>();
            ph.def.priceItems = new ArrayList<>();
            for (ItemStack m : merged) {
                ItemStack one = m.clone();
                one.setAmount(1);
                ph.def.priceItems.add(m.getAmount() + "|" + pl.encode(one));
            }
            save();
            p.sendMessage(pl.text("&aЦіну збережено: " + priceText(ph.def)));
            Bukkit.getScheduler().runTask(pl, () -> openEditor(p, ph.def));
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
                    + (dr.group.isBlank() ? "" : " &6[група " + dr.group + "]") + (dr.quest.isBlank() ? "" : " &d[квест " + dr.quest + "]"), v -> pl.sync(() -> openDropEdit(p, d, dr))));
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
        in.add(pl.line("dgroup", "Група (порожньо = звичайний шанс; в одній групі випадає ОДИН предмет, а «Шанс» стає вагою)", dr.group, 20));
        pl.showMenu(p, "&5Предмет луту", "Предмети додаються через вікно луту (кнопка вище).", in, List.of(
                pl.btn("&aЗберегти", v -> pl.sync(() -> {
                    dr.chance = Math.max(0.0, Math.min(100.0, dbl(v.apply("chance"), 100.0)));
                    dr.min = Math.max(1, intOf(v.apply("dmin"), 1));
                    dr.max = Math.max(dr.min, intOf(v.apply("dmax"), dr.min));
                    String q = QuestNPC.clean(v.apply("dquest"), "").toLowerCase(Locale.ROOT);
                    if (!q.isEmpty() && !pl.hasQuest(q)) {
                        p.sendMessage(pl.text("&eУвага: квесту «" + q + "» ще немає."));
                    }
                    dr.quest = q;
                    dr.group = QuestNPC.clean(v.apply("dgroup"), "").toLowerCase(Locale.ROOT);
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
            case "preset" -> {
                if (a.length < 2) {
                    s.sendMessage("§e/mizkoprav preset <water_elemental|fire_imp|stone_troll|whirlwind|mara|storm_wanderer|rose_lady|rose_bush|lost_one|valkyrie> §7- створити готового ворога (перезаписує, якщо вже є)");
                    return true;
                }
                Def d = preset(a[1].toLowerCase(Locale.ROOT));
                if (d == null) {
                    s.sendMessage("§cНемає такої заготовки. Є: water_elemental, fire_imp, stone_troll, whirlwind, mara, storm_wanderer, rose_lady, rose_bush, lost_one, valkyrie");
                    return true;
                }
                defs.put(d.id, d);
                save();
                s.sendMessage("§aСтворено ворога §f" + d.id + "§a. Глянути: §f/mizkoprav spawn " + d.id + "§a, налаштувати: §f/mizkoprav enemies");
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
            case "statue", "orbit", "decor" -> {
                return decor.command(s, a);
            }
            case "dance" -> {
                return dance.command(s, a);
            }
            case "valkyrie" -> {
                // /mizkoprav valkyrie [гравець] - Валькірія спускається до гравця і кидає виклик
                Player t = a.length >= 2 ? Bukkit.getPlayerExact(a[1]) : (s instanceof Player sp ? sp : null);
                if (t == null) {
                    s.sendMessage("§e/mizkoprav valkyrie [гравець] §7- покликати Валькірію на дуель");
                    return true;
                }
                s.sendMessage(valkCall(t, true) ? "§aВалькірія спускається до " + t.getName() + "." : "§cНе вдалося: у гравця вже є дуель.");
                return true;
            }
            case "rose" -> {
                // /mizkoprav rose <x> <y> <z> <світ> [гравець] - Печать Виклику Леді (QuestGlyphs кличе з консолі)
                Location at = null;
                Player by = null;
                if (a.length >= 5) {
                    World w = Bukkit.getWorld(a[4]);
                    if (w != null) {
                        at = new Location(w, intOf(a[1], 0), intOf(a[2], 64), intOf(a[3], 0));
                    }
                    by = a.length >= 6 ? Bukkit.getPlayerExact(a[5]) : null;
                } else if (s instanceof Player p) {
                    at = p.getLocation().getBlock().getLocation();
                    by = p;
                }
                if (at == null) {
                    s.sendMessage("§e/mizkoprav rose [x y z світ [гравець]] §7- покликати Дівча Трояндового Куща (кущ, арена, бос)");
                    return true;
                }
                s.sendMessage(roseSummon(at, by) ? "§aКущ проростає." : "§cНе вдалося: поруч уже є бій з Дівчам.");
                return true;
            }
            case "spawn" -> {
                if (!(s instanceof Player p) || a.length < 2) {
                    s.sendMessage("§e/mizkoprav spawn <id ворога> [кількість] [радіус] §7(з гри; без радіуса: 1 шт - під тобою, кілька - у радіусі 8)");
                    return true;
                }
                Def d = defs.get(a[1].toLowerCase(Locale.ROOT));
                if (d == null) {
                    s.sendMessage("§cТакого ворога немає. Список: /mizkoprav enemies");
                    return true;
                }
                if (d.ally) {
                    hire(p, d.id, false, true);
                    return true;
                }
                int count = Math.max(1, Math.min(100, a.length > 2 ? intOf(a[2], 1) : 1));
                double radius = a.length > 3 ? Math.max(0, Math.min(64, dbl(a[3], 8))) : (count > 1 ? 8 : 0);
                int ok = 0;
                for (int i = 0; i < count; i++) {
                    Location at = radius > 0 ? spotAround(p.getLocation(), radius) : p.getLocation();
                    if (at != null && safeSpawn(p, d, at, null) != null) {
                        ok++;
                    }
                }
                s.sendMessage("§aСтворено: " + d.id + " ×" + ok + (radius > 0 ? " §7(радіус " + fmt(radius) + ")" : ""));
                return true;
            }
            case "hire" -> {
                if (a.length < 2) {
                    if (s instanceof Player hp) {
                        openHire(hp, "all", null);
                    } else {
                        s.sendMessage("§e/mizkoprav hire <id найманця> [гравець] §7- найняти безкоштовно (для нагород за квести)");
                    }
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

    /** Випадкове безпечне місце в кільці 2..r навколо точки: тверда підлога і два блоки повітря над нею. */
    static Location spotAround(Location c, double r) {
        java.util.concurrent.ThreadLocalRandom rnd = java.util.concurrent.ThreadLocalRandom.current();
        for (int t = 0; t < 24; t++) {
            double ang = rnd.nextDouble(Math.PI * 2);
            double dist = Math.min(r, 2) + rnd.nextDouble() * Math.max(0, r - Math.min(r, 2));
            int x = (int) Math.floor(c.getX() + Math.cos(ang) * dist);
            int z = (int) Math.floor(c.getZ() + Math.sin(ang) * dist);
            for (int dy = 4; dy >= -6; dy--) {
                org.bukkit.block.Block feet = c.getWorld().getBlockAt(x, c.getBlockY() + dy, z);
                org.bukkit.block.Block below = feet.getRelative(0, -1, 0);
                if (below.getType().isSolid() && !below.isLiquid() && feet.isPassable() && !feet.isLiquid()
                        && feet.getRelative(0, 1, 0).isPassable() && !feet.getRelative(0, 1, 0).isLiquid()) {
                    Location l = feet.getLocation().add(0.5, 0, 0.5);
                    l.setYaw((float) Math.toDegrees(Math.atan2(c.getX() - l.getX(), l.getZ() - c.getZ())));
                    return l;
                }
            }
        }
        return null;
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
