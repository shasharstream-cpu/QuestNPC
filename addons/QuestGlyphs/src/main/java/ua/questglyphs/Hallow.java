package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Посилення заклинань.
 * <p>
 * 1) Гліфи у фокусі мага. Гліф зброї спрацьовує, коли заклинання влучає у ворога, гліф броні - захищає мага одразу після касту.
 * Кожне спрацювання бере енергію з аметистів (ціна Потоку, flows.&lt;id&gt;.cost × focus-glyphs.cost-mul). Немає енергії - гліф мовчить.
 * <p>
 * 2) Освячення сувою трофеєм на Ритуальному Вівтарі: сувій + трофей, ПКМ стилусом. Освячення має заряди (один каст - один заряд),
 * на сувої не більше двох різних освячень; той самий трофей ще раз - поновлює заряди.
 */
final class Hallow implements Listener {
    /** Трофеї, якими можна освятити сувій. */
    static final List<Comp> TROPHIES = List.of(Comp.LADY_ROSE, Comp.LOST_LANTERN, Comp.VALK_FEATHER, Comp.STORM_CLOUD);

    /** Що діє на влучання поточного касту гравця. */
    private static final class Ctx {
        final List<Gear.Slot> weapon = new ArrayList<>();
        final Map<Comp, Integer> hallow = new EnumMap<>(Comp.class);
        final long until;
        final Map<UUID, Long> lastHit = new HashMap<>();

        Ctx(long until) {
            this.until = until;
        }
    }

    private final Magic m;
    private final Map<UUID, Ctx> ctx = new HashMap<>();
    /** Луна в фокусі: до цього часу частина шкоди повертається нападнику. */
    private final Map<UUID, double[]> echo = new HashMap<>();
    /** Час у фокусі: наступний каст набирається швидше (множник). */
    private final Map<UUID, Double> fast = new HashMap<>();
    private final Map<String, Long> cd = new HashMap<>();
    /** Хто зараз завдає шкоди заклинанням (через zap) і чи вона пройшла. */
    private Player zapping;
    private boolean landed;

    Hallow(Magic m) {
        this.m = m;
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = m.getConfig().getConfigurationSection("hallow");
        return s != null ? s : m.getConfig().createSection("hallow");
    }

    int maxCharges() {
        return Math.max(1, cfg().getInt("charges", 10));
    }

    int maxPerScroll() {
        return Math.max(1, cfg().getInt("max-per-scroll", 2));
    }

    static String title(Comp c) {
        return switch (c) {
            case LADY_ROSE -> "Терен";
            case LOST_LANTERN -> "Іній";
            case VALK_FEATHER -> "Сонячне вістря";
            case STORM_CLOUD -> "Відлуння";
            default -> c.title;
        };
    }

    static String describe(Comp c) {
        return switch (c) {
            case LADY_ROSE -> "ціль кровить шипами й пригальмовує";
            case LOST_LANTERN -> "ціль сковує холод";
            case VALK_FEATHER -> "+25% шкоди, нежиті +50%, ціль світиться";
            case STORM_CLOUD -> "шанс, що удар відлунає ще раз";
            default -> "";
        };
    }

