package ua.questnpc;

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
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Vex;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Танець Валькірій. Над ареною кружляють 7-13 Валькірій, на землі - коло радіусом 16. Хто перший увійде,
 * той Обраний: з неба спускається Претендент, і вони б'ються один на один. Раунди йдуть один за одним
 * (пауза 20 с), Танець триває 10 хвилин. У колі сплять усі ефекти, крім нашої магії; ззовні не допомогти;
 * втеча чи вихід із гри - поразка. Переможець отримує Благословення Битви на 2 години (раз на добу) і лут.
 * Налаштування - dance.* у config.yml, арени - dance.yml.
 */
final class Dance implements Listener {

    private final Creatures cr;
    private final QuestNPC pl;
    private final NamespacedKey keyMob;
    private final NamespacedKey keyBless;
    private final NamespacedKey keyBlessDay;
    private final NamespacedKey keyPass;
    private final NamespacedKey keyKb;
    private final File file;
    private final Map<String, Arena> arenas = new LinkedHashMap<>();
    private final List<Run> runs = new ArrayList<>();
    private final Map<String, Long> arenaRest = new HashMap<>();
    private final Map<UUID, Long> combatAt = new HashMap<>();
    private final Map<UUID, Long> pvpAt = new HashMap<>();
    private final Map<UUID, Integer> regenClock = new HashMap<>();
    private long tick;

    /** П'ятеро Претендентів: id = назва моделі. */
    enum Kind {
        HUSKARL("fallen_huscarl", "&#9fd4e8Полеглий Хускарл", "ZOMBIE", 70, 7, 10, 0.23, 1),
        ARCHER("shadow_archer", "&#c8a8ffТінь Лучниці", "SKELETON", 48, 4, 4, 0.27, 1),
        BERSERK("berserker", "&#ff7a4aБерсерк", "ZOMBIE", 80, 8, 4, 0.30, 1),
        RENEGADE("renegade_maiden", "&#8ab0ffВідступниця", "ZOMBIE", 78, 7, 12, 0.26, 3),
        SKALD("dead_skald", "&#8affd0Скальд-мрець", "ZOMBIE", 72, 5, 8, 0.25, 1);

        final String id, name, type;
        final double hp, dmg, armor, speed;
        final int fromRound;

        Kind(String id, String name, String type, double hp, double dmg, double armor, double speed, int fromRound) {
            this.id = id;
            this.name = name;
            this.type = type;
            this.hp = hp;
            this.dmg = dmg;
            this.armor = armor;
            this.speed = speed;
            this.fromRound = fromRound;
        }

        static Kind of(String s) {
            String k = s.toLowerCase(Locale.ROOT);
            for (Kind v : values()) {
                if (v.id.equals(k) || v.name().toLowerCase(Locale.ROOT).equals(k)) {
                    return v;
                }
            }
            return switch (k) {
                case "хускарл", "huscarl", "huskarl" -> HUSKARL;
                case "лучниця", "archer" -> ARCHER;
                case "берсерк", "berserker" -> BERSERK;
                case "відступниця", "renegade" -> RENEGADE;
                case "скальд", "skald" -> SKALD;
                default -> null;
            };
        }
    }

