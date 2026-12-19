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

/** Ефекти 16 заклинань і 4 комбінацій. Чорнові числа - тут. */
final class Effects implements Listener {
    private final Magic pl;
    private final NamespacedKey summonKey;
    /** Барʼєр: скільки шкоди ще поглине і до коли; чи морозить нападника (комбінація). */
    private final Map<UUID, double[]> barriers = new HashMap<>();
    private final Set<UUID> frostBarrier = new HashSet<>();
    private final Map<UUID, BukkitRunnable> lights = new HashMap<>();

    Effects(Magic pl) {
        this.pl = pl;
        this.summonKey = new NamespacedKey(pl.plugin, "magic_summon");
    }

    void stop() {
        for (BukkitRunnable r : lights.values()) {
            r.cancel();
        }
        lights.clear();
        for (World w : Bukkit.getWorlds()) {
            for (IronGolem g : w.getEntitiesByClass(IronGolem.class)) {
                if (g.getPersistentDataContainer().has(summonKey, PersistentDataType.STRING)) {
                    g.remove();
                }
            }
        }
    }

    /** Кастує всі гліфи пергаменту по черзі, з паузою в пів секунди між ними. */
    void cast(Player p, Caster.Plan plan, Focus focus) {
        List<Spell> order = plan.order();
        castOne(p, order.get(0), plan.combo(), focus);
        for (int i = 1; i < order.size(); i++) {
            Spell s = order.get(i);
            Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                if (p.isOnline() && !p.isDead()) {
                    castOne(p, s, null, focus);
                }
            }, 10L * i);
        }
    }

    private void castOne(Player p, Spell s, Combo combo, Focus focus) {
        if (focus != Focus.SILENCE) {
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_CAST_SPELL, 0.7f, 1.2f);
        }
        switch (s) {
            case SPARK -> spark(p, focus);
            case SHADOW_STEP -> shadowStep(p, combo == Combo.SPARK_STEP);
            case LIGHT -> light(p);
            case MEND -> mend(p, combo == Combo.MEND_LIGHT);
            case WIND -> wind(p);
            case WEB -> web(p);
            case ECHO -> echo(p);
            case FROST_GRIP -> frostGrip(p, focus == Focus.FROST ? 1.5 : 1.0);
            case BARRIER -> barrier(p, combo == Combo.BARRIER_FROST);
            case STONE_SKIN -> stoneSkin(p);
            case CHAIN_LIGHTNING -> chainLightning(p, focus == Focus.COPPER ? 1.2 : 1.0);
            case FIREBALL -> fireball(p, focus == Focus.ASH ? 1.25 : 1.0, combo == Combo.FIRE_STORM);
            case STORM_CALL -> stormCall(p, focus == Focus.COPPER ? 1.2 : 1.0);
            case TIME_RIFT -> timeRift(p);
            case GUARDIAN -> guardian(p);
            case STEP_GATE -> stepGate(p);
        }
    }

    // ================================================================== допоміжне

    private boolean hostile(Player caster, Entity e) {
        if (!(e instanceof LivingEntity le) || e.equals(caster) || le.isDead() || e instanceof ArmorStand) {
            return false;
        }
        if (e instanceof Player other) {
            return pl.getConfig().getBoolean("pvp", false) && other.getGameMode() != org.bukkit.GameMode.SPECTATOR;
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

    private static boolean undead(Entity e) {
        return e instanceof Zombie || e instanceof AbstractSkeleton || e instanceof Phantom || e instanceof Wither
                || e instanceof Zoglin || e.getType().name().contains("SKELETON_HORSE") || e.getType().name().contains("ZOMBIE_HORSE");
    }

    private static Particle.DustOptions dust(Spell s, float size) {
        return new Particle.DustOptions(s.color(), size);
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
        Location start = p.getEyeLocation().add(p.getLocation().getDirection().multiply(0.4));
        Vector dir = p.getLocation().getDirection().normalize();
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
                w.spawnParticle(Particle.DUST, pos, 3, 0.05, 0.05, 0.05, 0, dust(s, 1.2f));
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

    private void spark(Player p, Focus f) {
        double dmg = 4 * (f == Focus.ASH ? 1.25 : 1.0);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.4f);
        bolt(p, Spell.SPARK, 1.4, 20, Particle.FLAME,
                loc -> loc.getWorld().spawnParticle(Particle.SMOKE, loc, 6, 0.1, 0.1, 0.1, 0.02),
                le -> {
                    le.damage(dmg, p);
                    le.setFireTicks(Math.max(le.getFireTicks(), 60));
                    le.getWorld().spawnParticle(Particle.FLAME, le.getLocation().add(0, 1, 0), 15, 0.3, 0.4, 0.3, 0.03);
                });
    }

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
                at.getWorld().spawnParticle(Particle.DUST, at.clone().add(0, 0.2, 0), 4, 0.3, 0.05, 0.3, 0, dust(Spell.SPARK, 1.0f));
                List<LivingEntity> near = around(p, at, 2.0);
                if (!near.isEmpty() || t >= 160) {
                    at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
                    at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.3f);
                    for (LivingEntity le : around(p, at, 3.0)) {
                        le.damage(6, p);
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

    private void wind(Player p) {
        Vector dir = p.getLocation().getDirection().normalize();
        Location eye = p.getEyeLocation();
        for (Entity e : p.getNearbyEntities(6, 4, 6)) {
            if (!hostile(p, e)) {
                continue;
            }
            Vector to = e.getLocation().add(0, 1, 0).toVector().subtract(eye.toVector());
            if (to.length() > 6 || to.clone().normalize().dot(dir) < 0.5) {
                continue;
            }
            e.setVelocity(Caster.flat(to).multiply(1.6).setY(0.45));
        }
        for (int i = 1; i <= 5; i++) {
            p.getWorld().spawnParticle(Particle.GUST, eye.clone().add(dir.clone().multiply(i * 1.1)), 1, 0.2 * i, 0.2 * i, 0.2 * i, 0);
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 0.8f, 1.0f);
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
            cur.damage(6 * mul, p);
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
                le.damage(14 * mul * Math.max(0.35, 1 - d / 6), p);
                le.setFireTicks(Math.max(le.getFireTicks(), 80));
                le.setVelocity(le.getLocation().toVector().subtract(at.toVector()).normalize().multiply(0.8).setY(0.4));
            }
            if (storm) {
                Bukkit.getScheduler().runTaskLater(pl.plugin, () -> {
                    w.strikeLightningEffect(at);
                    for (LivingEntity le : around(p, at, 3)) {
                        le.damage(8, p);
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
                    t.damage(8 * mul, p);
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
            golem.customName(MagicItems.text("&7Дух-страж &f" + p.getName()));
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
        if (e.getEntity().getPersistentDataContainer().has(summonKey, PersistentDataType.STRING) && e.getTarget() instanceof Player) {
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
}