    /** Що робить гліф, вставлений у фокус. */
    static String focusDescribe(Flow f, int lvl) {
        String p = f.weapon ? "влучання заклинанням: " : "після касту: ";
        return p + switch (f) {
            case ENTROPY -> "+" + Flow.f(f.v(lvl)) + "% шкоди.";
            case PROGRESSION -> "лікує " + Flow.f(f.v(lvl)) + "% завданої шкоди.";
            case GRAVITY -> "притягує ціль до мага" + (lvl >= 2 ? " і сповільнює" : "") + ".";
            case REGRESSION -> "іссушення на " + Flow.f(f.v(lvl)) + " с.";
            case STORM -> Flow.f(f.v(lvl)) + "% шанс блискавки в ціль.";
            case FROST -> "сповільнення " + (lvl >= 2 ? "II" : "I") + " на " + Flow.f(f.v(lvl)) + " с" + (lvl >= 3 ? ", промерзання" : "") + ".";
            case GLIDE -> "маг пришвидшується.";
            case JOURNEY -> Flow.f(f.v(lvl)) + "% шанс відскочити від близької цілі.";
            case ADHESION -> "опір шкоді на " + (2 + lvl) + " с.";
            case DETONATION -> "вогняне кільце довкола мага.";
            case IMPULSE -> "хвиля відкидає ворогів поруч.";
            case ECHO -> "наступний удар по магу (6 с) повертає " + (int) Math.round(100 * (0.15 + 0.1 * lvl)) + "% шкоди.";
            case LIGHTNESS -> "повільне падіння і швидкість.";
            case CURRENT -> "дихання під водою" + (lvl >= 2 ? " і грація дельфіна" : "") + ".";
            case LIGHT -> "поглинання " + lvl + " рів. на 8 с.";
            case SHADOW -> "невидимість на " + (1 + lvl) + " с.";
            case TIME -> "наступне заклинання набирається на " + Flow.f(f.v(lvl)) + "% швидше.";
        } + " Енергія: " + Flow.f(f.cost()) + ".";
    }

    // ================================================================== каст

    /** Множник часу набору касту (гліф Час у фокусі після попереднього касту). */
    double castMul(Player p) {
        Double f = fast.get(p.getUniqueId());
        return f == null ? 1.0 : f;
    }