    record Arena(String name, String world, double x, double y, double z, double r) {
        Location center() {
            World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z);
        }
    }

    private static final class Fight {
        UUID player;
        String playerName;
        UUID mob;
        Kind kind;
        int round;
        long startAt;
        long endAt;
        long outSince;
        long hitAt;
        long a1, a2, a3;
        /** Тактика: наступний крок убік/назад, у який бік кружляє, скільки ударів пропустив поспіль. */
        long stepAt;
        int side = 1;
        int taken;
        long takenAt;
        /** Наступний удар зброєю (власні удари замість ванільних) і до коли Претендент зайнятий ударом. */
        long swingAt, busyUntil;
        /** true, поки шкоду завдає наш удар (ванільний удар Претендента скасовується). */
        boolean ours;
        long shieldOffUntil;
        long wallUntil;
        boolean rage;
        boolean over;
        final List<PotionEffect> saved = new ArrayList<>();
        final Set<UUID> echoes = new HashSet<>();
        BossBar bar;
    }

    private static final class Run {
        String id;
        String title;
        Location c;
        double r;
        boolean single;
        long endAt;
        long openAt;
        int round;
        Kind forced;
        Fight fight;
        final Set<UUID> fought = new HashSet<>();
        final List<UUID> winners = new ArrayList<>();
        final Map<UUID, Long> told = new HashMap<>();
        final List<Chunk> tickets = new ArrayList<>();
        boolean ending;
        /** Чи вже кликали охочих після останнього бою. */
        boolean invited = true;
    }

    Dance(Creatures cr) {
        this.cr = cr;
        this.pl = cr.plugin();
        this.keyMob = new NamespacedKey(pl, "dance_mob");
        this.keyBless = new NamespacedKey(pl, "battle_blessing");
        this.keyBlessDay = new NamespacedKey(pl, "battle_blessing_last");
        this.keyPass = new NamespacedKey(pl, "dance_pass");
        this.keyKb = new NamespacedKey(pl, "battle_blessing_kb");
        this.file = new File(pl.getDataFolder(), "dance.yml");
    }

    void start() {
        load();
        Bukkit.getPluginManager().registerEvents(this, pl);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickRuns, 40L, 2L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickBlessing, 40L, 10L);
        Bukkit.getScheduler().runTaskTimer(pl, this::tickAuto, 20L * 60, 20L * 60 * 5);
        for (Player p : Bukkit.getOnlinePlayers()) {
            applyKb(p);
        }
    }

    /** Вимкнення сервера: бій нічиєю, ефекти повертаються, Валькірії відлітають. */
    void stop() {
        for (Run r : new ArrayList<>(runs)) {
            if (r.fight != null) {
                endFight(r, r.fight, null, false);
            }
            finish(r, false);
        }
    }

    private double cfg(String k, double def) {
        return pl.getConfig().getDouble("dance." + k, def);
    }

    // ======================= арени =======================

    private void load() {
        arenas.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection s = y.getConfigurationSection("arenas");
        if (s == null) {
            return;
        }
        for (String n : s.getKeys(false)) {
            ConfigurationSection a = s.getConfigurationSection(n);
            if (a != null) {
                arenas.put(n, new Arena(n, a.getString("world", "world"), a.getDouble("x"), a.getDouble("y"), a.getDouble("z"),
                        a.getDouble("r", 16)));
            }
        }
    }

    private void saveArenas() {
        YamlConfiguration y = new YamlConfiguration();
        for (Arena a : arenas.values()) {
            String b = "arenas." + a.name() + ".";
            y.set(b + "world", a.world());
            y.set(b + "x", a.x());
            y.set(b + "y", a.y());
            y.set(b + "z", a.z());
            y.set(b + "r", a.r());
        }
        try {
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().warning("Не вдалося зберегти dance.yml: " + ex.getMessage());
        }
    }

    // ======================= запуск і кінець Танцю =======================

    /** Повноцінний Танець над ареною: Валькірії, коло, раунди на dance.minutes хвилин. */
    Run begin(Location c, double r, String title) {
        Run run = new Run();
        run.id = "dance-" + UUID.randomUUID().toString().substring(0, 6);
        run.title = title;
        run.c = c.clone();
        run.r = r;
        long now = System.currentTimeMillis();
        run.endAt = now + (long) (cfg("minutes", 10) * 60000);
        run.openAt = now + 8000;
        World w = c.getWorld();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Chunk ch = w.getChunkAt((c.getBlockX() >> 4) + dx, (c.getBlockZ() >> 4) + dz);
                ch.addPluginChunkTicket(pl);
                run.tickets.add(ch);
            }
        }
        int min = (int) cfg("valkyries-min", 7), max = (int) cfg("valkyries-max", 13);
        int n = min + ThreadLocalRandom.current().nextInt(Math.max(1, max - min + 1));
        cr.defs.putIfAbsent("valkyrie", cr.preset("valkyrie"));
        for (LivingEntity v : cr.decor.orbitGroup("valkyrie", c, cfg("orbit-radius", 14), cfg("orbit-height", 18), n, cfg("orbit-speed", 5), true, run.id)) {
            v.getPersistentDataContainer().set(keyMob, PersistentDataType.STRING, run.id);
        }
        runs.add(run);
        w.playSound(c, Sound.BLOCK_BEACON_ACTIVATE, 3f, 0.7f);
        String msg = "&#ffe08aВисоко в небі співають крила. &7Валькірії злітаються"
                + (title == null || title.isBlank() ? "" : " до &f" + title) + "&7. Хто перший увійде в коло - той Обраний.";
        for (Player p : w.getPlayers()) {
            p.sendMessage(pl.text(msg));
            if (p.getLocation().distanceSquared(c) < 120 * 120) {
                p.playSound(p.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.6f);
            }
        }
        return run;
    }

    /** Одне випробування просто тут: без Валькірій, гравець одразу в колі, Претендент вибраний. */
    Run trial(Player p, Kind kind, int round) {
        Run run = new Run();
        run.id = "trial-" + UUID.randomUUID().toString().substring(0, 6);
        run.single = true;
        run.c = p.getLocation().clone();
        run.r = cfg("radius", 16);
        run.round = Math.max(0, round - 1);
        run.forced = kind;
        run.endAt = Long.MAX_VALUE;
        run.openAt = 0;
        runs.add(run);
        beginFight(run, p);
        return run;
    }

    private void finish(Run run, boolean speak) {
        if (!runs.remove(run)) {
            return;
        }
        World w = run.c.getWorld();
        if (!run.single) {
            int min = (int) cfg("group-loot.min-winners", 3);
            if (run.winners.size() >= min) {
                for (UUID u : run.winners) {
                    Player p = Bukkit.getPlayer(u);
                    if (p != null) {
                        groupLoot(p, run.winners.size());
                    }
                }
            }
            for (Entity en : w.getEntities()) {
                if (run.id.equals(en.getPersistentDataContainer().get(keyMob, PersistentDataType.STRING))) {
                    w.spawnParticle(Particle.END_ROD, en.getLocation().add(0, 1, 0), 20, 0.5, 1, 0.5, 0.05);
                    cr.decor.drop(en);
                }
            }
            if (speak) {
                String names = String.join(", ", run.winners.stream().map(u -> {
                    Player p = Bukkit.getPlayer(u);
                    return p != null ? p.getName() : Bukkit.getOfflinePlayer(u).getName();
                }).toList());
                String msg = run.winners.isEmpty() ? "&#ffe08aВалькірії відлітають. &7Цього разу ніхто не довів своєї гідності."
                        : "&#ffe08aТанець Валькірій скінчився. &7Гідні: &f" + names;
                for (Player p : w.getPlayers()) {
                    if (p.getLocation().distanceSquared(run.c) < 200 * 200) {
                        p.sendMessage(pl.text(msg));
                    }
                }
                w.playSound(run.c, Sound.BLOCK_BEACON_DEACTIVATE, 3f, 0.8f);
            }
            for (Chunk ch : run.tickets) {
                ch.removePluginChunkTicket(pl);
            }
            arenaRest.put(run.title == null ? "" : run.title, System.currentTimeMillis());
        }
    }

    // ======================= бій =======================

    private Kind pick(Run run) {
        if (run.forced != null) {
            Kind k = run.forced;
            run.forced = null;
            return k;
        }
        List<Kind> pool = new ArrayList<>();
        for (Kind k : Kind.values()) {
            if (run.round >= k.fromRound) {
                pool.add(k);
            }
        }
        return pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
    }

    private Creatures.Def def(Kind k) {
        Creatures.Def d = cr.defs.get(k.id);
        if (d == null) {
            d = new Creatures.Def();
            d.id = k.id;
            d.name = pl.getConfig().getString("dance.names." + k.id, k.name);
            d.type = k.type;
            d.behavior = "aggressive";
            d.health = k.hp;
            d.damage = k.dmg;
            d.armor = k.armor;
            d.speed = k.speed;
            d.noBurn = true;
            d.model = k.id;
            d.voice = switch (k) {
                case ARCHER -> "ambient=entity.stray.ambient:0.5;hurt=entity.stray.hurt:0.9;death=entity.allay.death:1.0";
                case BERSERK -> "ambient=entity.ravager.ambient:0.4;hurt=entity.vindicator.hurt:0.9;death=entity.ravager.death:1.0";
                case SKALD -> "ambient=entity.zombie_villager.ambient:0.4;hurt=entity.zombie_villager.hurt:0.9;death=block.beacon.deactivate:1.0";
                default -> "ambient=entity.zombie.ambient:0.3;hurt=item.armor.equip_iron:0.9;death=block.beacon.deactivate:1.0";
            };
            cr.defs.put(d.id, d);
            cr.save();
        }
        return d;
    }

    private boolean passOf(Player p) {
        return p.getPersistentDataContainer().has(keyPass, PersistentDataType.BYTE);
    }

    private static boolean fair(Player p) {
        return p.isOnline() && !p.isDead() && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    private Fight fightOf(UUID player) {
        for (Run r : runs) {
            if (r.fight != null && !r.fight.over && r.fight.player.equals(player)) {
                return r.fight;
            }
        }
        return null;
    }

    private Run runOfMob(UUID mob) {
        for (Run r : runs) {
            if (r.fight != null && (mob.equals(r.fight.mob) || r.fight.echoes.contains(mob))) {
                return r;
            }
        }
        return null;
    }

    private double flat(Location a, Location c) {
        return Math.hypot(a.getX() - c.getX(), a.getZ() - c.getZ());
    }

    private void beginFight(Run run, Player p) {
        Fight f = new Fight();
        f.player = p.getUniqueId();
        f.playerName = p.getName();
        run.round++;
        f.round = run.round;
        f.kind = pick(run);
        run.invited = false;
        long now = System.currentTimeMillis();
        f.startAt = now + 3500;
        f.endAt = f.startAt + (long) (cfg("fight-seconds", 180) * 1000);
        f.a1 = f.startAt + 2000;
        f.a2 = f.startAt + 5000;
        f.a3 = f.startAt + 8000;
        // ефекти засинають
        f.saved.addAll(p.getActivePotionEffects());
        for (PotionEffect e : f.saved) {
            p.removePotionEffect(e.getType());
        }
        run.fight = f;
        spawnContender(run, f);
        Kind k = f.kind;
        p.showTitle(Title.title(pl.text("&#ffe08aВипробування · раунд " + f.round), pl.text(k.name + "&7 спускається з неба")));
        p.sendMessage(pl.text("&#ffe08aТи Обраний. &7Твої ефекти сплять до кінця бою, працює лише наша магія. Не виходь із кола."));
        for (Player o : run.c.getWorld().getPlayers()) {
            if (!o.equals(p) && o.getLocation().distanceSquared(run.c) < 80 * 80) {
                o.sendMessage(pl.text("&#ffe08a" + p.getName() + " &7увійшов у коло. Раунд " + f.round + ": " + k.name));
            }
        }
        f.bar = BossBar.bossBar(pl.text(k.name + " &7· раунд " + f.round), 1f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
        p.showBossBar(f.bar);
    }

    private void spawnContender(Run run, Fight f) {
        Player p = Bukkit.getPlayer(f.player);
        Location c = run.c;
        Location spot = c.clone();
        if (p != null) {
            Vector away = c.toVector().subtract(p.getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 1) {
                away = p.getLocation().getDirection().setY(0);
            }
            if (away.lengthSquared() < 0.01) {
                away = new Vector(1, 0, 0);
            }
            spot = p.getLocation().clone().add(away.normalize().multiply(Math.min(8, run.r * 0.5)));
        }
        spot.setY(ground(c.getWorld(), spot.getX(), c.getY(), spot.getZ()));
        if (p != null) {
            spot.setDirection(p.getLocation().toVector().subtract(spot.toVector()).setY(0));
        }
        Creatures.Def d = def(f.kind);
        LivingEntity le = cr.spawn(d, spot, null, null);
        if (le == null) {
            return;
        }
        double k = 1 + cfg("round-bonus", 0.15) * (f.round - 1);
        AttributeInstance hp = le.getAttribute(Attribute.MAX_HEALTH);
        if (hp != null) {
            hp.setBaseValue(d.health * k);
            le.setHealth(d.health * k);
        }
        // Претенденти швидші й міцніші за звичайних мобів того ж типу (dance.power)
        double hpK = cfg("power.health", 1.35);
        if (hp != null) {
            hp.setBaseValue(d.health * k * hpK);
            le.setHealth(d.health * k * hpK);
        }
        AttributeInstance spd = le.getAttribute(Attribute.MOVEMENT_SPEED);
        if (spd != null) {
            spd.setBaseValue(d.speed * cfg("power.speed", 1.3));
        }
        AttributeInstance fr = le.getAttribute(Attribute.FOLLOW_RANGE);
        if (fr != null) {
            fr.setBaseValue(48);
        }
        AttributeInstance dm = le.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dm != null) {
            dm.setBaseValue(d.damage * k);
        }
        AttributeInstance kb = le.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) {
            kb.setBaseValue(0.4);
        }
        le.getPersistentDataContainer().set(keyMob, PersistentDataType.STRING, run.id);
        le.setPersistent(false);
        if (le instanceof Mob m) {
            m.setAware(false);
        }
        le.setInvulnerable(true);
        f.mob = le.getUniqueId();
        World w = spot.getWorld();
        w.strikeLightningEffect(spot);
        w.spawnParticle(Particle.END_ROD, spot.clone().add(0, 2, 0), 80, 0.5, 3, 0.5, 0.05);
        w.playSound(spot, Sound.ENTITY_ALLAY_ITEM_THROWN, 1.5f, 0.5f);
        cr.animate(le, "arrive");
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (le.isValid() && !f.over) {
                le.setInvulnerable(false);
                if (le instanceof Mob m) {
                    m.setAware(true);
                    Player pp = Bukkit.getPlayer(f.player);
                    if (pp != null) {
                        m.setTarget(pp);
                    }
                }
            }
        }, Math.max(1, (f.startAt - System.currentTimeMillis()) / 50));
    }

    /** Кінець бою. won: true/false; null - нічия (вимкнення, адмін). */
    private void endFight(Run run, Fight f, Boolean won, boolean nextRound) {
        if (f.over) {
            return;
        }
        f.over = true;
        Player p = Bukkit.getPlayer(f.player);
        Entity mob = f.mob == null ? null : Bukkit.getEntity(f.mob);
        if (mob != null && mob.isValid() && !mob.isDead()) {
            mob.getWorld().spawnParticle(Particle.END_ROD, mob.getLocation().add(0, 1, 0), 40, 0.4, 1.2, 0.4, 0.05);
            mob.remove();
        }
        for (UUID u : f.echoes) {
            Entity e = Bukkit.getEntity(u);
            if (e != null) {
                e.remove();
            }
        }
        if (p != null) {
            if (f.bar != null) {
                p.hideBossBar(f.bar);
            }
            for (PotionEffect e : p.getActivePotionEffects()) {
                if (e.getType() != PotionEffectType.WEAKNESS && e.getType() != PotionEffectType.SLOWNESS) {
                    p.removePotionEffect(e.getType());
                }
            }
            for (PotionEffect e : f.saved) {
                p.addPotionEffect(e);
            }
            if (!f.saved.isEmpty()) {
                p.sendActionBar(pl.text("&7Твої ефекти прокинулись."));
            }
        }
        if (p == null || !passOf(p)) {
            run.fought.add(f.player);
        }
        if (Boolean.TRUE.equals(won) && p != null) {
            win(run, f, p);
        }
        if (p != null && !run.single && fair(p) && flat(p.getLocation(), run.c) <= run.r + 0.5) {
            // Валькірії виносять того, хто відтанцював, за межу кола: місце звільняється для наступного
            Player pp = p;
            later(Boolean.TRUE.equals(won) ? 50 : 20, () -> carryOut(run, pp));
        }
        run.fight = null;
        run.openAt = System.currentTimeMillis() + (long) (cfg("pause-seconds", 20) * 1000);
        if (run.single || !nextRound) {
            if (run.single) {
                finish(run, false);
            }
        } else if (System.currentTimeMillis() < run.endAt) {
            for (Player o : run.c.getWorld().getPlayers()) {
                if (o.getLocation().distanceSquared(run.c) < 80 * 80) {
                    o.sendActionBar(pl.text("&#ffe08aКоло відкриється знову за " + (int) cfg("pause-seconds", 20) + " с"));
                }
            }
        }
    }

    /** Підняти гравця над колом і опустити за його межею, обличчям до центру. */
    private void carryOut(Run run, Player p) {
        if (!p.isOnline() || p.isDead() || fightOf(p.getUniqueId()) != null || !runs.contains(run)
                || flat(p.getLocation(), run.c) > run.r + 0.5) {
            return;
        }
        World w = p.getWorld();
        Vector out = p.getLocation().toVector().subtract(run.c.toVector()).setY(0);
        if (out.lengthSquared() < 0.25) {
            double a = ThreadLocalRandom.current().nextDouble(Math.PI * 2);
            out = new Vector(Math.cos(a), 0, Math.sin(a));
        }
        out.normalize();
        p.sendActionBar(pl.text("&#ffe08aВалькірії підхоплюють тебе. &7Коло чекає на іншого."));
        w.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 1f, 1.4f);
        w.spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.05);
        p.addPotionEffect(new PotionEffect(PotionEffectType.LEVITATION, 25, 1, false, false));
        Vector dir = out;
        later(22, () -> {
            if (!p.isOnline() || p.isDead() || fightOf(p.getUniqueId()) != null) {
                return;
            }
            double x = run.c.getX() + dir.getX() * (run.r + 3);
            double z = run.c.getZ() + dir.getZ() * (run.r + 3);
            double y = ground(w, x, run.c.getY(), z);
            Location to = new Location(w, x, y + 2.5, z);
            to.setDirection(run.c.toVector().subtract(to.toVector()).setY(0));
            p.removePotionEffect(PotionEffectType.LEVITATION);
            p.teleport(to);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 60, 0, false, false));
            w.spawnParticle(Particle.DUST, to.clone().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0, gold(1.4f));
            w.playSound(to, Sound.ENTITY_PHANTOM_FLAP, 1f, 1.1f);
        });
    }

    /** Коло знову вільне: кличемо тих, хто поруч і ще не танцював. */
    private void invite(Run run) {
        for (Player o : run.c.getWorld().getPlayers()) {
            if (!fair(o) || o.getLocation().distanceSquared(run.c) > 70 * 70) {
                continue;
            }
            if (run.fought.contains(o.getUniqueId()) && !passOf(o)) {
                o.sendActionBar(pl.text("&#ffe08aВалькірії кличуть наступного претендента."));
                continue;
            }
            o.showTitle(Title.title(pl.text("&#ffe08aКоло вільне"), pl.text("&7Увійди в коло - і Валькірії приведуть тобі суперника")));
            o.playSound(o.getLocation(), Sound.BLOCK_BELL_USE, 0.8f, 1.2f);
        }
    }

    private void lose(Run run, Fight f, String why) {
        Player p = Bukkit.getPlayer(f.player);
        String line = switch (why) {
            case "flee" -> "&#ffe08aВалькірії відвертаються. &7Хто втік із кола, той не претендент.";
            case "time" -> "&#ffe08aЧас вийшов. &7Валькірії розчаровано зітхають.";
            case "quit" -> "&#ffe08aВалькірії все бачили. &7Вихід із гри посеред бою - поразка.";
            default -> "&#ffe08aПретендент виявився сильнішим.";
        };
        for (Player o : run.c.getWorld().getPlayers()) {
            if (o.getLocation().distanceSquared(run.c) < 80 * 80) {
                o.sendMessage(pl.text(line.replace("&7", "&7" + f.playerName + ": ")));
            }
        }
        if (p != null && why.equals("time")) {
            p.showTitle(Title.title(pl.text("&#ffe08aЧас вийшов"), pl.text("&7Валькірії відлітають до наступного")));
        }
        endFight(run, f, false, true);
    }

    private void win(Run run, Fight f, Player p) {
        run.winners.add(p.getUniqueId());
        World w = p.getWorld();
        w.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.1f);
        w.spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 120, 1.2, 1.4, 1.2, 0, gold(1.6f));
        long now = System.currentTimeMillis();
        long last = p.getPersistentDataContainer().getOrDefault(keyBlessDay, PersistentDataType.LONG, 0L);
        boolean daily = now - last < (long) (cfg("blessing.once-per-hours", 24) * 3600000);
        if (daily && !passOf(p)) {
            p.showTitle(Title.title(pl.text("&#ffe08aГідний"), pl.text("&7Благословення сьогодні вже було з тобою. Лут - твій.")));
        } else {
            bless(p, (long) (cfg("blessing.minutes", 120) * 60000));
            p.getPersistentDataContainer().set(keyBlessDay, PersistentDataType.LONG, now);
            p.showTitle(Title.title(pl.text("&#ffe08aБлагословення Битви"), pl.text("&7Валькірії дарують його тобі на дві години")));
            p.sendMessage(pl.text("&#ffe08aБлагословення Битви &7(2 год): зцілення поза боєм і в бою, +15% до удару зблизька, тебе важче відкинути. Золоті іскри - це воно."));
        }
        for (Player o : w.getPlayers()) {
            if (o.getLocation().distanceSquared(run.c) < 120 * 120) {
                o.sendMessage(pl.text("&#ffe08a" + p.getName() + " &7переміг у раунді " + f.round + ". Валькірії співають."));
            }
        }
        loot(p, f.round);
    }

    // ======================= нагороди =======================

    private void give(Player p, ItemStack it) {
        p.getInventory().addItem(it).values().forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
    }

    private ItemStack randomBook() {
        List<Enchantment> pool = new ArrayList<>();
        for (Enchantment e : org.bukkit.Registry.ENCHANTMENT) {
            if (!e.isCursed()) {
                pool.add(e);
            }
        }
        ItemStack b = new ItemStack(Material.ENCHANTED_BOOK);
        if (pool.isEmpty()) {
            return b;
        }
        Enchantment e = pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        int lvl = 1 + ThreadLocalRandom.current().nextInt(Math.max(1, e.getMaxLevel()));
        if (b.getItemMeta() instanceof EnchantmentStorageMeta m) {
            m.addStoredEnchant(e, lvl, true);
            b.setItemMeta(m);
        }
        return b;
    }

    private void loot(Player p, int round) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        give(p, new ItemStack(Material.GOLDEN_APPLE, 1 + r.nextInt(2) + (round >= 3 ? 1 : 0)));
        give(p, new ItemStack(Material.GOLD_INGOT, 3 + r.nextInt(5)));
        if (r.nextDouble() < cfg("loot.book-chance", 0.6)) {
            give(p, randomBook());
        }
        if (r.nextDouble() < cfg("loot.diamond-chance", 0.2) + 0.05 * (round - 1)) {
            give(p, new ItemStack(Material.DIAMOND, 1));
        }
        if (r.nextDouble() < cfg("loot.glyph-chance", 0.75) && Bukkit.getPluginManager().isPluginEnabled("QuestGlyphs")) {
            // гліф 1-3 рівня: що далі раунд, то частіше 2 і 3
            double p3 = Math.min(0.45, cfg("loot.glyph-level3", 0.06) + 0.06 * (round - 1));
            double p2 = Math.min(0.6, cfg("loot.glyph-level2", 0.3) + 0.08 * (round - 1));
            double x = r.nextDouble();
            int lvl = x < p3 ? 3 : x < p3 + p2 ? 2 : 1;
            run("glyphs give {player} glyph_random_" + lvl, p);
        }
        if (r.nextDouble() < cfg("loot.feather-chance", 0.5)) {
            for (String cmd : pl.getConfig().getStringList("dance.feather-commands").isEmpty()
                    ? List.of("magic give comp valk_feather {player} 1") : pl.getConfig().getStringList("dance.feather-commands")) {
                run(cmd, p);
            }
        }
        for (String cmd : pl.getConfig().getStringList("dance.win-commands")) {
            run(cmd, p);
        }
    }

    private void groupLoot(Player p, int n) {
        p.sendMessage(pl.text("&#ffe08aВалькірії дякують за Танець. &7Гідних було " + n + " - і кожен отримує дар зграї."));
        give(p, new ItemStack(Material.DIAMOND, 1));
        give(p, randomBook());
        for (String cmd : pl.getConfig().getStringList("dance.group-commands")) {
            run(cmd, p);
        }
    }

    private void run(String cmd, Player p) {
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("{player}", p.getName()));
        } catch (RuntimeException ex) {
            pl.getLogger().warning("dance: команда не виконалась: " + cmd);
        }
    }

    // ======================= Благословення Битви =======================

    void bless(Player p, long ms) {
        p.getPersistentDataContainer().set(keyBless, PersistentDataType.LONG, System.currentTimeMillis() + ms);
        applyKb(p);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.4f);
    }

    void unbless(Player p) {
        p.getPersistentDataContainer().remove(keyBless);
        applyKb(p);
    }

    long blessLeft(Player p) {
        long until = p.getPersistentDataContainer().getOrDefault(keyBless, PersistentDataType.LONG, 0L);
        return Math.max(0, until - System.currentTimeMillis());
    }

    private void applyKb(Player p) {
        AttributeInstance a = p.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (a == null) {
            return;
        }
        a.removeModifier(keyKb);
        if (blessLeft(p) > 0) {
            a.addModifier(new AttributeModifier(keyKb, cfg("blessing.knockback-resistance", 0.4), AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    private static Particle.DustOptions gold(float size) {
        return new Particle.DustOptions(org.bukkit.Color.fromRGB(255, 206, 74), size);
    }

    /** Двічі на секунду: іскри; раз на секунду: власне зцілення (і на голодний шлунок). */
    private void tickBlessing() {
        tick++;
        long now = System.currentTimeMillis();
        boolean second = tick % 2 == 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getPersistentDataContainer().has(keyBless, PersistentDataType.LONG)) {
                continue;
            }
            if (blessLeft(p) <= 0) {
                unbless(p);
                p.sendMessage(pl.text("&#ffe08aБлагословення Битви згасло. &7Валькірії пам'ятають тебе."));
                continue;
            }
            if (p.isDead() || p.getGameMode() == GameMode.SPECTATOR) {
                continue;
            }
            if (!p.isInvisible()) {
                p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1.1, 0), 2, 0.35, 0.5, 0.35, 0, gold(0.8f));
            }
            if (!second) {
                continue;
            }
            int clock = regenClock.merge(p.getUniqueId(), 1, Integer::sum);
            boolean fighting = now - combatAt.getOrDefault(p.getUniqueId(), 0L) < 6000;
            boolean pvp = now - pvpAt.getOrDefault(p.getUniqueId(), 0L) < 10000;
            int every = fighting ? (int) cfg("blessing.combat-every", 2) : (int) cfg("blessing.calm-every", 3);
            double amount = fighting ? cfg("blessing.combat-heal", 1) : cfg("blessing.calm-heal", 2);
            if (pvp) {
                amount *= 0.5;
            }
            if (clock % Math.max(1, every) != 0) {
                continue;
            }
            AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
            double m = max == null ? 20 : max.getValue();
            if (p.getHealth() < m) {
                p.setHealth(Math.min(m, p.getHealth() + amount));
                // видно, що лікує: золотий спалах і тихий дзвін
                p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1.2, 0), 10, 0.4, 0.5, 0.4, 0, gold(1.3f));
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.5f, 1.6f);
            }
            if (clock % 60 == 0) {
                p.sendActionBar(pl.text("&#ffe08a✦ Благословення Битви &7ще " + (blessLeft(p) / 60000 + 1) + " хв"));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlessedHit(EntityDamageByEntityEvent e) {
        Entity src = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager();
        long now = System.currentTimeMillis();
        if (e.getEntity() instanceof Player v) {
            combatAt.put(v.getUniqueId(), now);
            if (src instanceof Player) {
                pvpAt.put(v.getUniqueId(), now);
            }
        }
        if (src instanceof Player p) {
            combatAt.put(p.getUniqueId(), now);
            if (e.getEntity() instanceof Player) {
                pvpAt.put(p.getUniqueId(), now);
            }
            boolean melee = e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                    || e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK;
            if (melee && e.getDamager() == p && blessLeft(p) > 0) {
                double bonus = cfg("blessing.melee-bonus", 0.15) * (e.getEntity() instanceof Player ? 0.5 : 1.0);
                e.setDamage(e.getDamage() * (1 + bonus));
                // золоті іскри на цілі: удар посилений
                Entity v = e.getEntity();
                v.getWorld().spawnParticle(Particle.DUST, v.getLocation().add(0, v.getHeight() * 0.6, 0), 8, 0.3, 0.3, 0.3, 0, gold(1.1f));
                v.getWorld().playSound(v.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.7f, 1.5f);
            }
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        applyKb(e.getPlayer());
        long left = blessLeft(e.getPlayer());
        if (left > 0) {
            e.getPlayer().sendMessage(pl.text("&#ffe08aБлагословення Битви з тобою ще " + (left / 60000 + 1) + " хв."));
        }
    }

    // ======================= правила кола =======================

    private void tickRuns() {
        if (runs.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        for (Run run : new ArrayList<>(runs)) {
            World w = run.c.getWorld();
            ring(run, w);
            Fight f = run.fight;
            if (f == null) {
                if (!run.single && now >= run.endAt) {
                    finish(run, true);
                    continue;
                }
                if (now < run.openAt) {
                    continue;
                }
                if (!run.invited && !run.single) {
                    run.invited = true;
                    invite(run);
                }
                // хто перший увійде
                for (Player p : w.getPlayers()) {
                    if (!fair(p) || flat(p.getLocation(), run.c) > run.r || Math.abs(p.getLocation().getY() - run.c.getY()) > 12) {
                        continue;
                    }
                    if (fightOf(p.getUniqueId()) != null) {
                        continue;
                    }
                    if (run.fought.contains(p.getUniqueId()) && !passOf(p)) {
                        Long t = run.told.get(p.getUniqueId());
                        if (t == null || now - t > 8000) {
                            run.told.put(p.getUniqueId(), now);
                            p.sendActionBar(pl.text("&#ffe08aТи вже танцював у цьому колі. &7Дай місце іншим."));
                        }
                        continue;
                    }
                    beginFight(run, p);
                    break;
                }
                continue;
            }
            if (f.over) {
                continue;
            }
            Player p = Bukkit.getPlayer(f.player);
            Entity me = f.mob == null ? null : Bukkit.getEntity(f.mob);
            if (p == null || !p.isOnline()) {
                lose(run, f, "quit");
                continue;
            }
            if (p.isDead() || p.getWorld() != w || p.getGameMode() == GameMode.SPECTATOR) {
                lose(run, f, "flee");
                continue;
            }
            if (!(me instanceof LivingEntity mob) || !mob.isValid()) {
                // зник (вивантажився, прибрали) - новий спускається
                spawnContender(run, f);
                continue;
            }
            if (f.bar != null) {
                AttributeInstance mx = mob.getAttribute(Attribute.MAX_HEALTH);
                f.bar.progress((float) Math.max(0, Math.min(1, mob.getHealth() / (mx == null ? 20 : mx.getValue()))));
                long left = Math.max(0, (f.endAt - now) / 1000);
                f.bar.name(pl.text(f.kind.name + " &7· раунд " + f.round + " · " + left / 60 + ":" + String.format("%02d", left % 60)));
            }
            if (now > f.endAt) {
                lose(run, f, "time");
                continue;
            }
            // вихід із кола
            double dc = flat(p.getLocation(), run.c);
            if (dc > run.r + 0.5 && now - f.hitAt < 2500) {
                f.outSince = 0;
                Vector back = run.c.toVector().subtract(p.getLocation().toVector()).setY(0);
                if (back.lengthSquared() > 1e-4) {
                    p.setVelocity(p.getVelocity().add(back.normalize().multiply(0.35)));
                }
            } else if (dc > run.r + 0.5) {
                if (f.outSince == 0) {
                    f.outSince = now;
                }
                double lim = cfg("leave-seconds", 6);
                p.sendActionBar(pl.text("&#ffe08aПовернись у коло! &7" + Math.max(0, (long) lim - (now - f.outSince) / 1000) + " с"));
                if (now - f.outSince > lim * 1000) {
                    lose(run, f, "flee");
                    continue;
                }
            } else {
                f.outSince = 0;
            }
            // Претендент не тікає з кола
            if (flat(mob.getLocation(), run.c) > run.r + 3) {
                Location back = run.c.clone();
                back.setY(ground(w, back.getX(), run.c.getY(), back.getZ()));
                mob.teleport(back);
            }
            // решту коло не пускає
            if (tick % 2 == 0) {
                for (Player o : w.getPlayers()) {
                    if (o.equals(p) || o.getGameMode() == GameMode.SPECTATOR || o.getGameMode() == GameMode.CREATIVE) {
                        continue;
                    }
                    double d = flat(o.getLocation(), run.c);
                    if (d < run.r + 0.8 && Math.abs(o.getLocation().getY() - run.c.getY()) < 14) {
                        Vector out = o.getLocation().toVector().subtract(run.c.toVector()).setY(0);
                        if (out.lengthSquared() < 1e-4) {
                            out = new Vector(1, 0, 0);
                        }
                        o.setVelocity(out.normalize().multiply(0.6).setY(0.25));
                        Long t = run.told.get(o.getUniqueId());
                        if (t == null || now - t > 4000) {
                            run.told.put(o.getUniqueId(), now);
                            o.sendActionBar(pl.text("&#ffe08aКоло зайняте. &7Тут б'ється " + f.playerName + "."));
                        }
                    }
                }
            }
            if (now < f.startAt) {
                if (mob instanceof Mob m) {
                    m.lookAt(p);
                }
                continue;
            }
            if (mob instanceof Mob m && m.getTarget() != p) {
                m.setTarget(p);
            }
            tactics(run, f, mob, p, now);
            brain(run, f, mob, p, now);
        }
    }

    private void ring(Run run, World w) {
        if (tick % 2 != 0) {
            return;
        }
        boolean busy = run.fight != null;
        int pts = (int) Math.max(48, run.r * 6);
        for (int a = 0; a < pts; a++) {
            double ang = Math.PI * 2 * a / pts + tick * 0.005;
            double x = run.c.getX() + Math.cos(ang) * run.r;
            double z = run.c.getZ() + Math.sin(ang) * run.r;
            double y = ground(w, x, run.c.getY(), z);
            w.spawnParticle(Particle.DUST, x, y + 0.15, z, 1, 0, 0.05, 0, 0,
                    busy ? gold(2.0f) : new Particle.DustOptions(org.bukkit.Color.fromRGB(190, 236, 255), 2.0f));
            if (a % 8 == (int) (tick % 8)) {
                w.spawnParticle(Particle.END_ROD, x, y + 0.2, z, 1, 0, 0.6, 0, 0.0);
            }
        }
    }

    private static double ground(World w, double x, double y0, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y0);
        for (int dy = 4; dy >= -6; dy--) {
            Block b = w.getBlockAt(bx, by + dy, bz);
            if (b.getType().isSolid() && !b.getRelative(0, 1, 0).getType().isSolid()) {
                return by + dy + 1;
            }
        }
        return y0;
    }

    // ======================= Претенденти: манера бою =======================

    /**
     * Спільна тактика Претендентів поверх їхніх ударів: не йдуть тупо в лоб.
     * Ближній бій: між ударами кроки вбік (кружляють), відскок після серії отриманих ударів, ривок до гравця, що тікає чи п'є.
     * Щит гравця: Хускарл б'є зверху, Берсерк вибиває щит ногою, Відступниця - щитом.
     * Лучниця тримає дистанцію 7-13 блоків і перебігає вбік між пострілами.
     */
    private void tactics(Run run, Fight f, LivingEntity mob, Player p, long now) {
        if (!mob.isOnGround() || now < f.busyUntil) {
            return;
        }
        World w = mob.getWorld();
        double d = mob.getLocation().distance(p.getLocation());
        Vector to = flatDir(mob, p);
        Vector sideV = new Vector(-to.getZ(), 0, to.getX()).multiply(f.side);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        boolean melee = f.kind == Kind.HUSKARL || f.kind == Kind.BERSERK || f.kind == Kind.RENEGADE;
        if (melee) {
            // гравець закрився щитом зблизька: відповідь, що ламає захист
            if (p.isBlocking() && d <= 3.4 && now >= f.a3) {
                f.a3 = now + 4500;
                if (f.kind == Kind.HUSKARL) {
                    overhead(f, mob, p);
                } else if (f.kind == Kind.RENEGADE) {
                    f.a2 = 0;
                } else {
                    f.busyUntil = now + 600;
                    cr.animate(mob, "attack");
                    later(5, () -> {
                        if (!f.over && mob.isValid() && mob.getLocation().distanceSquared(p.getLocation()) < 3.4 * 3.4) {
                            hit(f, p, mob, 3, flatDir(mob, p).multiply(0.9).setY(0.3));
                            p.setCooldown(Material.SHIELD, 80);
                            p.clearActiveItem();
                            w.playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 0.9f);
                            p.sendActionBar(pl.text("&#ff7a4aБерсерк вибив щит ногою!"));
                        }
                    });
                }
                return;
            }
            // гравець тікає, п'є чи їсть: ривок навздогін
            boolean drinking = p.isHandRaised() && !p.isBlocking();
            if ((drinking || d > 6.5) && d < 11 && now >= f.stepAt) {
                f.stepAt = now + (drinking ? 2500 : 3500);
                mob.setVelocity(to.clone().multiply(Math.min(1.35, 0.45 + d * 0.09)).setY(0.22));
                w.playSound(mob.getLocation(), Sound.ENTITY_BREEZE_CHARGE, 0.7f, 0.7f);
                w.spawnParticle(Particle.CLOUD, mob.getLocation().add(0, 0.2, 0), 8, 0.3, 0.1, 0.3, 0.02);
                return;
            }
            // пропустив кілька ударів поспіль: відскок назад, щоб не стояти під ударами
            if (f.taken >= 3 && now - f.takenAt < 2500) {
                f.taken = 0;
                f.stepAt = now + 1200;
                f.side = -f.side;
                mob.setVelocity(to.clone().multiply(-0.75).add(sideV.clone().multiply(0.35)).setY(0.3));
                w.spawnParticle(Particle.CLOUD, mob.getLocation().add(0, 0.2, 0), 6, 0.3, 0.1, 0.3, 0.02);
                return;
            }
            // між ударами не стоїть: крок убік, кружляє навколо гравця
            if (d <= 4.2 && now < f.swingAt && now >= f.stepAt) {
                f.stepAt = now + 900 + r.nextInt(900);
                if (r.nextDouble() < 0.3) {
                    f.side = -f.side;
                    sideV.multiply(-1);
                }
                mob.setVelocity(sideV.clone().multiply(0.5).add(to.clone().multiply(d < 2 ? -0.2 : 0.1)).setY(0.12));
            }
        } else if (f.kind == Kind.ARCHER) {
            if (now < f.stepAt) {
                return;
            }
            if (d < 7) {
                // відступає, тримаючи гравця в полі зору
                f.stepAt = now + 700;
                Vector away = to.clone().multiply(-1);
                Location dest = mob.getLocation().add(away.clone().multiply(3));
                if (flat(dest, run.c) > run.r - 2) {
                    away = sideV.clone();
                }
                mob.setVelocity(away.multiply(0.55).add(sideV.clone().multiply(0.25)).setY(0.15));
            } else if (d > 13 && mob instanceof Mob m) {
                f.stepAt = now + 800;
                m.getPathfinder().moveTo(p.getLocation(), 1.2);
            } else if (now < f.swingAt && now >= f.busyUntil) {
                // між пострілами перебігає вбік, щоб у неї було важко поцілити
                f.stepAt = now + 1300 + r.nextInt(900);
                if (r.nextDouble() < 0.35) {
                    f.side = -f.side;
                    sideV.multiply(-1);
                }
                Location dest = mob.getLocation().add(sideV.clone().multiply(3));
                if (flat(dest, run.c) > run.r - 2) {
                    f.side = -f.side;
                    sideV.multiply(-1);
                }
                mob.setVelocity(sideV.multiply(0.6).setY(0.12));
            }
        }
    }

    private void brain(Run run, Fight f, LivingEntity mob, Player p, long now) {
        World w = mob.getWorld();
        double d = mob.getLocation().distance(p.getLocation());
        AttributeInstance mx = mob.getAttribute(Attribute.MAX_HEALTH);
        double frac = mob.getHealth() / (mx == null ? 20 : mx.getValue());
        switch (f.kind) {
            case HUSKARL -> {
                // натиск щитом: розгін на кілька блоків, удар і відкидання
                // удари сокирою: бічний і зверху, часто зв'язкою
                if (d <= 3.4 && now >= f.swingAt && now >= f.busyUntil) {
                    boolean heavy = ThreadLocalRandom.current().nextDouble() < (f.rage ? 0.45 : 0.3);
                    if (heavy) {
                        overhead(f, mob, p);
                    } else {
                        sweep(f, mob, p);
                        if (ThreadLocalRandom.current().nextDouble() < (f.rage ? 0.6 : 0.35)) {
                            later(21, () -> {
                                if (!f.over && mob.isValid() && mob.getLocation().distanceSquared(p.getLocation()) < 4.5 * 4.5) {
                                    overhead(f, mob, p);
                                }
                            });
                        }
                    }
                }
                if (d >= 3.5 && d <= 9 && now >= f.a1 && now >= f.busyUntil) {
                    f.a1 = now + 7000;
                    f.busyUntil = now + 900;
                    cr.animate(mob, "charge");
                    w.playSound(mob.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.2f, 0.6f);
                    Vector dir = p.getLocation().toVector().subtract(mob.getLocation().toVector()).setY(0).normalize();
                    mob.setVelocity(dir.multiply(1.25).setY(0.15));
                    later(8, () -> {
                        if (!f.over && mob.isValid() && mob.getLocation().distanceSquared(p.getLocation()) < 3.2 * 3.2) {
                            hit(f, p, mob, 7, dir.clone().multiply(1.0).setY(0.4));
                            p.setCooldown(Material.SHIELD, 60);
                        }
                    });
                }
                // стіна щитів: нижче половини - щит тримає частіше
                if (!f.rage && frac < 0.5) {
                    f.rage = true;
                    f.wallUntil = now + 8000;
                    cr.animate(mob, "block");
                    say(run, f, "&#9fd4e8Стіна щитів! &7Ми стояли так при Свальдері.");
                    w.playSound(mob.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.4f, 0.5f);
                }
            }
            case ARCHER -> {
                // відскок у дим, коли підходять близько
                if (d < 3.5 && now >= f.a1) {
                    f.a1 = now + 5000;
                    Vector away = mob.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() < 1e-4) {
                        away = new Vector(1, 0, 0);
                    }
                    w.spawnParticle(Particle.LARGE_SMOKE, mob.getLocation().add(0, 1, 0), 30, 0.4, 0.8, 0.4, 0.02);
                    w.playSound(mob.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1f, 0.7f);
                    cr.animate(mob, "dash");
                    mob.setVelocity(away.normalize().multiply(1.3).setY(0.45));
                }
                // постріл з повного натягу: стріла летить туди, де гравець буде
                if (d >= 3 && now >= f.swingAt && now >= f.busyUntil && mob.hasLineOfSight(p)) {
                    f.busyUntil = now + 1250;
                    f.swingAt = now + (frac < 0.5 ? 1500 : 2100);
                    freeze(mob, 20);
                    cr.animate(mob, "attack");
                    later(4, () -> w.playSound(mob.getLocation(), Sound.ITEM_CROSSBOW_LOADING_MIDDLE, 0.9f, 1.3f));
                    later(17, () -> arrows(run, f, mob, p, new double[]{0}, 2.6, 2.8));
                }
                // залп: три швидкі натяги, по три стріли віялом
                if (d >= 4 && now >= f.a2 && now >= f.busyUntil) {
                    f.a2 = now + (frac < 0.5 ? 6000 : 8000);
                    f.busyUntil = now + 2100;
                    freeze(mob, 40);
                    cr.animate(mob, "shoot");
                    for (int t : new int[]{11, 22, 34}) {
                        later(t, () -> arrows(run, f, mob, p, new double[]{-8, 0, 8}, 2.4, 2.0));
                    }
                }
            }
            case BERSERK -> {
                // дві сокири по черзі: права, потім ліва
                if (d <= 3.2 && now >= f.swingAt && now >= f.busyUntil) {
                    f.busyUntil = now + 1000;
                    f.swingAt = now + (f.rage ? 1100 : 1600);
                    freeze(mob, 12);
                    cr.animate(mob, "attack");
                    Vector dir = flatDir(mob, p);
                    for (int t : new int[]{7, 13}) {
                        later(t, () -> {
                            w.playSound(mob.getLocation(), Sound.ENTITY_PLAYER_ATTACK_STRONG, 1f, 0.8f);
                            if (reach(mob, p, dir, 3.6, 0.0)) {
                                hit(f, p, mob, 5, dir.clone().multiply(0.35).setY(0.15));
                            }
                        });
                    }
                }
                // стрибок на ціль: куди впаде - видно колом
                if (d >= 4 && d <= 12 && now >= f.a1 && now >= f.busyUntil) {
                    f.a1 = now + (f.rage ? 3500 : 5500);
                    f.busyUntil = now + 1500;
                    cr.animate(mob, "leap");
                    w.playSound(mob.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.8f, 1.3f);
                    Location at = p.getLocation().clone();
                    Vector v = at.toVector().subtract(mob.getLocation().toVector());
                    mob.setVelocity(v.setY(0).multiply(0.16).setY(0.85));
                    for (int t = 0; t <= 14; t += 3) {
                        later(t, () -> {
                            for (int a = 0; a < 18; a++) {
                                double ang = Math.PI * 2 * a / 18;
                                w.spawnParticle(Particle.DUST, at.clone().add(Math.cos(ang) * 2.5, 0.15, Math.sin(ang) * 2.5), 1, 0, 0, 0, 0,
                                        new Particle.DustOptions(org.bukkit.Color.fromRGB(200, 40, 30), 1.4f));
                            }
                        });
                    }
                    later(18, () -> {
                        if (f.over || !mob.isValid()) {
                            return;
                        }
                        w.playSound(mob.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.4f);
                        w.spawnParticle(Particle.BLOCK, mob.getLocation(), 40, 1.2, 0.1, 1.2, 0, Material.DIRT.createBlockData());
                        if (p.getLocation().distanceSquared(mob.getLocation()) < 2.8 * 2.8) {
                            Vector out = p.getLocation().toVector().subtract(mob.getLocation().toVector()).setY(0);
                            hit(f, p, mob, 8, (out.lengthSquared() < 1e-4 ? new Vector(0.3, 0, 0) : out.normalize()).multiply(0.7).setY(0.45));
                        }
                    });
                }
                // шал нижче половини
                if (!f.rage && frac < 0.5) {
                    f.rage = true;
                    cr.animate(mob, "rage");
                    say(run, f, "&#ff7a4aБерсерк ревe. &7Біль тільки розпалює його.");
                    AttributeInstance sp = mob.getAttribute(Attribute.MOVEMENT_SPEED);
                    if (sp != null) {
                        sp.setBaseValue(sp.getBaseValue() * 1.25);
                    }
                    AttributeInstance dm = mob.getAttribute(Attribute.ATTACK_DAMAGE);
                    if (dm != null) {
                        dm.setBaseValue(dm.getBaseValue() * 1.3);
                    }
                    w.playSound(mob.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1.3f, 0.8f);
                }
                if (f.rage && tick % 4 == 0) {
                    w.spawnParticle(Particle.DUST, mob.getLocation().add(0, 1.2, 0), 4, 0.4, 0.6, 0.4, 0,
                            new Particle.DustOptions(org.bukkit.Color.fromRGB(190, 20, 20), 1.2f));
                }
            }
            case RENEGADE -> {
                // удар щитом зблизька
                if (d <= 2.6 && now >= f.a2 && now >= f.busyUntil) {
                    f.a2 = now + 6000;
                    f.busyUntil = now + 800;
                    f.a1 = Math.max(f.a1, now + 900);
                    cr.animate(mob, "bash");
                    later(6, () -> {
                        if (f.over || !mob.isValid() || p.getLocation().distanceSquared(mob.getLocation()) > 3.4 * 3.4) {
                            return;
                        }
                        Vector dir = p.getLocation().toVector().subtract(mob.getLocation().toVector()).setY(0);
                        boolean had = p.isBlocking();
                        hit(f, p, mob, 4, (dir.lengthSquared() < 1e-4 ? new Vector(0.3, 0, 0) : dir.normalize()).multiply(0.75).setY(0.3));
                        p.setCooldown(Material.SHIELD, 100);
                        if (had) {
                            p.clearActiveItem();
                            w.playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 1f);
                        }
                        w.playSound(mob.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.3f, 0.6f);
                    });
                } else if (d <= 5 && now >= f.a1 && now >= f.busyUntil) {
                    // випад списом по прямій
                    f.a1 = now + (frac < 0.5 ? 1100 : 1600);
                    f.busyUntil = now + 800;
                    cr.animate(mob, "attack");
                    later(6, () -> {
                        if (f.over || !mob.isValid()) {
                            return;
                        }
                        Location from = mob.getLocation();
                        Vector dir = p.getLocation().toVector().subtract(from.toVector()).setY(0);
                        if (dir.lengthSquared() < 1e-4) {
                            return;
                        }
                        dir.normalize();
                        mob.setVelocity(dir.clone().multiply(0.5).setY(0.05));
                        w.playSound(from, Sound.ITEM_TRIDENT_THROW, 1f, 0.9f);
                        for (double t = 0.6; t <= 5; t += 0.4) {
                            w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)).add(0, 1.3, 0), 1, 0, 0, 0, 0,
                                    new Particle.DustOptions(org.bukkit.Color.fromRGB(120, 140, 200), 1f));
                        }
                        Vector rel = p.getLocation().toVector().subtract(from.toVector()).setY(0);
                        double along = rel.dot(dir);
                        double side = rel.clone().subtract(dir.clone().multiply(along)).length();
                        if (along > 0 && along <= 5.4 && side <= 1.2) {
                            hit(f, p, mob, 8, dir.clone().multiply(0.3).setY(0.1));
                        }
                    });
                }
            }
            case SKALD -> {
                // тримає дистанцію
                if (d < 5 && mob instanceof Mob m && tick % 10 == 0) {
                    Vector away = mob.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() > 1e-4) {
                        Location to = mob.getLocation().add(away.normalize().multiply(5));
                        if (flat(to, run.c) < run.r - 1) {
                            m.getPathfinder().moveTo(to, 1.3);
                        }
                    }
                }
                boolean hurt = frac < 0.5;
                if (hurt && !f.rage) {
                    f.rage = true;
                    say(run, f, "&#8affd0Скальд зриває голос. &7Тепер він співає про твою смерть.");
                    w.playSound(mob.getLocation(), Sound.ENTITY_WARDEN_ROAR, 0.7f, 1.6f);
                }
                // різка нота: звукова хвиля по прямій, б'є на відстані
                if (d >= 2.5 && d <= 18 && now >= f.swingAt && now >= f.busyUntil && mob.hasLineOfSight(p)) {
                    f.swingAt = now + (f.rage ? 1500 : 2200);
                    f.busyUntil = now + 600;
                    cr.animate(mob, "attack");
                    w.playSound(mob.getLocation(), Sound.BLOCK_NOTE_BLOCK_BELL, 1.4f, 0.6f);
                    Location from = mob.getEyeLocation();
                    Vector dir = p.getEyeLocation().toVector().add(p.getVelocity().multiply(6)).subtract(from.toVector());
                    double len = Math.min(20, dir.length());
                    Vector step = dir.normalize();
                    for (int i = 0; i < 8; i++) {
                        final int ii = i;
                        later(2 + i, () -> {
                            if (f.over || !mob.isValid()) {
                                return;
                            }
                            for (double t = ii * len / 8; t < (ii + 1) * len / 8; t += 0.6) {
                                Location at = from.clone().add(step.clone().multiply(t));
                                w.spawnParticle(Particle.NOTE, at, 1, 0.05, 0.05, 0.05, 0.6);
                                if (at.distanceSquared(p.getEyeLocation()) < 1.3 * 1.3 || at.distanceSquared(p.getLocation().add(0, 0.6, 0)) < 1.2 * 1.2) {
                                    if (f.hitAt < System.currentTimeMillis() - 400) {
                                        hit(f, p, mob, f.rage ? 5 : 4, step.clone().setY(0).multiply(0.4).setY(0.15));
                                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, true));
                                        w.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1.4f, 0.5f);
                                    }
                                    return;
                                }
                            }
                        });
                    }
                }
                // крик мерця: зблизька відкидає й оглушує
                if (d < 3.2 && now >= f.a3 && now >= f.busyUntil) {
                    f.a3 = now + (f.rage ? 4500 : 6500);
                    f.busyUntil = now + 700;
                    cr.animate(mob, "song");
                    w.playSound(mob.getLocation(), Sound.ENTITY_ZOMBIE_VILLAGER_CONVERTED, 1.2f, 0.5f);
                    later(6, () -> {
                        if (f.over || !mob.isValid()) {
                            return;
                        }
                        w.spawnParticle(Particle.SONIC_BOOM, mob.getLocation().add(0, 1.2, 0), 1);
                        if (p.getLocation().distanceSquared(mob.getLocation()) < 4.2 * 4.2) {
                            hit(f, p, mob, 5, flatDir(mob, p).multiply(1.3).setY(0.45));
                            p.addPotionEffect(new PotionEffect(PotionEffectType.DARKNESS, 50, 0, false, true));
                        }
                    });
                }
                // пісня: лікує себе й кличе тіней-відлунь (у люті - трьох і частіше)
                if (now >= f.a1) {
                    f.a1 = now + (f.rage ? 6500 : 9000);
                    cr.animate(mob, "song");
                    say(run, f, "&#8affd0Скальд співає. &7Із пісні виходять тіні.");
                    w.playSound(mob.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 1.5f, 0.5f);
                    later(10, () -> w.playSound(mob.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 1.5f, 0.6f));
                    later(20, () -> w.playSound(mob.getLocation(), Sound.BLOCK_NOTE_BLOCK_HARP, 1.5f, 0.75f));
                    later(24, () -> {
                        if (f.over || !mob.isValid()) {
                            return;
                        }
                        AttributeInstance m2 = mob.getAttribute(Attribute.MAX_HEALTH);
                        double mm = m2 == null ? 20 : m2.getValue();
                        mob.setHealth(Math.min(mm, mob.getHealth() + mm * 0.08));
                        w.spawnParticle(Particle.NOTE, mob.getLocation().add(0, 2.4, 0), 8, 0.6, 0.3, 0.6, 1);
                        f.echoes.removeIf(u -> Bukkit.getEntity(u) == null);
                        if (f.echoes.size() < 6) {
                            for (int i = 0; i < (f.rage ? 3 : 2); i++) {
                                Location at = mob.getLocation().add(ThreadLocalRandom.current().nextDouble(-2, 2), 1.5,
                                        ThreadLocalRandom.current().nextDouble(-2, 2));
                                Vex vx = w.spawn(at, Vex.class, x -> {
                                    x.customName(pl.text("&#8affd0Відлуння"));
                                    AttributeInstance h = x.getAttribute(Attribute.MAX_HEALTH);
                                    if (h != null) {
                                        h.setBaseValue(8);
                                    }
                                    x.setHealth(8);
                                    x.setLimitedLifetimeTicks(20 * 15);
                                    x.setPersistent(false);
                                    x.getEquipment().clear();
                                    x.getPersistentDataContainer().set(keyMob, PersistentDataType.STRING, run.id);
                                });
                                vx.setTarget(p);
                                f.echoes.add(vx.getUniqueId());
                            }
                        }
                    });
                }
                // тужлива пісня сповільнює
                if (d < 14 && now >= f.a2) {
                    f.a2 = now + (f.rage ? 7000 : 10000);
                    cr.animate(mob, "song");
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, false, true));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 60, 0, false, true));
                    w.spawnParticle(Particle.NOTE, p.getLocation().add(0, 2.2, 0), 5, 0.4, 0.2, 0.4, 1);
                    p.sendActionBar(pl.text("&#8affd0Тужлива пісня важчить ноги."));
                }
            }
            default -> {
            }
        }
    }

    /** Бічний удар Хускарла: широка дуга перед собою, відкидає вбік. Влучає на 10-му тіку (0,5 с анімації). */
    private void sweep(Fight f, LivingEntity mob, Player p) {
        long now = System.currentTimeMillis();
        f.busyUntil = now + 1150;
        f.swingAt = now + (f.rage ? 1500 : 2100);
        freeze(mob, 12);
        cr.animate(mob, "attack");
        World w = mob.getWorld();
        Vector dir = flatDir(mob, p);
        later(6, () -> w.playSound(mob.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.6f));
        later(10, () -> {
            if (f.over || !mob.isValid()) {
                return;
            }
            Location at = mob.getLocation().add(dir.clone().multiply(1.6)).add(0, 1.1, 0);
            w.spawnParticle(Particle.SWEEP_ATTACK, at, 3, 0.6, 0.1, 0.6, 0);
            if (reach(mob, p, dir, 3.8, -0.1)) {
                Vector side = new Vector(dir.getZ(), 0, -dir.getX());   // ліворуч від Хускарла - туди йде сокира
                hit(f, p, mob, 8, side.multiply(0.8).add(dir.clone().multiply(0.3)).setY(0.3));
                w.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.7f);
            }
        });
    }

    /** Удар зверху: довгий замах (видно, можна відскочити), сокира в землю - удар і хвиля навколо. */
    private void overhead(Fight f, LivingEntity mob, Player p) {
        long now = System.currentTimeMillis();
        f.busyUntil = now + 1450;
        f.swingAt = now + (f.rage ? 1900 : 2600);
        freeze(mob, 18);
        cr.animate(mob, "attack2");
        World w = mob.getWorld();
        Vector dir = flatDir(mob, p);
        later(3, () -> w.playSound(mob.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 0.6f, 1.6f));
        later(12, () -> {
            if (f.over || !mob.isValid()) {
                return;
            }
            Location at = mob.getLocation().add(dir.clone().multiply(2.0));
            w.playSound(at, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.4f, 0.6f);
            w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.5f, 1.6f);
            Block under = at.clone().add(0, -0.5, 0).getBlock();
            w.spawnParticle(Particle.BLOCK, at.clone().add(0, 0.2, 0), 50, 0.9, 0.1, 0.9, 0,
                    (under.getType().isSolid() ? under.getType() : Material.DIRT).createBlockData());
            w.spawnParticle(Particle.CRIT, at.clone().add(0, 0.4, 0), 25, 0.6, 0.2, 0.6, 0.3);
            double dd = p.getLocation().distance(at);
            if (reach(mob, p, dir, 3.9, 0.5) || dd < 1.6) {
                boolean had = p.isBlocking();
                hit(f, p, mob, had ? 6 : 12, dir.clone().multiply(0.5).setY(0.25));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, 1, false, true));
                if (had) {
                    p.setCooldown(Material.SHIELD, 100);
                    p.clearActiveItem();
                    w.playSound(p.getLocation(), Sound.ITEM_SHIELD_BREAK, 1f, 0.8f);
                }
            } else if (dd < 3.0 && p.isOnGround()) {
                // хвиля по землі зачіпає тих, хто стоїть поруч
                hit(f, p, mob, 4, p.getLocation().toVector().subtract(at.toVector()).setY(0).normalize().multiply(0.5).setY(0.35));
            }
        });
    }

    /** Стріли Лучниці з упередженням: летять туди, де гравець буде, коли стріла долетить. */
    private void arrows(Run run, Fight f, LivingEntity mob, Player p, double[] spread, double speed, double dmg) {
        if (f.over || !mob.isValid() || !p.isOnline()) {
            return;
        }
        Location eye = mob.getEyeLocation();
        Vector to = p.getLocation().add(0, 1.1, 0).toVector().subtract(eye.toVector());
        double ticks = to.length() / speed;
        Vector lead = p.getVelocity().clone().setY(0).multiply(Math.min(20, ticks));
        Vector base = to.add(lead);
        for (double a : spread) {
            Vector v = base.clone().rotateAroundY(Math.toRadians(a)).normalize().multiply(speed);
            v.setY(v.getY() + base.length() * 0.0045);
            Arrow ar = mob.launchProjectile(Arrow.class, v);
            ar.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
            ar.setCritical(true);
            ar.setDamage(dmg * (1 + cfg("round-bonus", 0.15) * (f.round - 1)));
            ar.getPersistentDataContainer().set(keyMob, PersistentDataType.STRING, run.id);
        }
        mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1.2f, 0.75f);
    }

    /** Претендент стоїть на місці, поки б'є (щоб удар не «їхав»). */
    private static void freeze(LivingEntity mob, int ticks) {
        mob.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 5, false, false));
    }

    private static Vector flatDir(LivingEntity mob, Player p) {
        Vector v = p.getLocation().toVector().subtract(mob.getLocation().toVector()).setY(0);
        return v.lengthSquared() < 1e-4 ? mob.getLocation().getDirection().setY(0).normalize() : v.normalize();
    }

    /** Гравець у досяжності удару: не далі dist і в секторі перед ударом (cos кута >= minDot). */
    private static boolean reach(LivingEntity mob, Player p, Vector dir, double dist, double minDot) {
        Vector to = p.getLocation().toVector().subtract(mob.getLocation().toVector());
        if (Math.abs(to.getY()) > 2.5) {
            return false;
        }
        to.setY(0);
        double l = to.length();
        return l <= dist && (l < 0.6 || to.multiply(1 / l).dot(dir) >= minDot);
    }

    private void later(long ticks, Runnable r) {
        Bukkit.getScheduler().runTaskLater(pl, r, Math.max(1, ticks));
    }

    private void hit(Fight f, Player p, LivingEntity mob, double base, Vector push) {
        if (f.over) {
            return;
        }
        f.hitAt = System.currentTimeMillis();
        f.ours = true;
        try {
            p.damage(base * cfg("power.damage", 1.25) * (1 + cfg("round-bonus", 0.15) * (f.round - 1)), mob);
        } finally {
            f.ours = false;
        }
        if (push != null) {
            p.setVelocity(push);
        }
    }

    private void say(Run run, Fight f, String text) {
        for (Player o : run.c.getWorld().getPlayers()) {
            if (o.getLocation().distanceSquared(run.c) < (run.r + 30) * (run.r + 30)) {
                o.sendMessage(pl.text(text));
            }
        }
    }

    /** Претендент чи Валькірія Танцю (для Creatures: ванільну анімацію удару їм не грати). */
    boolean owns(Entity en) {
        return en.getPersistentDataContainer().has(keyMob, PersistentDataType.STRING);
    }

    // ======================= події =======================

    /** Лучниця стріляє лише власними пострілами (з натягом у анімації), ванільний постріл скелета - ні. */
    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!runs.isEmpty() && owns(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    /** У колі сплять зілля, яблука, маяки; наша магія (плагіни) і команди працюють. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEffect(EntityPotionEffectEvent e) {
        if (!(e.getEntity() instanceof Player p) || runs.isEmpty()) {
            return;
        }
        if (e.getAction() != EntityPotionEffectEvent.Action.ADDED && e.getAction() != EntityPotionEffectEvent.Action.CHANGED) {
            return;
        }
        if (fightOf(p.getUniqueId()) == null) {
            return;
        }
        switch (e.getCause()) {
            case POTION_DRINK, POTION_SPLASH, AREA_EFFECT_CLOUD, BEACON, FOOD, CONDUIT, ARROW, TOTEM, DOLPHIN, ILLUSION, PATROL_CAPTAIN -> {
                e.setCancelled(true);
                p.sendActionBar(pl.text("&#ffe08aУ колі це не діє. &7Лише наша магія."));
            }
            default -> {
            }
        }
    }

    /** Ззовні не допомогти й не зашкодити; б'ються лише Обраний і Претендент (з відлуннями). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent e) {
        if (runs.isEmpty()) {
            return;
        }
        Entity victim = e.getEntity();
        Entity src = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager();
        Run rv = runOfMob(victim.getUniqueId());
        if (rv != null) {
            if (!(src.getUniqueId().equals(rv.fight.player))) {
                e.setCancelled(true);
                if (src instanceof Player o) {
                    o.sendActionBar(pl.text("&#ffe08aЦе не твій бій."));
                }
                return;
            }
            Fight f = rv.fight;
            if (victim.getUniqueId().equals(f.mob) && !(e.getDamager() instanceof Projectile)) {
                long t = System.currentTimeMillis();
                f.taken = t - f.takenAt < 2500 ? f.taken + 1 : 1;
                f.takenAt = t;
            }
            // щит Хускарла й Відступниці тримає удари спереду; сокира вибиває
            if ((f.kind == Kind.HUSKARL || f.kind == Kind.RENEGADE) && victim.getUniqueId().equals(f.mob)
                    && victim instanceof LivingEntity le && src instanceof Player p) {
                long now = System.currentTimeMillis();
                if (now < f.shieldOffUntil || !front(le, p.getLocation())) {
                    return;
                }
                ItemStack hand = p.getInventory().getItemInMainHand();
                boolean axe = hand.getType().name().endsWith("_AXE");
                if (axe && !(e.getDamager() instanceof Projectile)) {
                    f.shieldOffUntil = now + 4000;
                    le.getWorld().playSound(le.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.2f, 0.9f);
                    p.sendActionBar(pl.text("&#ffe08aЩит вибито! &74 с"));
                    return;
                }
                double chance = now < f.wallUntil ? 0.75 : f.kind == Kind.HUSKARL ? 0.4 : 0.35;
                if (e.getDamager() instanceof Projectile || ThreadLocalRandom.current().nextDouble() < chance) {
                    e.setCancelled(true);
                    f.taken = 0;
                    if (f.kind == Kind.RENEGADE) {
                        f.a1 = 0; // прийняла на щит - одразу відповідає випадом
                    }
                    cr.animate(le, "block");
                    le.getWorld().playSound(le.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.2f, 1f);
                    if (e.getDamager() instanceof Projectile pr) {
                        pr.remove();
                    }
                }
            }
            return;
        }
        if (victim instanceof Player p) {
            Fight f = fightOf(p.getUniqueId());
            if (f != null) {
                Run r = runOfMob(f.mob);
                boolean ours = src.getUniqueId().equals(f.mob) || f.echoes.contains(src.getUniqueId())
                        || (r != null && r.id.equals(e.getDamager().getPersistentDataContainer().get(keyMob, PersistentDataType.STRING)));
                if (!ours && (src instanceof Player || src instanceof LivingEntity)) {
                    e.setCancelled(true);
                    return;
                }
                if (ours && src.getUniqueId().equals(f.mob) && e.getDamager() == src && !f.ours) {
                    // ванільний удар Претендента: у Скальда лишається (з анімацією), решта б'є лише своїми ударами
                    if (f.kind == Kind.SKALD) {
                        cr.animate(src, "attack");
                    } else {
                        e.setCancelled(true);
                        return;
                    }
                }
                if (ours) {
                    f.hitAt = System.currentTimeMillis();
                }
            }
        }
    }

    private static boolean front(LivingEntity who, Location of) {
        Vector look = who.getLocation().getDirection().setY(0);
        Vector to = of.toVector().subtract(who.getLocation().toVector()).setY(0);
        if (look.lengthSquared() < 1e-4 || to.lengthSquared() < 1e-4) {
            return true;
        }
        return look.normalize().dot(to.normalize()) >= 0.35;
    }

    /** Обраний не гине: Валькірії забирають його з кола на точку відродження. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onLethal(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p) || runs.isEmpty()) {
            return;
        }
        Fight f = fightOf(p.getUniqueId());
        if (f == null || e.getFinalDamage() < p.getHealth()) {
            return;
        }
        Run run = null;
        for (Run r : runs) {
            if (r.fight == f) {
                run = r;
            }
        }
        if (run == null) {
            return;
        }
        e.setCancelled(true);
        AttributeInstance mx = p.getAttribute(Attribute.MAX_HEALTH);
        p.setHealth(Math.min(mx == null ? 20 : mx.getValue(), 6));
        p.setFireTicks(0);
        lose(run, f, "defeat");
        Location home = p.getRespawnLocation();
        if (home == null) {
            home = p.getWorld().getSpawnLocation();
        }
        p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 40, 0.4, 1.2, 0.4, 0.05);
        p.teleport(home);
        p.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, (int) (cfg("taken-weakness-seconds", 120) * 20), 0));
        p.showTitle(Title.title(pl.text("&#ffe08aТебе забрали з кола"), pl.text("&7Вальгалла почекає. Повертайся сильнішим.")));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (runs.isEmpty()) {
            return;
        }
        Run r = runOfMob(e.getEntity().getUniqueId());
        if (r == null || r.fight == null) {
            return;
        }
        if (e.getTarget() == null || !e.getTarget().getUniqueId().equals(r.fight.player) || System.currentTimeMillis() < r.fight.startAt) {
            e.setCancelled(true);
        } else {
            e.setCancelled(false);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        Run r = runOfMob(e.getEntity().getUniqueId());
        if (r == null) {
            return;
        }
        Fight f = r.fight;
        e.getDrops().clear();
        e.setDroppedExp(0);
        if (f.echoes.remove(e.getEntity().getUniqueId())) {
            return;
        }
        Player k = e.getEntity().getKiller();
        World w = e.getEntity().getWorld();
        w.spawnParticle(Particle.END_ROD, e.getEntity().getLocation().add(0, 1, 0), 100, 0.5, 2, 0.5, 0.08);
        w.playSound(e.getEntity().getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.2f, 1.2f);
        if (k != null && k.getUniqueId().equals(f.player)) {
            e.setDroppedExp(40 + 15 * f.round);
            endFight(r, f, true, true);
        } else {
            endFight(r, f, null, true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Fight f = fightOf(e.getPlayer().getUniqueId());
        if (f == null) {
            return;
        }
        for (Run r : new ArrayList<>(runs)) {
            if (r.fight == f) {
                // ефекти повертаємо зараз, поки гравець ще тут
                lose(r, f, "quit");
            }
        }
    }

    /** Після перезапуску: Валькірії й Претенденти без живого Танцю прибираються. */
    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            String id = en.getPersistentDataContainer().get(keyMob, PersistentDataType.STRING);
            if (id == null) {
                continue;
            }
            boolean alive = false;
            for (Run r : runs) {
                alive |= r.id.equals(id);
            }
            if (!alive) {
                cr.decor.drop(en);
            }
        }
    }

    // ======================= автозапуск =======================

    private void tickAuto() {
        if (!pl.getConfig().getBoolean("dance.auto.enabled", true) || arenas.isEmpty()) {
            return;
        }
        for (Run r : runs) {
            if (!r.single) {
                return;
            }
        }
        if (Bukkit.getOnlinePlayers().size() < cfg("auto.min-players", 2)) {
            return;
        }
        if (ThreadLocalRandom.current().nextDouble() * 100 >= cfg("auto.chance-percent", 6)) {
            return;
        }
        long now = System.currentTimeMillis();
        List<Arena> ok = new ArrayList<>();
        for (Arena a : arenas.values()) {
            Long last = arenaRest.get(a.name());
            if (a.center() != null && (last == null || now - last > cfg("auto.rest-minutes", 120) * 60000)) {
                ok.add(a);
            }
        }
        if (ok.isEmpty()) {
            return;
        }
        Arena a = ok.get(ThreadLocalRandom.current().nextInt(ok.size()));
        Run r = begin(a.center(), a.r(), a.name().replace('_', ' '));
        r.title = a.name();
    }

    // ======================= команди =======================

    private Run nearest(Player p) {
        Run best = null;
        double bd = Double.MAX_VALUE;
        for (Run r : runs) {
            if (r.c.getWorld() != p.getWorld()) {
                continue;
            }
            double d = flat(p.getLocation(), r.c);
            if (d < bd) {
                bd = d;
                best = r;
            }
        }
        return best;
    }

    private static int intArg(String[] a, int i, int def) {
        try {
            return a.length > i ? Integer.parseInt(a[i]) : def;
        } catch (NumberFormatException ex) {
            return def;
        }
    }

    private static final String KINDS = "хускарл, лучниця, берсерк, відступниця, скальд";

    boolean command(CommandSender s, String[] a) {
        String act = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "";
        Player me = s instanceof Player p ? p : null;
        switch (act) {
            case "start" -> {
                if (a.length > 2 && arenas.containsKey(a[2])) {
                    Arena ar = arenas.get(a[2]);
                    if (ar.center() == null) {
                        s.sendMessage("§cСвіт арени не завантажений.");
                        return true;
                    }
                    begin(ar.center(), ar.r(), ar.name().replace('_', ' ')).title = ar.name();
                    s.sendMessage("§aТанець почався над ареною " + ar.name() + ".");
                    return true;
                }
                if (me == null) {
                    s.sendMessage("§e/mizkoprav dance start <арена>");
                    return true;
                }
                begin(me.getLocation(), cfg("radius", 16), "");
                s.sendMessage("§aТанець почався тут. Коло відкриється за 8 с.");
            }
            case "stop" -> {
                if (runs.isEmpty()) {
                    s.sendMessage("§7Зараз немає Танцю.");
                    return true;
                }
                Run r = me != null ? nearest(me) : runs.get(0);
                if (r.fight != null) {
                    endFight(r, r.fight, null, false);
                }
                finish(r, true);
                s.sendMessage("§aТанець зупинено.");
            }
            case "trial" -> {
                if (me == null) {
                    s.sendMessage("Тільки з гри.");
                    return true;
                }
                Kind k = a.length > 2 ? Kind.of(a[2]) : Kind.values()[ThreadLocalRandom.current().nextInt(Kind.values().length)];
                if (k == null) {
                    s.sendMessage("§cНемає такого Претендента. Є: " + KINDS);
                    return true;
                }
                if (fightOf(me.getUniqueId()) != null) {
                    s.sendMessage("§cТи вже в колі.");
                    return true;
                }
                if (!fair(me)) {
                    s.sendMessage("§cПеремкнись у режим виживання: у творчому Претендент тебе не бачить.");
                    return true;
                }
                trial(me, k, Math.max(1, intArg(a, 3, 1)));
                s.sendMessage("§aВипробування тут: " + strip(k.name) + ", раунд " + Math.max(1, intArg(a, 3, 1)) + ".");
            }
            case "spawn", "next" -> {
                Kind k = a.length > 2 ? Kind.of(a[2]) : null;
                if (k == null) {
                    s.sendMessage("§e/mizkoprav dance spawn <претендент> §7- у найближчому колі: якщо бій іде, Претендента замінить цей; якщо коло чекає - вийде наступним. Є: " + KINDS);
                    return true;
                }
                Run r = me != null ? nearest(me) : runs.isEmpty() ? null : runs.get(0);
                if (r == null) {
                    s.sendMessage("§cНемає активного Танцю. Для одного бою тут: §f/mizkoprav dance trial " + a[2]);
                    return true;
                }
                if (r.fight != null && !r.fight.over) {
                    Entity old = Bukkit.getEntity(r.fight.mob);
                    if (old != null) {
                        old.remove();
                    }
                    r.fight.kind = k;
                    r.fight.rage = false;
                    if (r.fight.bar != null) {
                        r.fight.bar.name(pl.text(k.name + " &7· раунд " + r.fight.round));
                    }
                    spawnContender(r, r.fight);
                    s.sendMessage("§aУ колі тепер: " + strip(k.name));
                } else {
                    r.forced = k;
                    s.sendMessage("§aНаступним вийде: " + strip(k.name));
                }
            }
            case "pass" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : me;
                if (t == null) {
                    s.sendMessage("§cГравця не знайдено.");
                    return true;
                }
                PersistentDataContainer pdc = t.getPersistentDataContainer();
                if (pdc.has(keyPass, PersistentDataType.BYTE)) {
                    pdc.remove(keyPass);
                    s.sendMessage("§aПропуск знято з " + t.getName() + ": знову один бій за Танець і Благословення раз на добу.");
                } else {
                    pdc.set(keyPass, PersistentDataType.BYTE, (byte) 1);
                    s.sendMessage("§aПропуск видано " + t.getName() + ": можна битися раунд за раундом без обмежень,"
                            + " Благословення - за кожну перемогу. Зняти: §f/mizkoprav dance pass " + t.getName());
                }
            }
            case "bless" -> {
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : me;
                if (t == null) {
                    s.sendMessage("§cГравця не знайдено.");
                    return true;
                }
                int min = Math.max(0, intArg(a, 3, (int) cfg("blessing.minutes", 120)));
                if (min == 0) {
                    unbless(t);
                    s.sendMessage("§aБлагословення знято з " + t.getName());
                } else {
                    bless(t, min * 60000L);
                    s.sendMessage("§aБлагословення Битви для " + t.getName() + " на " + min + " хв.");
                }
            }
            case "arena" -> {
                String op = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : "list";
                if (op.equals("add") && me != null && a.length > 3) {
                    double r = a.length > 4 ? Math.max(6, Math.min(48, intArg(a, 4, 16))) : cfg("radius", 16);
                    Location l = me.getLocation();
                    arenas.put(a[3], new Arena(a[3], l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), r));
                    saveArenas();
                    s.sendMessage("§aАрену " + a[3] + " поставлено тут, коло " + (int) r + ".");
                } else if (op.equals("remove") && a.length > 3) {
                    s.sendMessage(arenas.remove(a[3]) != null ? "§aАрену прибрано." : "§cНемає такої арени.");
                    saveArenas();
                } else {
                    s.sendMessage("§eАрени Танцю: " + (arenas.isEmpty() ? "§7немає" : ""));
                    for (Arena ar : arenas.values()) {
                        s.sendMessage("§7- §f" + ar.name() + " §7" + ar.world() + " " + (int) ar.x() + " " + (int) ar.y() + " " + (int) ar.z() + ", коло " + (int) ar.r());
                    }
                    s.sendMessage("§7Додати: §f/mizkoprav dance arena add <назва> [радіус]§7, прибрати: §f/mizkoprav dance arena remove <назва>");
                }
            }
            case "status" -> {
                s.sendMessage("§eТанців зараз: " + runs.size());
                for (Run r : runs) {
                    s.sendMessage("§7- " + (r.single ? "випробування" : "Танець") + " " + (int) r.c.getX() + " " + (int) r.c.getY() + " " + (int) r.c.getZ()
                            + ", раунд " + r.round + (r.fight != null ? ", б'ється " + r.fight.playerName + " з " + strip(r.fight.kind.name) : ", коло вільне")
                            + (r.single ? "" : ", лишилось " + Math.max(0, (r.endAt - System.currentTimeMillis()) / 60000) + " хв"));
                }
                if (me != null) {
                    long left = blessLeft(me);
                    s.sendMessage("§7Твоє Благословення: " + (left > 0 ? left / 60000 + " хв" : "немає") + ", пропуск: " + (passOf(me) ? "так" : "ні"));
                }
            }
            default -> {
                s.sendMessage("§e/mizkoprav dance start [арена] §7- почати Танець Валькірій (над ареною або тут)");
                s.sendMessage("§e/mizkoprav dance stop §7- зупинити найближчий Танець");
                s.sendMessage("§e/mizkoprav dance trial [претендент] [раунд] §7- одне випробування просто тут, на собі");
                s.sendMessage("§e/mizkoprav dance spawn <претендент> §7- у найближчому колі: замінити Претендента або вибрати наступного");
                s.sendMessage("§e/mizkoprav dance pass [гравець] §7- пропуск: битися без обмежень (вкл/викл)");
                s.sendMessage("§e/mizkoprav dance bless [гравець] [хвилин] §7- Благословення Битви вручну (0 - зняти)");
                s.sendMessage("§e/mizkoprav dance arena add|remove|list §7- арени для автозапуску");
                s.sendMessage("§e/mizkoprav dance status §7- що зараз відбувається");
                s.sendMessage("§7Претенденти: " + KINDS);
            }
        }
        return true;
    }

    List<String> tab(String[] a) {
        if (a.length == 2) {
            return filter(List.of("start", "stop", "trial", "spawn", "pass", "bless", "arena", "status"), a[1]);
        }
        String act = a[1].toLowerCase(Locale.ROOT);
        if (a.length == 3 && (act.equals("trial") || act.equals("spawn") || act.equals("next"))) {
            return filter(List.of("хускарл", "лучниця", "берсерк", "відступниця", "скальд"), a[2]);
        }
        if (a.length == 3 && act.equals("start")) {
            return filter(new ArrayList<>(arenas.keySet()), a[2]);
        }
        if (a.length == 3 && act.equals("arena")) {
            return filter(List.of("add", "remove", "list"), a[2]);
        }
        if (a.length == 4 && act.equals("arena") && a[2].equalsIgnoreCase("remove")) {
            return filter(new ArrayList<>(arenas.keySet()), a[3]);
        }
        if (a.length == 3 && (act.equals("pass") || act.equals("bless"))) {
            return filter(Bukkit.getOnlinePlayers().stream().map(Player::getName).toList(), a[2]);
        }
        return List.of();
    }

    private static String strip(String s) {
        return s.replaceAll("&#[0-9a-fA-F]{6}|&[0-9a-fk-orA-FK-OR]", "");
    }

    private static List<String> filter(List<String> l, String pre) {
        return l.stream().filter(x -> x.toLowerCase(Locale.ROOT).startsWith(pre.toLowerCase(Locale.ROOT))).toList();
    }
}
