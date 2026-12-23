package ua.questglyphs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Zoglin;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Ефекти заклинань: граматика сигілів, іменні заклинання й призови. Чорнові числа - тут. */
final class Effects implements Listener {
    private final Magic pl;
    private final NamespacedKey summonKey;
    /** Барʼєр: скільки шкоди ще поглине і до коли; чи морозить нападника (комбінація). */
    private final Map<UUID, double[]> barriers = new HashMap<>();
    private final Set<UUID> frostBarrier = new HashSet<>();
    private final Map<UUID, BukkitRunnable> lights = new HashMap<>();
    /** Хагалаз на бафі: до коли нападники отримують відкидання й шкоду. */
    private final Map<UUID, Long> thorns = new HashMap<>();
    private NamespacedKey rendKey;
    private NamespacedKey elKey;

    Effects(Magic pl) {
        this.pl = pl;
        this.summonKey = new NamespacedKey(pl.plugin, "magic_summon");
        this.rendKey = new NamespacedKey(pl.plugin, "magic_rend");
        this.elKey = new NamespacedKey(pl.plugin, "magic_el");
    }

    void stop() {
        for (BukkitRunnable r : lights.values()) {
            r.cancel();
        }
        lights.clear();
        for (World w : Bukkit.getWorlds()) {
            for (LivingEntity g : w.getEntitiesByClass(LivingEntity.class)) {
                if (g.getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)) {
                    g.remove();
                }
            }
        }
    }

    /** Мідний Кинджал: бонус до блискавки за стадією окислення. */
    private double copper(Player p, Focus focus) {
        return focus == Focus.COPPER ? pl.perks.lightningMul(p) : 1.0;
    }

    /** Кремнієвий Ніж послаблює все, крім призову. */
    private static double nerf(Focus focus) {
        return focus == Focus.FLINT ? 0.8 : 1.0;
    }

    /** Каст заклинання, складеного з сигілів пергаменту. */
    void cast(Player p, Incant inc, Focus focus) {
        if (inc.named() != null) {
            castOne(p, inc.named(), focus);
            return;
        }
        if (focus != Focus.SILENCE) {
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.7f, 1.2f);
        }
        if (inc.wild()) {
            int i = 0;
            for (Sigil g : inc.sigils()) {
                if (g.role != Sigil.Role.ELEMENT) {
                    continue;
                }
                Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                    if (p.isOnline() && !p.isDead()) {
                        generic(p, g, null, java.util.EnumSet.noneOf(Sigil.class), focus, focus == Focus.MASTER ? 1.0 : 0.6);
                    }
                }, 8L * i++);
            }
            p.getWorld().spawnParticle(Particle.WITCH, p.getLocation().add(0, 1.2, 0), 20, 0.5, 0.5, 0.5, 0.1);
            return;
        }
        if (inc.summon()) {
            summon(p, inc.element(), inc.form(), inc.has(Sigil.URUZ), inc.has(Sigil.BERKANO) ? 2 : 1, inc.has(Sigil.WUNJO), inc.has(Sigil.HAGALAZ), focus);
            return;
        }
        generic(p, inc.element(), inc.form(), inc.powers(), focus, 1.0);
    }

    private void castOne(Player p, Spell s, Focus focus) {
        if (focus != Focus.SILENCE) {
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.7f, 1.2f);
        }
        switch (s) {
            case SHADOW_STEP -> shadowStep(p, false);
            case LIGHT -> light(p);
            case MEND -> mend(p, false);
            case WEB -> web(p);
            case ECHO -> echo(p);
            case FROST_GRIP -> frostGrip(p, (focus == Focus.FROST ? 1.5 : 1.0) * nerf(focus));
            case BARRIER -> barrier(p, false);
            case FIRE_WALL -> wall(p, Sigil.KENAZ, 9, 200, 3 * (focus == Focus.ASH ? 1.25 : 1.0) * nerf(focus), 1.5, false);
            case STONE_SKIN -> stoneSkin(p);
            case CHAIN_LIGHTNING -> chainLightning(p, copper(p, focus) * nerf(focus));
            case FIREBALL -> fireball(p, (focus == Focus.ASH ? 1.25 : 1.0) * nerf(focus), false);
            case STORM_CALL -> stormCall(p, copper(p, focus) * nerf(focus));
            case STARFALL -> starfall(p);
            case SPEAR_RAIN -> spearRain(p, (focus == Focus.FROST ? 1.5 : 1.0) * nerf(focus));
            case SLAM -> slam(p);
            case REPULSE -> repulse(p);
            case TIME_RIFT -> timeRift(p);
            case GUARDIAN -> guardian(p);
            case STEP_GATE -> stepGate(p);
        }
    }

    // ================================================================== допоміжне

    boolean hostile(Player caster, Entity e) {
        if (!(e instanceof LivingEntity le) || e.equals(caster) || le.isDead() || e instanceof ArmorStand) {
            return false;
        }
        if (e instanceof Player other) {
            return pl.getConfig().getBoolean("pvp", false) && other.getGameMode() != org.bukkit.GameMode.SPECTATOR
                    && other.getGameMode() != org.bukkit.GameMode.CREATIVE && e.getWorld().getPVP() && PvpGuard.allowed(pl.plugin, caster, other);
        }
        if (e.getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)) {
            return false;
        }
        if (e instanceof Tameable t && t.isTamed()) {
            return false;
        }
        return true;
    }

    private List<LivingEntity> around(Player p, Location c, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : c.getWorld().getNearbyEntities(c, r, r, r)) {
            if (hostile(p, e) && e.getLocation().distanceSquared(c) <= r * r) {
                out.add((LivingEntity) e);
            }
        }
        return out;
    }

    static boolean undead(Entity e) {
        return e instanceof Zombie || e instanceof AbstractSkeleton || e instanceof Phantom || e instanceof Wither
                || e instanceof Zoglin || e.getType().name().contains("SKELETON_HORSE") || e.getType().name().contains("ZOMBIE_HORSE");
    }

    private static Particle.DustOptions dust(Spell s, float size) {
        return new Particle.DustOptions(s.color(), size);
    }

    private static Particle.DustOptions dust(org.bukkit.Color c, float size) {
        return new Particle.DustOptions(c, size);
    }

    private void line(Location a, Location b, Particle.DustOptions d) {
        Vector v = b.toVector().subtract(a.toVector());
        double len = v.length();
        v.normalize().multiply(0.3);
        Location c = a.clone();
        for (double t = 0; t < len; t += 0.3) {
            a.getWorld().spawnParticle(Particle.DUST, c, 1, 0, 0, 0, 0, d);
            c.add(v);
        }
    }

    /** Снаряд з частинок: летить, поки не влучить у ворога чи блок. */
    private void bolt(Player p, Spell s, double speed, double range, Particle trail, Consumer<Location> onBlock, Consumer<LivingEntity> onHit) {
        bolt(p, s.color(), p.getLocation().getDirection(), speed, range, trail, onBlock, onHit);
    }

    private void bolt(Player p, org.bukkit.Color col, Vector direction, double speed, double range, Particle trail,
                      Consumer<Location> onBlock, Consumer<LivingEntity> onHit) {
        bolt(p, p.getEyeLocation().add(direction.clone().normalize().multiply(0.4)), col, direction, speed, range, trail, onBlock, onHit);
    }

    private void bolt(Player p, Location start, org.bukkit.Color col, Vector direction, double speed, double range, Particle trail,
                      Consumer<Location> onBlock, Consumer<LivingEntity> onHit) {
        Vector dir = direction.clone().normalize();
        Particle.DustOptions dd = dust(col, 1.2f);
        new BukkitRunnable() {
            final Location pos = start.clone();
            double flown;

            @Override
            public void run() {
                World w = pos.getWorld();
                RayTraceResult r = w.rayTrace(pos, dir, speed, org.bukkit.FluidCollisionMode.NEVER, true, 0.4, e -> hostile(p, e));
                if (r != null) {
                    if (r.getHitEntity() instanceof LivingEntity le) {
                        onHit.accept(le);
                    } else {
                        onBlock.accept(r.getHitPosition().toLocation(w));
                    }
                    cancel();
                    return;
                }
                pos.add(dir.clone().multiply(speed));
                flown += speed;
                w.spawnParticle(Particle.DUST, pos, 3, 0.05, 0.05, 0.05, 0, dd);
                if (trail != null) {
                    w.spawnParticle(trail, pos, 1, 0.02, 0.02, 0.02, 0.01);
                }
                if (flown >= range) {
                    onBlock.accept(pos);
                    cancel();
                }
            }
        }.runTaskTimer(pl.plugin, 0L, 1L);
    }

    // ================================================================== рівень 1

    private void shadowStep(Player p, boolean trap) {
        Location from = p.getLocation();
        Vector dir = from.getDirection().normalize();
        RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), dir, 8, org.bukkit.FluidCollisionMode.NEVER, true);
        double dist = r == null ? 8 : Math.max(0, r.getHitPosition().distance(p.getEyeLocation().toVector()) - 0.8);
        Location to = from.clone().add(dir.clone().multiply(dist));
        to.setY(Math.max(to.getY(), from.getY() - 3));
        // шукаємо вільне місце на 2 блоки заввишки, спускаючись донизу
        Location dest = null;
        for (int dy = 0; dy <= 3; dy++) {
            Location c = to.clone().add(0, -dy, 0);
            if (c.getBlock().isPassable() && c.clone().add(0, 1, 0).getBlock().isPassable()) {
                dest = c;
                if (!c.clone().add(0, -1, 0).getBlock().isPassable()) {
                    break;
                }
            }
        }
        if (dest == null) {
            pl.actionbar(p, "&7Немає куди ступити.");
            return;
        }
        dest.setYaw(from.getYaw());
        dest.setPitch(from.getPitch());
        p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, from.clone().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0.05);
        p.getWorld().spawnParticle(Particle.DUST, from.clone().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0, dust(Spell.SHADOW_STEP, 1.4f));
        if (trap) {
            trap(p, from.clone());
        }
        p.teleport(dest);
        p.setFallDistance(0);
        p.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.5f);
        p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, dest.clone().add(0, 1, 0), 30, 0.3, 0.6, 0.3, 0.05);
    }

    /** Комбінація Іскра + Крок Тіні: пастка, що вибухає, коли ворог підходить (або через 8 с). */
    private void trap(Player p, Location at) {
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 5;
                at.getWorld().spawnParticle(Particle.DUST, at.clone().add(0, 0.2, 0), 4, 0.3, 0.05, 0.3, 0, dust(org.bukkit.Color.fromRGB(0xff7a2a), 1.0f));
                List<LivingEntity> near = around(p, at, 2.0);
                if (!near.isEmpty() || t >= 160) {
                    at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
                    at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                    for (LivingEntity le : around(p, at, 3.0)) {
                        pl.hallow.zap(le, 6, p);
                        le.setFireTicks(Math.max(le.getFireTicks(), 40));
                    }
                    cancel();
                }
            }
        }.runTaskTimer(pl.plugin, 10L, 5L);
    }

    private void light(Player p) {
        BukkitRunnable old = lights.remove(p.getUniqueId());
        if (old != null) {
            old.cancel();
        }
        BukkitRunnable r = new BukkitRunnable() {
            int t;
            Location last;

            @Override
            public void run() {
                t += 5;
                if (!p.isOnline() || t > 20 * 60 * 5) {
                    clear();
                    lights.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                Location orb = p.getLocation().add(0, 2.6, 0);
                p.getWorld().spawnParticle(Particle.END_ROD, orb, 1, 0.1, 0.1, 0.1, 0.0);
                p.getWorld().spawnParticle(Particle.DUST, orb, 2, 0.15, 0.15, 0.15, 0, dust(Spell.LIGHT, 1.3f));
                Location head = p.getLocation().add(0, 2, 0).getBlock().getLocation();
                if (last == null || !last.equals(head)) {
                    clear();
                    if (head.getBlock().getType().isAir()) {
                        Light data = (Light) Material.LIGHT.createBlockData();
                        data.setLevel(15);
                        for (Player v : p.getWorld().getPlayers()) {
                            if (v.getLocation().distanceSquared(head) < 48 * 48) {
                                v.sendBlockChange(head, data);
                            }
                        }
                        last = head;
                    } else {
                        last = null;
                    }
                }
                if (t % 20 == 0) {
                    for (Entity e : p.getNearbyEntities(6, 4, 6)) {
                        if (undead(e)) {
                            e.setFireTicks(Math.max(e.getFireTicks(), 40));
                        }
                    }
                }
            }

            void clear() {
                if (last != null) {
                    BlockData real = last.getBlock().getBlockData();
                    for (Player v : last.getWorld().getPlayers()) {
                        v.sendBlockChange(last, real);
                    }
                    last = null;
                }
            }
        };
        lights.put(p.getUniqueId(), r);
        r.runTaskTimer(pl.plugin, 0L, 5L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.5f, 1.8f);
    }

    private void mend(Player p, boolean area) {
        List<Player> targets = new ArrayList<>();
        if (area) {
            for (Player o : p.getWorld().getPlayers()) {
                if (o.getLocation().distanceSquared(p.getLocation()) <= 36) {
                    targets.add(o);
                }
            }
            p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 1, 0), 40, 3, 0.5, 3, 0.02);
        } else {
            RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 20, 0.5,
                    e -> e instanceof Player && !e.equals(p));
            targets.add(r != null && r.getHitEntity() instanceof Player o ? o : p);
        }
        for (Player t : targets) {
            double max = t.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
            t.setHealth(Math.min(max, t.getHealth() + 12));
            t.getWorld().spawnParticle(Particle.HEART, t.getLocation().add(0, 2, 0), 6, 0.4, 0.3, 0.4, 0);
            t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0, dust(Spell.MEND, 1.2f));
            if (!t.equals(p)) {
                line(p.getEyeLocation(), t.getLocation().add(0, 1, 0), dust(Spell.MEND, 0.8f));
            }
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.8f);
    }

    private void web(Player p) {
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_SPIDER_AMBIENT, 0.5f, 1.6f);
        bolt(p, Spell.WEB, 1.2, 18, null,
                loc -> { },
                le -> {
                    le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 4, false, true));
                    Block b = le.getLocation().getBlock();
                    if (b.getType().isAir()) {
                        b.setType(Material.COBWEB, false);
                        Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                            if (b.getType() == Material.COBWEB) {
                                b.setType(Material.AIR, false);
                            }
                        }, 60L);
                    }
                    le.getWorld().spawnParticle(Particle.DUST, le.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0, dust(Spell.WEB, 1.2f));
                });
    }

    private void echo(Player p) {
        for (Entity e : p.getNearbyEntities(20, 20, 20)) {
            if (e instanceof LivingEntity le && !e.equals(p) && !(e instanceof ArmorStand)) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0, false, false));
            }
        }
        for (int i = 0; i < 3; i++) {
            final int k = i;
            Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                double r = 4 + k * 6;
                for (int a = 0; a < 48; a++) {
                    double ang = a * Math.PI / 24;
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(Math.cos(ang) * r, 0.3, Math.sin(ang) * r), 1, 0, 0, 0, 0, dust(Spell.ECHO, 1.0f));
                }
            }, i * 4L);
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_SCULK_SENSOR_CLICKING, 1f, 0.8f);
    }

    // ================================================================== рівень 2

    private void frostGrip(Player p, double durMul) {
        int ticks = (int) (60 * durMul);
        for (LivingEntity le : around(p, p.getLocation(), 4)) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 10, false, true));
            le.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, 200, false, false));
            le.setFreezeTicks(Math.max(le.getFreezeTicks(), 140));
            le.setVelocity(new Vector(0, 0, 0));
            le.getWorld().spawnParticle(Particle.SNOWFLAKE, le.getLocation().add(0, 1, 0), 25, 0.3, 0.6, 0.3, 0.02);
        }
        for (int a = 0; a < 40; a++) {
            double ang = a * Math.PI / 20;
            p.getWorld().spawnParticle(Particle.SNOWFLAKE, p.getLocation().add(Math.cos(ang) * 4, 0.2, Math.sin(ang) * 4), 1, 0, 0, 0, 0);
        }
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 0.6f);
    }

    private void barrier(Player p, boolean frost) {
        barriers.put(p.getUniqueId(), new double[]{10, System.currentTimeMillis() + 10_000});
        if (frost) {
            frostBarrier.add(p.getUniqueId());
        } else {
            frostBarrier.remove(p.getUniqueId());
        }
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 5;
                double[] b = barriers.get(p.getUniqueId());
                if (!p.isOnline() || b == null || b[0] <= 0 || System.currentTimeMillis() > b[1]) {
                    barriers.remove(p.getUniqueId());
                    frostBarrier.remove(p.getUniqueId());
                    cancel();
                    return;
                }
                for (int i = 0; i < 8; i++) {
                    double a = t * 0.2 + i * Math.PI / 4;
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(Math.cos(a) * 0.9, 1 + Math.sin(a * 2) * 0.5, Math.sin(a) * 0.9),
                            1, 0, 0, 0, 0, frost ? dust(Spell.FROST_GRIP, 0.9f) : dust(Spell.BARRIER, 0.9f));
                }
            }
        }.runTaskTimer(pl.plugin, 0L, 5L);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.8f, 1.4f);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        double[] b = barriers.get(p.getUniqueId());
        if (b == null || b[0] <= 0 || System.currentTimeMillis() > b[1]) {
            return;
        }
        double absorb = Math.min(b[0], e.getDamage());
        b[0] -= absorb;
        e.setDamage(e.getDamage() - absorb);
        p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 12, 0.4, 0.6, 0.4, 0, dust(Spell.BARRIER, 1.3f));
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_HIT, 0.8f, 1.2f);
        if (frostBarrier.contains(p.getUniqueId()) && e instanceof EntityDamageByEntityEvent ee) {
            Entity src = ee.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Entity sh ? sh : ee.getDamager();
            if (src instanceof LivingEntity le && !le.equals(p)) {
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 10, false, true));
                le.setFreezeTicks(Math.max(le.getFreezeTicks(), 140));
                le.getWorld().spawnParticle(Particle.SNOWFLAKE, le.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
            }
        }
        if (b[0] <= 0) {
            barriers.remove(p.getUniqueId());
            frostBarrier.remove(p.getUniqueId());
            p.getWorld().playSound(p.getLocation(), Sound.BLOCK_GLASS_BREAK, 0.8f, 1.4f);
        }
    }

    private void stoneSkin(Player p) {
        p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 400, 1, false, true));
        p.getWorld().spawnParticle(Particle.BLOCK, p.getLocation().add(0, 1, 0), 40, 0.4, 0.6, 0.4, 0, Material.STONE.createBlockData());
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_STONE_PLACE, 1f, 0.6f);
    }

    private void chainLightning(Player p, double mul) {
        RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 20, 0.6, e -> hostile(p, e));
        if (r == null || !(r.getHitEntity() instanceof LivingEntity first)) {
            pl.actionbar(p, "&7Блискавці нема в кого вдарити.");
            p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getEyeLocation(), 10, 0.2, 0.2, 0.2, 0.1);
            return;
        }
        Set<UUID> hit = new HashSet<>();
        Location from = p.getEyeLocation();
        LivingEntity cur = first;
        for (int i = 0; i < 4 && cur != null; i++) {
            hit.add(cur.getUniqueId());
            Location to = cur.getLocation().add(0, cur.getHeight() / 2, 0);
            line(from, to, dust(Spell.CHAIN_LIGHTNING, 1.0f));
            cur.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, to, 15, 0.3, 0.4, 0.3, 0.1);
            pl.hallow.zap(cur, 6 * mul, p);
            from = to;
            LivingEntity next = null;
            double best = 36;
            for (LivingEntity le : around(p, cur.getLocation(), 6)) {
                double d = le.getLocation().distanceSquared(cur.getLocation());
                if (!hit.contains(le.getUniqueId()) && d < best) {
                    best = d;
                    next = le;
                }
            }
            cur = next;
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.8f, 1.6f);
    }

    // ================================================================== рівень 3

    private void fireball(Player p, double mul, boolean storm) {
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
        Consumer<Location> boom = at -> {
            World w = at.getWorld();
            w.spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
            w.spawnParticle(Particle.FLAME, at, 60, 2, 1, 2, 0.08);
            w.playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.2f, 0.9f);
            for (LivingEntity le : around(p, at, 5)) {
                double d = le.getLocation().distance(at);
                pl.hallow.zap(le, 14 * mul * Math.max(0.35, 1 - d / 6), p);
                le.setFireTicks(Math.max(le.getFireTicks(), 80));
                le.setVelocity(le.getLocation().toVector().subtract(at.toVector()).normalize().multiply(0.8).setY(0.4));
            }
            if (storm) {
                Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                    w.strikeLightningEffect(at);
                    for (LivingEntity le : around(p, at, 3)) {
                        pl.hallow.zap(le, 8, p);
                    }
                }, 10L);
            }
        };
        bolt(p, Spell.FIREBALL, 1.0, 40, Particle.FLAME, boom, le -> boom.accept(le.getLocation()));
    }

    private void stormCall(Player p, double mul) {
        new BukkitRunnable() {
            int n;

            @Override
            public void run() {
                if (!p.isOnline() || n >= 5) {
                    cancel();
                    return;
                }
                n++;
                List<LivingEntity> targets = around(p, p.getLocation(), 12);
                Location at;
                if (targets.isEmpty()) {
                    at = p.getLocation().add((Math.random() - 0.5) * 16, 0, (Math.random() - 0.5) * 16);
                    at = at.getWorld().getHighestBlockAt(at).getLocation().add(0, 1, 0);
                } else {
                    LivingEntity t = targets.get((int) (Math.random() * targets.size()));
                    at = t.getLocation();
                    pl.hallow.zap(t, 8 * mul, p);
                }
                at.getWorld().strikeLightningEffect(at);
            }
        }.runTaskTimer(pl.plugin, 0L, 16L);
    }

    private void timeRift(Player p) {
        for (LivingEntity le : around(p, p.getLocation(), 8)) {
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 120, 3, false, true));
            le.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, 120, 2, false, true));
            le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 120, 1, false, true));
        }
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 4;
                if (t > 120) {
                    cancel();
                    return;
                }
                for (int a = 0; a < 24; a++) {
                    double ang = a * Math.PI / 12 + t * 0.05;
                    p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(Math.cos(ang) * 8, 0.3, Math.sin(ang) * 8), 1, 0, 0, 0, 0, dust(Spell.TIME_RIFT, 1.0f));
                }
                p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, p.getLocation().add(0, 1, 0), 10, 4, 1, 4, 0.01);
            }
        }.runTaskTimer(pl.plugin, 0L, 4L);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BELL_RESONATE, 1f, 0.6f);
    }

    private void guardian(Player p) {
        Location at = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(2));
        IronGolem g = p.getWorld().spawn(at, IronGolem.class, golem -> {
            golem.setPlayerCreated(true);
            golem.customName(MagicItems.text("&7Залізний Вартовий &f" + p.getName()));
            golem.setCustomNameVisible(true);
            golem.setPersistent(false);
            golem.getPersistentDataContainer().set(summonKey, PersistentDataType.STRING, p.getUniqueId().toString());
            golem.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 20 * 30, 0, false, false));
        });
        p.getWorld().spawnParticle(Particle.DUST, at.clone().add(0, 1.5, 0), 40, 0.6, 1, 0.6, 0, dust(Spell.GUARDIAN, 1.5f));
        p.getWorld().playSound(at, Sound.ENTITY_IRON_GOLEM_REPAIR, 1f, 0.8f);
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 10;
                if (!g.isValid() || t >= 600) {
                    if (g.isValid()) {
                        g.getWorld().spawnParticle(Particle.DUST, g.getLocation().add(0, 1.5, 0), 40, 0.6, 1, 0.6, 0, dust(Spell.GUARDIAN, 1.5f));
                        g.remove();
                    }
                    cancel();
                    return;
                }
                if (g.getTarget() == null || g.getTarget().isDead()) {
                    LivingEntity best = null;
                    double bd = 16 * 16;
                    for (Entity e : g.getNearbyEntities(16, 6, 16)) {
                        if (e instanceof Monster m && hostile(p, m) && m.getLocation().distanceSquared(g.getLocation()) < bd) {
                            bd = m.getLocation().distanceSquared(g.getLocation());
                            best = m;
                        }
                    }
                    if (best != null) {
                        g.setTarget(best);
                    } else if (p.isOnline() && p.getWorld().equals(g.getWorld()) && p.getLocation().distanceSquared(g.getLocation()) > 36) {
                        g.getPathfinder().moveTo(p.getLocation());
                    }
                }
            }
        }.runTaskTimer(pl.plugin, 10L, 10L);
    }

    @EventHandler
    public void onSummonTarget(EntityTargetLivingEntityEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)
                && (e.getTarget() instanceof Player || (e.getTarget() != null && e.getTarget().getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)))) {
            e.setCancelled(true);
        }
    }

    /** Чи це призваний дух або снаряд, випущений духом. */
    private boolean fromSummon(Entity e) {
        if (e == null) {
            return false;
        }
        if (isSummon(e)) {
            return true;
        }
        return e instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Entity sh && isSummon(sh);
    }

    /** Духи (вогняні блейзи тощо) не підпалюють і не ламають місцевість. */
    @EventHandler(ignoreCancelled = true)
    public void onSummonShoot(org.bukkit.event.entity.ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof org.bukkit.entity.Fireball fb && fromSummon(fb)) {
            fb.setIsIncendiary(false);
            fb.setYield(0f);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSummonIgnite(org.bukkit.event.block.BlockIgniteEvent e) {
        if (fromSummon(e.getIgnitingEntity())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSummonExplode(org.bukkit.event.entity.EntityExplodeEvent e) {
        if (fromSummon(e.getEntity())) {
            e.blockList().clear();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onSummonBlock(org.bukkit.event.entity.EntityChangeBlockEvent e) {
        if (fromSummon(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    @EventHandler
    public void onSummonDeath(EntityDeathEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)) {
            e.getDrops().clear();
            e.setDroppedExp(0);
        }
    }

    private void stepGate(Player p) {
        RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getLocation().getDirection(), 30, org.bukkit.FluidCollisionMode.NEVER, true);
        Location dest;
        if (r != null && r.getHitBlock() != null) {
            dest = r.getHitBlock().getLocation().add(0.5, 1, 0.5);
            if (!dest.getBlock().isPassable() || !dest.clone().add(0, 1, 0).getBlock().isPassable()) {
                dest = r.getHitPosition().toLocation(p.getWorld()).subtract(p.getLocation().getDirection().multiply(1.0));
            }
        } else {
            dest = p.getEyeLocation().add(p.getLocation().getDirection().multiply(30));
            dest = dest.getWorld().getHighestBlockAt(dest).getLocation().add(0.5, 1, 0.5);
        }
        dest.setYaw(p.getLocation().getYaw());
        final Location src = p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(1.5));
        final Location to = dest;
        p.getWorld().playSound(src, Sound.BLOCK_PORTAL_TRIGGER, 0.6f, 1.6f);
        new BukkitRunnable() {
            int t;
            final Set<UUID> moved = new HashSet<>();

            @Override
            public void run() {
                t += 2;
                if (t > 200) {
                    cancel();
                    return;
                }
                for (Location c : new Location[]{src, to}) {
                    for (int i = 0; i < 12; i++) {
                        double a = i * Math.PI / 6 + t * 0.1;
                        c.getWorld().spawnParticle(Particle.DUST, c.clone().add(Math.cos(a) * 0.8, 1 + Math.sin(a) * 1.0, Math.sin(a) * 0.15), 1, 0, 0, 0, 0, dust(Spell.STEP_GATE, 1.0f));
                    }
                    c.getWorld().spawnParticle(Particle.PORTAL, c.clone().add(0, 1, 0), 4, 0.3, 0.6, 0.3, 0.2);
                }
                for (Player o : src.getWorld().getPlayers()) {
                    if (!moved.contains(o.getUniqueId()) && o.getLocation().distanceSquared(src) < 1.5) {
                        moved.add(o.getUniqueId());
                        Location d = to.clone();
                        d.setYaw(o.getLocation().getYaw());
                        d.setPitch(o.getLocation().getPitch());
                        o.teleport(d);
                        o.setFallDistance(0);
                        o.getWorld().playSound(d, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);
                    }
                }
            }
        }.runTaskTimer(pl.plugin, 0L, 2L);
    }

    boolean isSummon(Entity e) {
        return e.getPersistentDataContainer().has(summonKey, PersistentDataType.STRING);
    }

    // ================================================================== граматика сигілів

    private static Particle trail(Sigil el) {
        return switch (el) {
            case KENAZ -> Particle.FLAME;
            case ISA -> Particle.SNOWFLAKE;
            case THURISAZ -> Particle.ELECTRIC_SPARK;
            case LAGUZ -> Particle.BUBBLE_POP;
            case SOWILO -> Particle.END_ROD;
            case PERTHRO -> Particle.SQUID_INK;
            case ALGIZ -> Particle.CRIT;
            default -> Particle.CLOUD;
        };
    }

    /** Заклинання за граматикою: Стихія + (Форма) + (Сили). scale - множник сили (дика магія слабша). */
    private void generic(Player p, Sigil el, Sigil form, Set<Sigil> pw, Focus focus, double scale) {
        double mul = scale * (pw.contains(Sigil.URUZ) ? 1.6 : 1.0)
                * (el == Sigil.KENAZ && focus == Focus.ASH ? 1.25 : 1.0)
                * (el == Sigil.THURISAZ ? copper(p, focus) : 1.0) * nerf(focus);
        double dur = (pw.contains(Sigil.BERKANO) ? 2.0 : 1.0) * (el == Sigil.ISA && focus == Focus.FROST ? 1.5 : 1.0);
        boolean multi = pw.contains(Sigil.WUNJO);
        boolean rend = pw.contains(Sigil.HAGALAZ);
        org.bukkit.Color col = el.color();
        if (form == null) {
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.5f, 1.6f);
            bolt(p, col, p.getLocation().getDirection(), 1.3, 14, trail(el),
                    loc -> loc.getWorld().spawnParticle(trail(el), loc, 6, 0.15, 0.15, 0.15, 0.02),
                    le -> hit(p, el, le, 3 * mul, dur, rend));
            return;
        }
        switch (form) {
            case ANSUZ -> {
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.2f);
                int n = multi ? 3 : 1;
                for (int i = 0; i < n; i++) {
                    Vector d = p.getLocation().getDirection().rotateAroundY(Math.toRadians((i - (n - 1) / 2.0) * 12));
                    bolt(p, col, d, 1.4, 24, trail(el),
                            loc -> loc.getWorld().spawnParticle(trail(el), loc, 10, 0.2, 0.2, 0.2, 0.03),
                            le -> hit(p, el, le, 5 * mul, dur, rend));
                }
            }
            case EIHWAZ -> {
                double r = multi ? 7.5 : 5;
                Location c = p.getLocation();
                for (int k = 1; k <= 4; k++) {
                    final double rr = r * k / 4;
                    Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                        for (int a = 0; a < 36; a++) {
                            double ang = a * Math.PI / 18;
                            Location at = c.clone().add(Math.cos(ang) * rr, 0.3, Math.sin(ang) * rr);
                            c.getWorld().spawnParticle(Particle.DUST, at, 1, 0, 0, 0, 0, dust(col, 1.3f));
                            if (a % 3 == 0) {
                                c.getWorld().spawnParticle(trail(el), at, 1, 0, 0.1, 0, 0.01);
                            }
                        }
                    }, k * 2L);
                }
                for (LivingEntity le : around(p, c, r)) {
                    hit(p, el, le, 4 * mul, dur, rend);
                }
                if (el == Sigil.LAGUZ) {
                    healPlayers(p, c, r, 4 * mul);
                }
                p.getWorld().playSound(c, Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f, 1.0f);
            }
            case INGWAZ -> wall(p, el, multi ? 11 : 7, (int) (160 * dur), 2 * mul, 1.0, rend);
            case EHWAZ -> dash(p, el, 4 * mul, dur, rend);
            case MANNAZ -> buff(p, p, el, dur, mul > 1.3, rend);
            case GEBO -> {
                List<Player> targets = new ArrayList<>();
                if (multi) {
                    for (Player o : p.getWorld().getPlayers()) {
                        if (o.getLocation().distanceSquared(p.getLocation()) <= 64) {
                            targets.add(o);
                        }
                    }
                } else {
                    RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 24, 0.6,
                            e -> e instanceof Player && !e.equals(p));
                    targets.add(r != null && r.getHitEntity() instanceof Player o ? o : p);
                }
                for (Player t : targets) {
                    buff(p, t, el, dur, mul > 1.3, rend);
                    if (!t.equals(p)) {
                        line(p.getEyeLocation(), t.getLocation().add(0, 1, 0), dust(col, 0.8f));
                    }
                }
            }
            case TIWAZ -> beam(p, el, 5 * mul, dur, rend, multi);
            case JERA -> trapOf(p, el, 6 * mul, dur, rend, multi);
            default -> { }
        }
    }

    /** Удар стихії по ворогу. */
    private void hit(Player p, Sigil el, LivingEntity le, double dmg, double dur, boolean rend) {
        Vector away = le.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        away = away.lengthSquared() < 0.01 ? new Vector(0, 0, 0) : away.normalize();
        Location at = le.getLocation().add(0, 1, 0);
        switch (el) {
            case KENAZ -> {
                pl.hallow.zap(le, dmg, p);
                le.setFireTicks(Math.max(le.getFireTicks(), (int) (60 * dur)));
            }
            case ISA -> {
                pl.hallow.zap(le, dmg * 0.8, p);
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (60 * dur), 1, false, true));
                le.setFreezeTicks(Math.max(le.getFreezeTicks(), 140));
            }
            case THURISAZ -> {
                pl.hallow.zap(le, dmg * 1.2, p);
                le.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 25, 0.3, 0.6, 0.3, 0.2);
                le.getWorld().playSound(at, Sound.ENTITY_LIGHTNING_BOLT_IMPACT, 0.4f, 1.6f);
            }
            case LAGUZ -> {
                pl.hallow.zap(le, dmg * 0.6, p);
                le.setVelocity(le.getVelocity().add(away.clone().multiply(0.8).setY(0.3)));
                le.getWorld().spawnParticle(Particle.SPLASH, at, 30, 0.4, 0.5, 0.4, 0.1);
            }
            case SOWILO -> {
                pl.hallow.zap(le, undead(le) ? dmg * 2 : dmg, p);
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, (int) (100 * dur), 0, false, false));
            }
            case PERTHRO -> {
                pl.hallow.zap(le, dmg, p);
                le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, (int) (40 * dur), 0, false, true));
                le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, (int) (80 * dur), 0, false, true));
            }
            case ALGIZ -> {
                pl.hallow.zap(le, dmg, p);
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, (int) (30 * dur), 3, false, true));
                le.setVelocity(le.getVelocity().setY(0.35));
            }
            default -> {
                pl.hallow.zap(le, dmg * 0.5, p);
                le.setVelocity(away.clone().multiply(1.4).setY(0.45));
            }
        }
        le.getWorld().spawnParticle(Particle.DUST, at, 12, 0.3, 0.5, 0.3, 0, dust(el.color(), 1.2f));
        if (rend) {
            pl.hallow.zap(le, 2, p);
            le.setVelocity(le.getVelocity().add(away.clone().multiply(1.0).setY(0.5)));
            le.getWorld().spawnParticle(Particle.CRIT, at, 15, 0.3, 0.5, 0.3, 0.3);
        }
    }

    private void healPlayers(Player p, Location c, double r, double amount) {
        for (Player o : c.getWorld().getPlayers()) {
            if (o.getLocation().distanceSquared(c) <= r * r) {
                double max = o.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                o.setHealth(Math.min(max, o.getHealth() + amount));
                o.getWorld().spawnParticle(Particle.HEART, o.getLocation().add(0, 2, 0), 3, 0.3, 0.2, 0.3, 0);
            }
        }
    }

    /** Благословення стихії на гравця (Манназ - на себе, Гебо - на союзника). */
    private void buff(Player caster, Player t, Sigil el, double dur, boolean strong, boolean rend) {
        if (rend) {
            thorns.put(t.getUniqueId(), System.currentTimeMillis() + (long) (10_000 * dur));
            t.getWorld().spawnParticle(Particle.CRIT, t.getLocation().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.2);
        }
        int amp = strong ? 1 : 0;
        java.util.function.BiConsumer<PotionEffectType, int[]> add = (type, v) ->
                t.addPotionEffect(new PotionEffect(type, (int) (v[0] * 20 * dur), v[1], false, true));
        switch (el) {
            case KENAZ -> {
                add.accept(PotionEffectType.FIRE_RESISTANCE, new int[]{30, 0});
                add.accept(PotionEffectType.STRENGTH, new int[]{10, amp});
            }
            case ISA -> {
                add.accept(PotionEffectType.RESISTANCE, new int[]{15, amp});
                t.setFireTicks(0);
            }
            case THURISAZ -> {
                add.accept(PotionEffectType.SPEED, new int[]{15, amp + 1});
                add.accept(PotionEffectType.HASTE, new int[]{15, amp});
            }
            case LAGUZ -> {
                double max = t.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH).getValue();
                t.setHealth(Math.min(max, t.getHealth() + (strong ? 10 : 6)));
                add.accept(PotionEffectType.REGENERATION, new int[]{8, amp});
                add.accept(PotionEffectType.WATER_BREATHING, new int[]{60, 0});
                t.getWorld().spawnParticle(Particle.HEART, t.getLocation().add(0, 2, 0), 5, 0.4, 0.3, 0.4, 0);
            }
            case SOWILO -> {
                add.accept(PotionEffectType.NIGHT_VISION, new int[]{60, 0});
                add.accept(PotionEffectType.ABSORPTION, new int[]{20, amp});
            }
            case PERTHRO -> add.accept(PotionEffectType.INVISIBILITY, new int[]{10, 0});
            case ALGIZ -> add.accept(PotionEffectType.RESISTANCE, new int[]{10, amp + 1});
            default -> {
                add.accept(PotionEffectType.JUMP_BOOST, new int[]{20, amp + 1});
                add.accept(PotionEffectType.SLOW_FALLING, new int[]{20, 0});
                add.accept(PotionEffectType.SPEED, new int[]{20, amp});
            }
        }
        t.getWorld().spawnParticle(Particle.DUST, t.getLocation().add(0, 1, 0), 30, 0.4, 0.7, 0.4, 0, dust(el.color(), 1.3f));
        t.getWorld().spawnParticle(trail(el), t.getLocation().add(0, 1, 0), 10, 0.4, 0.6, 0.4, 0.02);
        t.getWorld().playSound(t.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 0.8f, 1.5f);
    }

    /** Стіна (Інгваз): з частинок; для Альгізу й Іси - справжні тимчасові блоки. */
    private void wall(Player p, Sigil el, int length, int ticks, double dmg, double dur, boolean rend) {
        Vector dir = Caster.flat(p.getLocation().getDirection());
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        Location c = p.getLocation().add(dir.clone().multiply(3));
        List<Location> cols = new ArrayList<>();
        for (int i = -length / 2; i <= length / 2; i++) {
            Location l = c.clone().add(side.clone().multiply(i));
            Block ground = l.getBlock();
            for (int dy = 0; dy < 3 && ground.isPassable() && ground.getY() > l.getWorld().getMinHeight(); dy++) {
                ground = ground.getRelative(0, -1, 0);
            }
            cols.add(ground.getRelative(0, 1, 0).getLocation().add(0.5, 0, 0.5));
        }
        List<Block> placed = new ArrayList<>();
        Material solid = el == Sigil.ALGIZ ? Material.COBBLED_DEEPSLATE : el == Sigil.ISA ? Material.PACKED_ICE : null;
        if (solid != null) {
            for (Location l : cols) {
                for (int h = 0; h < 3; h++) {
                    Block b = l.getBlock().getRelative(0, h, 0);
                    if (b.getType().isAir()) {
                        b.setType(solid, false);
                        placed.add(b);
                    }
                }
            }
            p.getWorld().playSound(c, el == Sigil.ISA ? Sound.BLOCK_GLASS_PLACE : Sound.BLOCK_DEEPSLATE_PLACE, 1f, 0.7f);
        }
        p.getWorld().playSound(c, Sound.ENTITY_EVOKER_PREPARE_WOLOLO, 0.6f, 1.4f);
        Particle.DustOptions d = dust(el.color(), 1.4f);
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 5;
                if (t > ticks) {
                    for (Block b : placed) {
                        if (b.getType() == solid) {
                            b.setType(Material.AIR, false);
                            b.getWorld().spawnParticle(Particle.DUST, b.getLocation().add(0.5, 0.5, 0.5), 3, 0.3, 0.3, 0.3, 0, d);
                        }
                    }
                    cancel();
                    return;
                }
                if (solid != null) {
                    return;
                }
                for (Location l : cols) {
                    l.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 1.2, 0), 2, 0.25, 0.9, 0.25, 0, d);
                    l.getWorld().spawnParticle(trail(el), l.clone().add(0, 0.8, 0), 2, 0.2, 0.7, 0.2, 0.01);
                }
                if (t % 10 == 0) {
                    for (LivingEntity le : around(p, c, length / 2.0 + 1)) {
                        Vector rel = le.getLocation().toVector().subtract(c.toVector());
                        if (Math.abs(rel.dot(dir)) < 1.2 && Math.abs(rel.dot(side)) <= length / 2.0 + 0.5) {
                            hit(p, el, le, dmg, dur, rend);
                        }
                    }
                }
            }
        }.runTaskTimer(pl.plugin, 0L, 5L);
    }

    /** Ривок (Ехваз): кидає вперед, зачіпає всіх на шляху. */
    private void dash(Player p, Sigil el, double dmg, double dur, boolean rend) {
        Vector v = p.getLocation().getDirection().normalize().multiply(1.8);
        v.setY(Math.max(0.25, Math.min(0.6, v.getY())));
        p.setVelocity(v);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.8f, 1.2f);
        Set<UUID> done = new HashSet<>();
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                if (++t > 14 || !p.isOnline()) {
                    cancel();
                    return;
                }
                p.setFallDistance(0);
                p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 1, 0), 6, 0.3, 0.5, 0.3, 0, dust(el.color(), 1.3f));
                p.getWorld().spawnParticle(trail(el), p.getLocation().add(0, 1, 0), 3, 0.2, 0.4, 0.2, 0.02);
                for (LivingEntity le : around(p, p.getLocation(), 1.8)) {
                    if (done.add(le.getUniqueId())) {
                        hit(p, el, le, dmg, dur, rend);
                    }
                }
            }
        }.runTaskTimer(pl.plugin, 1L, 1L);
    }

    /** Промінь (Тейваз): миттєво крізь усіх на лінії; з Вуньо перескакує ще на двох. */
    private void beam(Player p, Sigil el, double dmg, double dur, boolean rend, boolean multi) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        RayTraceResult rb = p.getWorld().rayTraceBlocks(eye, dir, 30, org.bukkit.FluidCollisionMode.NEVER, true);
        double len = rb == null ? 30 : rb.getHitPosition().distance(eye.toVector());
        Location end = eye.clone().add(dir.clone().multiply(len));
        line(eye, end, dust(el.color(), 1.5f));
        for (double t = 0; t < len; t += 1.2) {
            p.getWorld().spawnParticle(trail(el), eye.clone().add(dir.clone().multiply(t)), 1, 0.05, 0.05, 0.05, 0.01);
        }
        List<LivingEntity> hitList = new ArrayList<>();
        for (Entity e : p.getNearbyEntities(len, len, len)) {
            if (!hostile(p, e)) {
                continue;
            }
            Vector rel = e.getLocation().add(0, e.getHeight() / 2, 0).toVector().subtract(eye.toVector());
            double along = rel.dot(dir);
            if (along < 0 || along > len) {
                continue;
            }
            if (rel.clone().subtract(dir.clone().multiply(along)).length() < 1.0) {
                hitList.add((LivingEntity) e);
            }
        }
        for (LivingEntity le : hitList) {
            hit(p, el, le, dmg, dur, rend);
        }
        if (multi && !hitList.isEmpty()) {
            LivingEntity from = hitList.get(0);
            Set<UUID> done = new HashSet<>();
            hitList.forEach(x -> done.add(x.getUniqueId()));
            for (int jump = 0; jump < 2; jump++) {
                LivingEntity next = null;
                double best = 36;
                for (LivingEntity le : around(p, from.getLocation(), 6)) {
                    double d = le.getLocation().distanceSquared(from.getLocation());
                    if (!done.contains(le.getUniqueId()) && d < best) {
                        best = d;
                        next = le;
                    }
                }
                if (next == null) {
                    break;
                }
                line(from.getLocation().add(0, 1, 0), next.getLocation().add(0, 1, 0), dust(el.color(), 1.0f));
                hit(p, el, next, dmg * 0.6, dur, rend);
                done.add(next.getUniqueId());
                from = next;
            }
        }
        p.getWorld().playSound(eye, Sound.ENTITY_GUARDIAN_ATTACK, 0.6f, 1.6f);
    }

    /** Пастка (Йера): на точці погляду, вибухає стихією, коли поруч ворог. */
    private void trapOf(Player p, Sigil el, double dmg, double dur, boolean rend, boolean multi) {
        RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getLocation().getDirection(), 24, org.bukkit.FluidCollisionMode.NEVER, true);
        Location at = r == null ? p.getLocation().add(Caster.flat(p.getLocation().getDirection()).multiply(4))
                : r.getHitPosition().toLocation(p.getWorld()).add(0, 0.1, 0);
        double radius = multi ? 4.5 : 3;
        int life = (int) (600 * dur);
        Particle.DustOptions d = dust(el.color(), 1.0f);
        p.getWorld().playSound(at, Sound.BLOCK_TRIPWIRE_ATTACH, 0.8f, 0.8f);
        new BukkitRunnable() {
            int t;

            @Override
            public void run() {
                t += 5;
                for (int a = 0; a < 10; a++) {
                    double ang = a * Math.PI / 5 + t * 0.05;
                    at.getWorld().spawnParticle(Particle.DUST, at.clone().add(Math.cos(ang) * 1.2, 0.1, Math.sin(ang) * 1.2), 1, 0, 0, 0, 0, d);
                }
                if (!around(p, at, 1.6).isEmpty() || t >= life) {
                    at.getWorld().spawnParticle(Particle.EXPLOSION, at, 3, 0.5, 0.3, 0.5, 0);
                    at.getWorld().spawnParticle(trail(el), at, 40, radius / 2, 0.5, radius / 2, 0.05);
                    at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.4f);
                    for (LivingEntity le : around(p, at, radius)) {
                        hit(p, el, le, dmg, dur, rend);
                    }
                    if (el == Sigil.LAGUZ) {
                        healPlayers(p, at, radius, 6);
                    }
                    cancel();
                }
            }
        }.runTaskTimer(pl.plugin, 10L, 5L);
    }

    // ================================================================== призов (Отала)

    static String summonName(Sigil el, boolean strong) {
        return switch (el) {
            case KENAZ -> strong ? "Вогняний Владика" : "Вогняний дух";
            case ISA -> strong ? "Крижаний Вартовий" : "Крижаний дух";
            case THURISAZ -> strong ? "Володар Грому" : "Грозовий дух";
            case LAGUZ -> strong ? "Дух Джерела" : "Водяний дух";
            case SOWILO -> strong ? "Сонячний Вартовий" : "Сяйливий дух";
            case PERTHRO -> strong ? "Тіньовий Мисливець" : "Тіньовий лучник";
            case ALGIZ -> strong ? "Залізний Вартовий" : "Камʼяний голем";
            default -> strong ? "Вовча зграя" : "Вітряні духи";
        };
    }

    private void summon(Player p, Sigil el, Sigil form, boolean strong, int durMul, boolean multi, boolean rend, Focus focus) {
        boolean flint = focus == Focus.FLINT;
        String name = summonName(el, strong) + (form != null ? " · " + summonRole(form) : "");
        Location at = form == Sigil.JERA ? lookPoint(p, 24)
                : p.getLocation().add(Caster.flat(p.getLocation().getDirection()).multiply(2)).add(0, 0.2, 0);
        Player ward = p;
        if (form == Sigil.GEBO) {
            RayTraceResult rr = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 24, 0.6,
                    e -> e instanceof Player && !e.equals(p));
            if (rr != null && rr.getHitEntity() instanceof Player o) {
                ward = o;
                at = o.getLocation().add(1, 0.2, 0);
                line(p.getEyeLocation(), o.getLocation().add(0, 1, 0), dust(el.color(), 0.9f));
            }
        }
        LivingEntity prey = null;
        if (form == Sigil.TIWAZ) {
            RayTraceResult rr = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 30, 0.8, e -> hostile(p, e));
            if (rr != null && rr.getHitEntity() instanceof LivingEntity le) {
                prey = le;
                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 200, 0, false, false));
            }
        }
        int count = (el == Sigil.RAIDHO ? 3 : 1) + (multi ? 1 : 0);
        Class<? extends LivingEntity> type = switch (el) {
            case KENAZ -> org.bukkit.entity.Blaze.class;
            case ISA -> org.bukkit.entity.Snowman.class;
            case THURISAZ -> org.bukkit.entity.Breeze.class;
            case LAGUZ, SOWILO -> org.bukkit.entity.Allay.class;
            case PERTHRO -> org.bukkit.entity.Skeleton.class;
            case ALGIZ -> IronGolem.class;
            default -> strong ? org.bukkit.entity.Wolf.class : org.bukkit.entity.Vex.class;
        };
        int life = (int) (600 * durMul * (flint ? 1.5 : 1.0));
        for (int i = 0; i < count; i++) {
            Location l = at.clone().add((i % 2) * 1.2 - 0.6, 0, (i / 2) * 1.2);
            LivingEntity mob = p.getWorld().spawn(l, type, m -> {
                m.customName(MagicItems.text(el.tag() + name + " &f" + p.getName()));
                m.setCustomNameVisible(true);
                m.setPersistent(false);
                m.getPersistentDataContainer().set(summonKey, PersistentDataType.STRING, p.getUniqueId().toString());
                double scale = strong ? 1.5 : (el == Sigil.ALGIZ ? 0.7 : 1.0);
                var sa = m.getAttribute(org.bukkit.attribute.Attribute.SCALE);
                if (sa != null) {
                    sa.setBaseValue(scale);
                }
                m.getPersistentDataContainer().set(elKey, PersistentDataType.STRING, el.id);
                if (strong || flint) {
                    var mh = m.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                    if (mh != null) {
                        mh.setBaseValue(mh.getBaseValue() * (strong ? 2 : 1) * (flint ? 1.3 : 1));
                        m.setHealth(mh.getBaseValue());
                    }
                }
                m.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, life, 0, false, false));
                if (rend) {
                    m.getPersistentDataContainer().set(rendKey, PersistentDataType.BYTE, (byte) 1);
                }
                if (form == Sigil.EHWAZ) {
                    for (var at2 : new org.bukkit.attribute.Attribute[]{org.bukkit.attribute.Attribute.MOVEMENT_SPEED, org.bukkit.attribute.Attribute.FLYING_SPEED}) {
                        var ai = m.getAttribute(at2);
                        if (ai != null) {
                            ai.setBaseValue(ai.getBaseValue() * 1.8);
                        }
                    }
                }
                if (form == Sigil.TIWAZ) {
                    var ad = m.getAttribute(org.bukkit.attribute.Attribute.ATTACK_DAMAGE);
                    if (ad != null) {
                        ad.setBaseValue(ad.getBaseValue() * 1.5);
                    }
                }
                if (form == Sigil.INGWAZ || form == Sigil.JERA) {
                    m.setAI(false);
                }
                if (form == Sigil.JERA) {
                    m.setInvisible(true);
                    m.setCustomNameVisible(false);
                }
                if (m instanceof IronGolem g) {
                    g.setPlayerCreated(true);
                }
                if (m instanceof org.bukkit.entity.Wolf w) {
                    w.setOwner(p);
                }
                if (m instanceof org.bukkit.entity.Vex v) {
                    v.setLimitedLifetimeTicks(life);
                }
                if (m instanceof org.bukkit.entity.Skeleton sk) {
                    org.bukkit.inventory.ItemStack helm = new org.bukkit.inventory.ItemStack(Material.LEATHER_HELMET);
                    org.bukkit.inventory.meta.LeatherArmorMeta lm = (org.bukkit.inventory.meta.LeatherArmorMeta) helm.getItemMeta();
                    lm.setColor(org.bukkit.Color.fromRGB(0x2a1040));
                    helm.setItemMeta(lm);
                    sk.getEquipment().setHelmet(helm);
                    sk.getEquipment().setHelmetDropChance(0);
                    sk.getEquipment().setItemInMainHand(new org.bukkit.inventory.ItemStack(Material.BOW));
                    sk.getEquipment().setItemInMainHandDropChance(0);
                }
            });
            p.getWorld().spawnParticle(Particle.DUST, l.clone().add(0, 1, 0), 40, 0.5, 0.8, 0.5, 0, dust(el.color(), 1.5f));
            p.getWorld().spawnParticle(trail(el), l.clone().add(0, 1, 0), 20, 0.4, 0.6, 0.4, 0.05);
            control(p, mob, el, life, form, ward, prey, rend);
        }
        p.getWorld().playSound(at, Sound.ENTITY_EVOKER_CAST_SPELL, 1f, 0.8f);
        p.getWorld().playSound(at, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 0.8f, 1.2f);
    }

    static String summonRole(Sigil form) {
        return switch (form) {
            case ANSUZ -> "стрілець";
            case EIHWAZ -> "вартовий кола";
            case INGWAZ -> "вежа";
            case EHWAZ -> "швидкий";
            case MANNAZ -> "охоронець";
            case GEBO -> "дар союзнику";
            case TIWAZ -> "мисливець";
            case JERA -> "засідка";
            default -> "";
        };
    }

    /**
     * Поведінка призваного духа: б'є ворогів поруч, тримається підопічного, зникає за часом.
     * Форма міняє роль: стрілець і вежа стріляють стихією, вартовий кола кружляє довкола й б'є аурою,
     * охоронець не відходить від власника, мисливець переслідує позначену ціль, засідка чекає невидимою.
     */
    private void control(Player p, LivingEntity mob, Sigil el, int life, Sigil form, Player ward, LivingEntity prey, boolean rend) {
        new BukkitRunnable() {
            int t;
            double orbit;
            boolean sleeping = form == Sigil.JERA;

            @Override
            public void run() {
                t += 10;
                Player keeper = ward.isOnline() ? ward : p;
                if (!mob.isValid() || t >= life || !p.isOnline()) {
                    if (mob.isValid()) {
                        mob.getWorld().spawnParticle(Particle.DUST, mob.getLocation().add(0, 1, 0), 30, 0.5, 0.8, 0.5, 0, dust(el.color(), 1.3f));
                        mob.remove();
                    }
                    cancel();
                    return;
                }
                if (sleeping) {
                    mob.getWorld().spawnParticle(Particle.DUST, mob.getLocation().add(0, 0.1, 0), 2, 0.4, 0, 0.4, 0, dust(el.color(), 0.7f));
                    if (around(p, mob.getLocation(), 4).isEmpty()) {
                        return;
                    }
                    sleeping = false;
                    mob.setInvisible(false);
                    mob.setCustomNameVisible(true);
                    mob.setAI(true);
                    mob.getWorld().spawnParticle(Particle.EXPLOSION, mob.getLocation().add(0, 1, 0), 1);
                    mob.getWorld().spawnParticle(trail(el), mob.getLocation().add(0, 1, 0), 30, 0.6, 0.8, 0.6, 0.08);
                    mob.getWorld().playSound(mob.getLocation(), Sound.ENTITY_EVOKER_FANGS_ATTACK, 1f, 0.8f);
                }
                Location home = keeper.getLocation();
                double reach = form == Sigil.MANNAZ || form == Sigil.GEBO ? 6 : 16;
                LivingEntity best = null;
                double bd = 16 * 16;
                if (prey != null && prey.isValid() && !prey.isDead() && prey.getWorld().equals(mob.getWorld())) {
                    best = prey;
                    bd = prey.getLocation().distanceSquared(mob.getLocation());
                } else {
                    Location c = form == Sigil.MANNAZ || form == Sigil.GEBO ? home : mob.getLocation();
                    for (Entity e : c.getWorld().getNearbyEntities(c, reach, 8, reach)) {
                        double d = e.getLocation().distanceSquared(mob.getLocation());
                        if (e instanceof org.bukkit.entity.Enemy && hostile(p, e) && d < bd) {
                            bd = d;
                            best = (LivingEntity) e;
                        }
                    }
                }
                boolean sameWorld = keeper.getWorld().equals(mob.getWorld());
                if (form == Sigil.EIHWAZ && sameWorld) {
                    orbit += 0.6;
                    Location o = home.clone().add(Math.cos(orbit) * 3, 0.3, Math.sin(orbit) * 3);
                    o.setDirection(home.toVector().subtract(o.toVector()));
                    mob.teleport(o);
                    if (t % 40 == 0) {
                        for (LivingEntity le : around(p, mob.getLocation(), 3)) {
                            hit(p, el, le, 3, 1, rend);
                        }
                        mob.getWorld().spawnParticle(trail(el), mob.getLocation().add(0, 0.8, 0), 15, 1.2, 0.4, 1.2, 0.02);
                    }
                } else if (mob instanceof org.bukkit.entity.Mob m && m.hasAI()) {
                    if (best != null && (m.getTarget() == null || m.getTarget().isDead() || best == prey)) {
                        m.setTarget(best);
                    } else if (best == null && sameWorld) {
                        double d = home.distanceSquared(m.getLocation());
                        double leash = form == Sigil.MANNAZ || form == Sigil.GEBO ? 16 : 36;
                        if (d > 24 * 24) {
                            m.teleport(home);
                        } else if (d > leash) {
                            m.getPathfinder().moveTo(home);
                        }
                    }
                }
                // стрілець і вежа: снаряди стихії з духа
                if ((form == Sigil.ANSUZ && t % 30 == 0 || form == Sigil.INGWAZ && t % 20 == 0) && best != null && bd < 16 * 16) {
                    Location from = mob.getEyeLocation();
                    Vector dir = best.getLocation().add(0, best.getHeight() / 2, 0).toVector().subtract(from.toVector());
                    bolt(p, from.clone().add(dir.clone().normalize().multiply(0.6)), el.color(), dir, 1.2, 20, trail(el),
                            loc -> loc.getWorld().spawnParticle(trail(el), loc, 5, 0.1, 0.1, 0.1, 0.02),
                            le -> hit(p, el, le, 3, 1, rend));
                }
                // духи без власної атаки
                if (t % 30 == 0) {
                    if (el == Sigil.LAGUZ && keeper.getWorld().equals(mob.getWorld()) && home.distanceSquared(mob.getLocation()) < 144) {
                        healPlayers(p, mob.getLocation(), 6, 3);
                        line(mob.getLocation().add(0, 0.5, 0), keeper.getLocation().add(0, 1, 0), dust(el.color(), 0.9f));
                    } else if ((el == Sigil.SOWILO || el == Sigil.THURISAZ) && best != null && bd < 100) {
                        line(mob.getLocation().add(0, 0.6, 0), best.getLocation().add(0, 1, 0), dust(el.color(), 1.1f));
                        if (el == Sigil.THURISAZ) {
                            best.getWorld().strikeLightningEffect(best.getLocation());
                            pl.hallow.zap(best, 5, p);
                        } else {
                            pl.hallow.zap(best, undead(best) ? 8 : 4, p);
                            best.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, false, false));
                        }
                    }
                }
            }
        }.runTaskTimer(pl.plugin, 10L, 10L);
    }

    /** Кремнієвий Ніж: удар по власному духу приносить його в жертву вибухом його стихії. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSacrifice(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity mob)) {
            return;
        }
        String owner = mob.getPersistentDataContainer().get(summonKey, PersistentDataType.STRING);
        if (owner == null || !owner.equals(p.getUniqueId().toString())
                || pl.items.focusOf(p.getInventory().getItemInMainHand()) != Focus.FLINT) {
            return;
        }
        e.setCancelled(true);
        Sigil el = Sigil.of(mob.getPersistentDataContainer().get(elKey, PersistentDataType.STRING));
        if (el == null) {
            el = Sigil.PERTHRO;
        }
        Location c = mob.getLocation().add(0, 0.8, 0);
        double power = 4 + mob.getHealth() * 0.4;
        mob.getWorld().spawnParticle(Particle.EXPLOSION, c, 2, 0.3, 0.3, 0.3, 0);
        mob.getWorld().spawnParticle(trail(el), c, 60, 1.6, 1, 1.6, 0.1);
        mob.getWorld().spawnParticle(Particle.DUST, c, 50, 1.5, 1, 1.5, 0, dust(el.color(), 1.6f));
        mob.getWorld().spawnParticle(Particle.BLOCK, c, 30, 0.4, 0.4, 0.4, 0, Material.REDSTONE_BLOCK.createBlockData());
        mob.getWorld().playSound(c, Sound.ENTITY_WARDEN_HEARTBEAT, 1.2f, 0.6f);
        mob.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
        for (LivingEntity le : around(p, c, 4.5)) {
            hit(p, el, le, power, 1.5, true);
        }
        mob.remove();
        pl.actionbar(p, "&4Жертву прийнято: " + el.tag() + el.title + " &4вибухає (" + Flow.f(power) + " шкоди).");
    }

    /** Шипи (Хагалаз на бафі) і розривні удари духів (Хагалаз у призові). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRend(EntityDamageByEntityEvent e) {
        Entity damager = e.getDamager();
        if (damager instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Entity sh) {
            damager = sh;
        }
        if (e.getEntity() instanceof Player t && damager instanceof LivingEntity att && !att.equals(t)) {
            Long until = thorns.get(t.getUniqueId());
            if (until != null) {
                if (until < System.currentTimeMillis()) {
                    thorns.remove(t.getUniqueId());
                } else {
                    Vector away = att.getLocation().toVector().subtract(t.getLocation().toVector()).setY(0);
                    if (away.lengthSquared() > 0.01) {
                        att.setVelocity(away.normalize().multiply(1.2).setY(0.45));
                    }
                    att.damage(2, t);
                    att.getWorld().spawnParticle(Particle.CRIT, att.getLocation().add(0, 1, 0), 12, 0.3, 0.5, 0.3, 0.3);
                }
            }
        }
        if (damager.getPersistentDataContainer().has(rendKey, PersistentDataType.BYTE) && e.getEntity() instanceof LivingEntity victim) {
            Vector away = victim.getLocation().toVector().subtract(damager.getLocation().toVector()).setY(0);
            if (away.lengthSquared() > 0.01) {
                victim.setVelocity(victim.getVelocity().add(away.normalize().multiply(0.9).setY(0.4)));
            }
            victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1, 0), 10, 0.3, 0.5, 0.3, 0.3);
        }
    }

    // ================================================================== нові іменні заклинання

    private Location lookPoint(Player p, double range) {
        RayTraceResult r = p.getWorld().rayTraceBlocks(p.getEyeLocation(), p.getLocation().getDirection(), range, org.bukkit.FluidCollisionMode.NEVER, true);
        if (r != null) {
            return r.getHitPosition().toLocation(p.getWorld());
        }
        Location l = p.getLocation().add(Caster.flat(p.getLocation().getDirection()).multiply(10));
        Block b = l.getBlock();
        for (int i = 0; i < 20 && b.isPassable() && b.getY() > l.getWorld().getMinHeight(); i++) {
            b = b.getRelative(0, -1, 0);
        }
        return b.getLocation().add(0.5, 1, 0.5);
    }

    private void starfall(Player p) {
        Location c = lookPoint(p, 30);
        Particle.DustOptions gold = dust(org.bukkit.Color.fromRGB(0xfff0a0), 1.6f);
        p.getWorld().playSound(c, Sound.BLOCK_BEACON_POWER_SELECT, 1f, 1.6f);
        java.util.Random rnd = new java.util.Random();
        for (int i = 0; i < 15; i++) {
            Location target = c.clone().add(rnd.nextGaussian() * 3, 0, rnd.nextGaussian() * 3);
            Bukkit.getScheduler().runTaskLater(pl.plugin, () -> new BukkitRunnable() {
                final Location pos = target.clone().add(rnd.nextDouble() * 4 - 2, 18, rnd.nextDouble() * 4 - 2);
                final Vector step = target.toVector().subtract(pos.toVector()).multiply(1 / 12.0);
                int t;

                @Override
                public void run() {
                    pos.add(step);
                    pos.getWorld().spawnParticle(Particle.DUST, pos, 4, 0.1, 0.1, 0.1, 0, gold);
                    pos.getWorld().spawnParticle(Particle.END_ROD, pos, 2, 0.05, 0.05, 0.05, 0.01);
                    if (++t >= 12) {
                        pos.getWorld().spawnParticle(Particle.EXPLOSION, pos, 1);
                        pos.getWorld().spawnParticle(Particle.END_ROD, pos, 25, 0.3, 0.3, 0.3, 0.2);
                        pos.getWorld().spawnParticle(Particle.FIREWORK, pos, 15, 0.2, 0.2, 0.2, 0.15);
                        pos.getWorld().playSound(pos, Sound.ENTITY_FIREWORK_ROCKET_BLAST, 0.8f, 1.2f);
                        for (LivingEntity le : around(p, pos, 2.5)) {
                            pl.hallow.zap(le, undead(le) ? 10 : 5, p);
                            le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 100, 0, false, false));
                        }
                        cancel();
                    }
                }
            }.runTaskTimer(pl.plugin, 0L, 1L), i * 4L);
        }
    }

    private void spearRain(Player p, double mul) {
        Location c = lookPoint(p, 30);
        java.util.Random rnd = new java.util.Random();
        p.getWorld().playSound(c, Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.6f);
        for (int i = 0; i < 24; i++) {
            Location target = c.clone().add(rnd.nextDouble() * 8 - 4, 0, rnd.nextDouble() * 8 - 4);
            Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                Location start = target.clone().add(0, 14, 0);
                org.bukkit.entity.ItemDisplay spear = start.getWorld().spawn(start, org.bukkit.entity.ItemDisplay.class, d -> {
                    d.setItemStack(new org.bukkit.inventory.ItemStack(Material.TRIDENT));
                    d.setPersistent(false);
                    d.setTeleportDuration(1);
                    d.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(),
                            new org.joml.AxisAngle4f((float) Math.toRadians(135), 0, 0, 1), new org.joml.Vector3f(1.4f), new org.joml.AxisAngle4f()));
                });
                new BukkitRunnable() {
                    int t;

                    @Override
                    public void run() {
                        Location next = spear.getLocation().add(0, -1.6, 0);
                        if (++t > 12 || next.getY() <= target.getY()) {
                            target.getWorld().spawnParticle(Particle.SNOWFLAKE, target.clone().add(0, 0.3, 0), 12, 0.3, 0.2, 0.3, 0.05);
                            target.getWorld().spawnParticle(Particle.ITEM_SNOWBALL, target, 6, 0.2, 0.1, 0.2, 0.05);
                            target.getWorld().playSound(target, Sound.BLOCK_GLASS_BREAK, 0.4f, 1.6f);
                            for (LivingEntity le : around(p, target, 1.4)) {
                                pl.hallow.zap(le, 4 * mul, p);
                                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 40, 1, false, true));
                            }
                            spear.remove();
                            cancel();
                            return;
                        }
                        spear.teleport(next);
                    }
                }.runTaskTimer(pl.plugin, 1L, 1L);
            }, i * 2L);
        }
    }

    private void slam(Player p) {
        RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getLocation().getDirection(), 20, 0.8, e -> hostile(p, e));
        if (r == null || !(r.getHitEntity() instanceof LivingEntity target)) {
            shockwave(p, lookPoint(p, 20), null);
            return;
        }
        target.setVelocity(new Vector(0, 1.5, 0));
        target.getWorld().spawnParticle(Particle.DUST, target.getLocation(), 30, 0.5, 0.2, 0.5, 0, dust(Sigil.ALGIZ.color(), 1.5f));
        target.getWorld().playSound(target.getLocation(), Sound.ENTITY_WARDEN_ATTACK_IMPACT, 0.8f, 1.2f);
        new BukkitRunnable() {
            int t;
            boolean down;

            @Override
            public void run() {
                t++;
                if (!target.isValid()) {
                    cancel();
                    return;
                }
                if (!down && t >= 12) {
                    down = true;
                    target.setVelocity(new Vector(0, -3.2, 0));
                    target.getWorld().spawnParticle(Particle.CLOUD, target.getLocation(), 10, 0.3, 0.3, 0.3, 0.05);
                } else if (down && (target.isOnGround() || t > 40)) {
                    pl.hallow.zap(target, 8, p);
                    shockwave(p, target.getLocation(), target);
                    cancel();
                }
            }
        }.runTaskTimer(pl.plugin, 1L, 1L);
    }

    private void shockwave(Player p, Location at, LivingEntity skip) {
        Block ground = at.clone().add(0, -0.5, 0).getBlock();
        BlockData bd = ground.getType().isSolid() ? ground.getBlockData() : Material.STONE.createBlockData();
        at.getWorld().spawnParticle(Particle.BLOCK, at, 80, 1.5, 0.3, 1.5, 0.2, bd);
        at.getWorld().spawnParticle(Particle.EXPLOSION, at, 2, 0.5, 0.1, 0.5, 0);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.9f, 0.6f);
        at.getWorld().playSound(at, Sound.BLOCK_ANVIL_LAND, 0.6f, 0.5f);
        for (LivingEntity le : around(p, at, 4)) {
            if (le.equals(skip)) {
                continue;
            }
            pl.hallow.zap(le, 4, p);
            Vector away = le.getLocation().toVector().subtract(at.toVector()).setY(0);
            if (away.lengthSquared() > 0.01) {
                le.setVelocity(away.normalize().multiply(1.2).setY(0.5));
            }
        }
    }

    private void repulse(Player p) {
        Location c = p.getLocation();
        for (LivingEntity le : around(p, c, 8)) {
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            away = away.lengthSquared() < 0.01 ? new Vector(1, 0, 0) : away.normalize();
            le.setVelocity(away.multiply(2.2).setY(0.7));
            pl.hallow.zap(le, 3, p);
        }
        for (int k = 1; k <= 4; k++) {
            final double r = k * 2;
            Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                for (int a = 0; a < 24; a++) {
                    double ang = a * Math.PI / 12;
                    c.getWorld().spawnParticle(Particle.GUST, c.clone().add(Math.cos(ang) * r, 0.6, Math.sin(ang) * r), 1, 0, 0, 0, 0);
                }
            }, k * 2L);
        }
        p.getWorld().playSound(c, Sound.ENTITY_BREEZE_WIND_BURST, 1f, 0.6f);
        p.getWorld().playSound(c, Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1f, 0.8f);
    }
}