    /** Викликається перед випуском заклинання. */
    void begin(Player p, ItemStack focusItem, ItemStack parch) {
        fast.remove(p.getUniqueId());
        if (m.guides != null) {
            m.guides.mark(p, "did:cast");
        }
        Ctx c = new Ctx(System.currentTimeMillis() + (long) (cfg().getDouble("window-seconds", 10) * 1000));
        List<Gear.Slot> glyphs = m.plugin.gear.focusGlyphs(focusItem);
        for (Gear.Slot g : glyphs) {
            if (g.flow().weapon) {
                c.weapon.add(g);
            }
        }
        if (parch != null && m.items.is(parch, "parchment")) {
            Map<Comp, Integer> h = m.items.hallowOf(parch);
            if (!h.isEmpty()) {
                Map<Comp, Integer> left = new LinkedHashMap<>();
                for (Map.Entry<Comp, Integer> en : h.entrySet()) {
                    c.hallow.put(en.getKey(), 1);
                    left.put(en.getKey(), en.getValue() - 1);
                }
                m.items.writeHallow(parch, left);
                p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1.3, 0), 14, 0.4, 0.5, 0.4, 0,
                        new Particle.DustOptions(Color.fromRGB(0xFFE08A), 1.1f));
                for (Map.Entry<Comp, Integer> en : left.entrySet()) {
                    if (en.getValue() <= 0) {
                        m.actionbar(p, "&7Освячення &f" + title(en.getKey()) + " &7вичерпалось.");
                    }
                }
            }
        }
        ctx.put(p.getUniqueId(), c);
        for (Gear.Slot g : glyphs) {
            if (!g.flow().weapon) {
                guard(p, g);
            }
        }
    }

    private boolean pay(Player p, Flow f) {
        double cost = f.cost() * Math.max(0, cfg().getDouble("glyph-cost-mul", 1.0));
        return m.plugin.energy.consume(p, cost);
    }

    private boolean ready(Player p, String key, double seconds) {
        String k = p.getUniqueId() + ":" + key;
        long now = System.currentTimeMillis();
        Long t = cd.get(k);
        if (t != null && t > now) {
            return false;
        }
        cd.put(k, now + (long) (seconds * 1000));
        return true;
    }

    /** Гліф броні у фокусі: захист мага після касту. */
    private void guard(Player p, Gear.Slot g) {
        Flow f = g.flow();
        int lvl = g.lvl();
        if (!ready(p, "g_" + f.id, cfg().getDouble("guard-cooldown", 6)) || !pay(p, f)) {
            return;
        }
        Location at = p.getLocation().add(0, 1, 0);
        switch (f) {
            case ADHESION -> p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 20 * (2 + lvl), lvl >= 3 ? 1 : 0, false, true));
            case DETONATION -> {
                for (Entity e : p.getNearbyEntities(3 + lvl * 0.5, 2, 3 + lvl * 0.5)) {
                    if (e instanceof LivingEntity le && m.effects.hostile(p, le)) {
                        zapRaw(le, 1.5 + lvl, p);
                        le.setFireTicks(Math.max(le.getFireTicks(), 40 + 20 * lvl));
                    }
                }
                p.getWorld().spawnParticle(Particle.FLAME, at, 40, 1.5, 0.2, 1.5, 0.05);
                p.getWorld().playSound(at, Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.2f);
            }
            case IMPULSE -> {
                for (Entity e : p.getNearbyEntities(3.5, 2, 3.5)) {
                    if (e instanceof LivingEntity le && m.effects.hostile(p, le)) {
                        Vector v = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                        if (v.lengthSquared() > 0.01) {
                            le.setVelocity(v.normalize().multiply(0.9 + 0.2 * lvl).setY(0.35));
                        }
                    }
                }
                p.getWorld().spawnParticle(Particle.SWEEP_ATTACK, at, 6, 1, 0.2, 1, 0);
                p.getWorld().playSound(at, Sound.ENTITY_BREEZE_WIND_BURST, 0.6f, 1.1f);
            }
            case ECHO -> echo.put(p.getUniqueId(), new double[]{System.currentTimeMillis() + 6000, 0.15 + 0.1 * lvl});
            case LIGHTNESS -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 20 * (2 + lvl), 0, false, true));
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 20 * 3, lvl >= 3 ? 1 : 0, false, true));
            }
            case CURRENT -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 20 * 10 * lvl, 0, false, true));
                if (lvl >= 2) {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 20 * 5, 0, false, true));
                }
            }
            case LIGHT -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 20 * 8, lvl - 1, false, true));
                p.getWorld().spawnParticle(Particle.END_ROD, at, 12, 0.4, 0.6, 0.4, 0.02);
            }
            case SHADOW -> p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 20 * (1 + lvl), 0, false, true));
            case TIME -> fast.put(p.getUniqueId(), Math.max(0.3, 1.0 - f.v(lvl) / 100.0));
            default -> { }
        }
    }

    // ================================================================== влучання

    /**
     * Шкода від заклинання: тут додаються Ентропія, Сонячне вістря, а після влучання - решта ефектів.
     * Ефекти лише тоді, коли шкода справді пройшла (PvP-захист, творчий режим і т.п. її скасовують).
     */
    void zap(LivingEntity le, double dmg, Player p) {
        Ctx c = ctx.get(p.getUniqueId());
        if (c != null && c.until < System.currentTimeMillis()) {
            ctx.remove(p.getUniqueId());
            c = null;
        }
        if (c == null || zapping != null) {
            le.damage(dmg, p);
            return;
        }
        long now = System.currentTimeMillis();
        Long last = c.lastHit.get(le.getUniqueId());
        boolean fresh = last == null || now - last >= (long) (cfg().getDouble("per-target-seconds", 0.6) * 1000);
        double mul = 1.0;
        List<Gear.Slot> paid = new ArrayList<>();
        if (fresh) {
            for (Gear.Slot g : c.weapon) {
                if (pay(p, g.flow())) {
                    paid.add(g);
                    if (g.flow() == Flow.ENTROPY) {
                        mul += g.flow().v(g.lvl()) / 100.0;
                    }
                }
            }
            if (c.hallow.containsKey(Comp.VALK_FEATHER)) {
                mul += Effects.undead(le) ? 0.5 : 0.25;
            }
        }
        double before = le.getHealth();
        zapping = p;
        landed = false;
        try {
            le.damage(dmg * mul, p);
        } finally {
            zapping = null;
        }
        if (!landed || !fresh) {
            return;
        }
        c.lastHit.put(le.getUniqueId(), now);
        double dealt = Math.max(0, before - (le.isDead() ? 0 : le.getHealth()));
        for (Gear.Slot g : paid) {
            onHit(p, le, g, dealt);
        }
        for (Comp t : c.hallow.keySet()) {
            hallowHit(p, le, t, dmg);
        }
    }

    /** Шкода без ефектів (щоб гліфи не спрацьовували самі від себе). */
    private void zapRaw(LivingEntity le, double dmg, Player p) {
        Player was = zapping;
        zapping = p;
        try {
            le.damage(dmg, p);
        } finally {
            zapping = was;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onZap(EntityDamageByEntityEvent e) {
        if (zapping != null && e.getDamager() == zapping && !e.isCancelled()) {
            landed = true;
        }
    }

    private void onHit(Player p, LivingEntity le, Gear.Slot g, double dealt) {
        Flow f = g.flow();
        int lvl = g.lvl();
        Location at = le.getLocation().add(0, 1, 0);
        switch (f) {
            case PROGRESSION -> {
                double max = p.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                p.setHealth(Math.min(max, p.getHealth() + dealt * f.v(lvl) / 100.0));
            }
            case GRAVITY -> {
                Vector v = p.getLocation().toVector().subtract(le.getLocation().toVector()).setY(0);
                if (v.lengthSquared() > 4) {
                    le.setVelocity(le.getVelocity().add(v.normalize().multiply(f.v(lvl)).setY(0.2)));
                }
                if (lvl >= 2) {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 0, false, true));
                }
            }
            case REGRESSION -> le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, (int) (20 * f.v(lvl)), 0, false, true));
            case STORM -> {
                if (ThreadLocalRandom.current().nextDouble(100) < f.v(lvl)) {
                    le.getWorld().strikeLightningEffect(le.getLocation());
                    Bukkit.getScheduler().runTask(m.plugin, () -> {
                        if (le.isValid() && !le.isDead()) {
                            zapRaw(le, f.x("damage", lvl, 4, 5, 6), p);
                        }
                    });
                }
            }
            case FROST -> {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (20 * f.v(lvl)), lvl >= 2 ? 1 : 0, false, true));
                if (lvl >= 3) {
                    le.setFreezeTicks(Math.max(le.getFreezeTicks(), 160));
                }
                le.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 8, 0.3, 0.4, 0.3, 0.02);
            }
            case GLIDE -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, (int) (20 * (1 + f.v(lvl) / 10.0)), 0, false, true));
            case JOURNEY -> {
                if (ThreadLocalRandom.current().nextDouble(100) < f.v(lvl) && p.getLocation().distanceSquared(le.getLocation()) < 25) {
                    // ривок мага геть від цілі
                    Vector v = p.getLocation().toVector().subtract(le.getLocation().toVector()).setY(0);
                    if (v.lengthSquared() > 0.01) {
                        p.setVelocity(v.normalize().multiply(1.3).setY(0.35));
                        p.getWorld().spawnParticle(Particle.PORTAL, p.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.3);
                    }
                }
            }
            default -> { }
        }
    }

    private void hallowHit(Player p, LivingEntity le, Comp t, double dmg) {
        Location at = le.getLocation().add(0, 1, 0);
        switch (t) {
            case LADY_ROSE -> {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 0, false, true));
                le.getWorld().spawnParticle(Particle.DUST, at, 14, 0.3, 0.5, 0.3, 0,
                        new Particle.DustOptions(Color.fromRGB(0xD0203A), 1.0f));
                for (int i = 1; i <= 3; i++) {
                    Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                        if (le.isValid() && !le.isDead() && p.isOnline()) {
                            zapRaw(le, cfg().getDouble("thorn-damage", 1.0), p);
                            le.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, le.getLocation().add(0, 1, 0), 2, 0.2, 0.3, 0.2, 0);
                        }
                    }, 20L * i);
                }
            }
            case LOST_LANTERN -> {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1, false, true));
                le.setFreezeTicks(Math.max(le.getFreezeTicks(), 160));
                le.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 16, 0.3, 0.5, 0.3, 0.02);
            }
            case VALK_FEATHER -> {
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, false, false));
                le.getWorld().spawnParticle(Particle.END_ROD, at, 6, 0.2, 0.4, 0.2, 0.02);
            }
            case STORM_CLOUD -> {
                if (ThreadLocalRandom.current().nextDouble(100) < cfg().getDouble("echo-chance", 35)) {
                    Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                        if (le.isValid() && !le.isDead() && p.isOnline()) {
                            zapRaw(le, dmg * 0.5, p);
                            le.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, le.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.15);
                            le.getWorld().playSound(le.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.6f);
                        }
                    }, 12L);
                }
            }
            default -> { }
        }
    }

    /** Луна у фокусі: частина шкоди повертається тому, хто вдарив мага. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEchoHurt(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        double[] st = echo.get(p.getUniqueId());
        if (st == null || st[0] < System.currentTimeMillis()) {
            return;
        }
        Entity src = e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager();
        if (src instanceof LivingEntity le && src != p && m.effects.hostile(p, le)) {
            echo.remove(p.getUniqueId());
            double back = e.getFinalDamage() * st[1];
            Bukkit.getScheduler().runTask(m.plugin, () -> {
                if (le.isValid() && !le.isDead()) {
                    zapRaw(le, back, p);
                    le.getWorld().spawnParticle(Particle.SONIC_BOOM, le.getLocation().add(0, 1, 0), 1);
                }
            });
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        ctx.remove(id);
        echo.remove(id);
        fast.remove(id);
        cd.keySet().removeIf(k -> k.startsWith(id + ":"));
    }

    // ================================================================== освячення на вівтарі

    /**
     * На вівтарі рівно один сувій і трофеї з переліку TROPHIES (по одному кожного). Повертає null, якщо це не освячення;
     * інакше текст помилки або "" - успіх (сувій уже освячено, лишається забрати його).
     */
    String consecrate(Player p, List<ItemStack> on, ItemStack[] out) {
        ItemStack scroll = null;
        List<Comp> trophies = new ArrayList<>();
        for (ItemStack it : on) {
            if (m.items.is(it, "parchment")) {
                if (scroll != null || it.getAmount() != 1) {
                    return scroll == null ? null : "&cНа вівтарі має бути лише один сувій.";
                }
                scroll = it;
                continue;
            }
            Comp c = m.items.compOf(it);
            if (c == null || !TROPHIES.contains(c)) {
                return null;
            }
            for (int i = 0; i < it.getAmount(); i++) {
                trophies.add(c);
            }
        }
        if (scroll == null || trophies.isEmpty()) {
            return null;
        }
        if (m.items.parchmentSigils(scroll).isEmpty()) {
            return "&cОсвячується сувій із вписаними сигілами, а не чистий пергамент.";
        }
        Map<Comp, Integer> h = m.items.hallowOf(scroll);
        java.util.Set<Comp> uniq = new java.util.LinkedHashSet<>(trophies);
        if (uniq.size() != trophies.size()) {
            return "&cКожен трофей кладеться лише один: те саме освячення двічі не ляже.";
        }
        Map<Comp, Integer> next = new LinkedHashMap<>(h);
        for (Comp c : uniq) {
            next.put(c, maxCharges());
        }
        if (next.size() > maxPerScroll()) {
            return "&cНа сувої вміщується не більше " + maxPerScroll() + " освячень.";
        }
        ItemStack res = scroll.clone();
        m.items.writeHallow(res, next);
        out[0] = res;
        return "";
    }

    double consecrateEnergy() {
        return Math.max(0, cfg().getDouble("energy", 10));
    }
}
