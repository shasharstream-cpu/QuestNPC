package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Бойова логіка 17 Потоків. Кожне спрацювання бере енергію з аметистів; без енергії гліф мовчить.
 * Гліфи діють і проти гравців (PvP), але вибухи й хвилі зачіпають гравця лише тоді,
 * коли ви з ним щойно билися.
 */
final class Combat implements Listener {

    private final QuestGlyphs pl;
    private final Keys k;

    /** Сира шкода до броні, записана на початку обробки події. */
    private final Map<EntityDamageEvent, Double> raw = new WeakHashMap<>();
    /** Хто з ким бився останнім часом (для PvP-зачіпання вибухами). */
    private final Map<UUID, Map<UUID, Long>> fights = new HashMap<>();
    /** Шкала «Жар»: гравець -> Потік -> [час, шкода, нападник?]. */
    private final Map<UUID, Map<Flow, Deque<Hit>>> heat = new HashMap<>();
    private final Map<UUID, Map<Flow, Long>> heatReady = new HashMap<>();
    /** Регресія III: ціль бере більше шкоди до цього часу. */
    private final Map<UUID, Long> vulnerable = new HashMap<>();
    /** Подорож III: наступний удар критичний до цього часу. */
    private final Map<UUID, Long> critReady = new HashMap<>();
    /** Гравітація III: лічильник ударів. Іній III: [ціль, удари поспіль]. */
    private final Map<UUID, Integer> gravityHits = new HashMap<>();
    private final Map<UUID, Object[]> frostChain = new HashMap<>();
    /** Постійні Потоки (Ковзання, Течія): коли востаннє заплатили енергією. */
    private final Map<UUID, Map<Flow, Long>> paid = new HashMap<>();
    /** Кому ми дали подвійний стрибок (allowFlight). */
    private final Set<UUID> doubleJump = new HashSet<>();
    /** Наша власна шкода (вибухи й удари): не рахуємо як новий удар гравця. */
    boolean striking;

    private record Hit(long at, double amount, UUID from) {
    }

    Combat(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    void start() {
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 10L, 10L);
    }

    void stop() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            clear(p);
        }
    }

    // ============================================================ хто ворог

    static Player attacker(Entity damager) {
        if (damager instanceof Player p) {
            return p;
        }
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) {
            return p;
        }
        return null;
    }

    static LivingEntity livingAttacker(Entity damager) {
        if (damager instanceof Projectile pr && pr.getShooter() instanceof LivingEntity le) {
            return le;
        }
        return damager instanceof LivingEntity le ? le : null;
    }

    private void fought(Player a, Player b) {
        long now = System.currentTimeMillis();
        fights.computeIfAbsent(a.getUniqueId(), x -> new HashMap<>()).put(b.getUniqueId(), now);
        fights.computeIfAbsent(b.getUniqueId(), x -> new HashMap<>()).put(a.getUniqueId(), now);
    }

    private boolean inFight(Player a, Player b) {
        Long t = fights.getOrDefault(a.getUniqueId(), Map.of()).get(b.getUniqueId());
        return t != null && System.currentTimeMillis() - t < pl.getConfig().getInt("pvp.fight-seconds", 15) * 1000L;
    }

    /** Ворог для вибухів, хвиль і ударів по площі. */
    boolean isFoe(Entity e, Player p) {
        if (!(e instanceof LivingEntity le) || e.equals(p) || e instanceof ArmorStand || le.isInvulnerable() || le.isDead()) {
            return false;
        }
        if (e instanceof Player other) {
            return pl.getConfig().getBoolean("pvp.enabled", true) && e.getWorld().getPVP() && inFight(p, other)
                    && other.getGameMode() != GameMode.CREATIVE && other.getGameMode() != GameMode.SPECTATOR && PvpGuard.allowed(pl, p, other);
        }
        PersistentDataContainer pdc = e.getPersistentDataContainer();
        if (pdc.has(k.qAlly, PersistentDataType.BYTE) || pdc.has(k.qOwner, PersistentDataType.STRING)) {
            return false;
        }
        if (e instanceof Tameable t && t.isTamed()) {
            return false;
        }
        if (pdc.has(k.qCreature, PersistentDataType.STRING) || e instanceof Enemy) {
            return true;
        }
        return e instanceof Mob m && p.equals(m.getTarget());
    }

    List<LivingEntity> foesNear(Player p, Location c, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity en : c.getWorld().getNearbyEntities(c, r, r, r)) {
            if (isFoe(en, p) && en.getLocation().distanceSquared(c) <= r * r) {
                out.add((LivingEntity) en);
            }
        }
        return out;
    }

    void hurt(LivingEntity le, double dmg, Player p) {
        striking = true;
        try {
            le.damage(dmg, p);
        } finally {
            striking = false;
        }
    }

    private boolean pay(Player p, Flow f) {
        return pl.energy.consume(p, f.cost());
    }

    private static void effect(LivingEntity le, PotionEffectType t, int ticks, int amp) {
        le.addPotionEffect(new PotionEffect(t, ticks, amp, false, true, true));
    }

    // ============================================================ удар гравця

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRaw(EntityDamageEvent e) {
        raw.put(e, e.getDamage());
        if (e instanceof EntityDamageByEntityEvent be && e.getEntity() instanceof Player victim) {
            Player a = attacker(be.getDamager());
            if (a != null && !a.equals(victim)) {
                fought(a, victim);
            }
        }
    }

    /** Ентропія (+шкода), Подорож III (крит), Регресія III (вразливість цілі). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        Long vul = vulnerable.get(victim.getUniqueId());
        if (vul != null) {
            if (System.currentTimeMillis() < vul) {
                e.setDamage(e.getDamage() * (1.0 + Flow.REGRESSION.num("vulnerable", 10) / 100.0));
            } else {
                vulnerable.remove(victim.getUniqueId());
            }
        }
        Player p = attacker(e.getDamager());
        if (p == null || victim.equals(p) || striking) {
            return;
        }
        Map<Flow, List<Integer>> w = pl.gear.weapon(p);
        if (w.isEmpty()) {
            return;
        }
        double ent = Gear.sum(w, Flow.ENTROPY);
        if (ent > 0 && pay(p, Flow.ENTROPY)) {
            e.setDamage(e.getDamage() * (1.0 + ent / 100.0));
        }
        Long crit = critReady.remove(p.getUniqueId());
        if (crit != null && System.currentTimeMillis() < crit && e.getDamager() instanceof Player) {
            e.setDamage(e.getDamage() * Flow.JOURNEY.num("crit", 1.5));
            victim.getWorld().spawnParticle(Particle.CRIT, victim.getLocation().add(0, 1, 0), 20, 0.3, 0.4, 0.3, 0.3);
            p.playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.8f);
        }
    }

    /** Решта Потоків зброї - від удару, що реально пройшов. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttackDone(EntityDamageByEntityEvent e) {
        Player p = attacker(e.getDamager());
        if (p == null || striking || !(e.getEntity() instanceof LivingEntity victim) || victim.equals(p)) {
            return;
        }
        double dealt = Math.max(0.0, e.getFinalDamage());
        Map<Flow, List<Integer>> w = pl.gear.weapon(p);
        if (w.isEmpty() || dealt <= 0) {
            return;
        }
        boolean melee = e.getDamager() instanceof Player;
        // Прогресія: лікування
        double prog = Gear.sum(w, Flow.PROGRESSION);
        if (prog > 0 && !p.isDead() && pay(p, Flow.PROGRESSION)) {
            AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
            double max = mh == null ? 20.0 : mh.getValue();
            p.setHealth(Math.min(max, p.getHealth() + dealt * prog / 100.0));
            victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 3, 0.2, 0.3, 0.2, 0.05);
        }
        // Регресія: іссушення
        int reg = Gear.max(w, Flow.REGRESSION);
        if (reg > 0 && pay(p, Flow.REGRESSION)) {
            effect(victim, PotionEffectType.WITHER, (int) (Flow.REGRESSION.v(reg) * 20), 0);
            if (reg >= 3) {
                vulnerable.put(victim.getUniqueId(), System.currentTimeMillis() + (long) (Flow.REGRESSION.v(reg) * 1000));
            }
            pl.visuals.holo(victim, Flow.REGRESSION, reg, p);
        }
        // Іній: сповільнення, III - заморозка
        int frost = Gear.max(w, Flow.FROST);
        if (frost > 0 && pay(p, Flow.FROST)) {
            effect(victim, PotionEffectType.SLOWNESS, (int) (Flow.FROST.v(frost) * 20), frost >= 2 ? 1 : 0);
            victim.getWorld().spawnParticle(Particle.SNOWFLAKE, victim.getLocation().add(0, 1, 0), 8, 0.3, 0.4, 0.3, 0.02);
            if (frost >= 3) {
                Object[] ch = frostChain.get(p.getUniqueId());
                int n = ch != null && victim.getUniqueId().equals(ch[0]) ? (int) ch[1] + 1 : 1;
                if (n >= (int) Flow.FROST.num("hits", 3)) {
                    int ticks = (int) (Flow.FROST.num("freeze-seconds", 1) * 20);
                    effect(victim, PotionEffectType.SLOWNESS, ticks, 9);
                    victim.setFreezeTicks(Math.max(victim.getFreezeTicks(), victim.getMaxFreezeTicks()));
                    victim.getWorld().playSound(victim.getLocation(), Sound.BLOCK_GLASS_PLACE, 1f, 0.6f);
                    pl.visuals.holo(victim, Flow.FROST, frost, p);
                    n = 0;
                }
                frostChain.put(p.getUniqueId(), new Object[]{victim.getUniqueId(), n});
            }
        }
        // Гравітація: притягнути до себе
        int grav = Gear.max(w, Flow.GRAVITY);
        if (grav > 0 && melee && pay(p, Flow.GRAVITY)) {
            double force = Flow.GRAVITY.v(grav);
            Bukkit.getScheduler().runTask(pl, () -> pull(victim, p.getLocation(), force));
            if (grav >= 2) {
                effect(victim, PotionEffectType.SLOWNESS, (int) (Flow.GRAVITY.x("slow-seconds", grav, 0, 2, 2) * 20), 0);
            }
            if (grav >= 3) {
                int n = gravityHits.merge(p.getUniqueId(), 1, Integer::sum);
                if (n >= (int) Flow.GRAVITY.num("every", 5)) {
                    gravityHits.put(p.getUniqueId(), 0);
                    double r = Flow.GRAVITY.num("radius", 3);
                    for (LivingEntity le : foesNear(p, victim.getLocation(), r)) {
                        if (!le.equals(victim)) {
                            Bukkit.getScheduler().runTask(pl, () -> pull(le, victim.getLocation(), 0.9));
                        }
                    }
                    victim.getWorld().spawnParticle(Particle.REVERSE_PORTAL, victim.getLocation().add(0, 1, 0), 40, r * 0.5, 0.5, r * 0.5, 0.05);
                    victim.getWorld().playSound(victim.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 0.5f);
                    pl.visuals.holo(victim, Flow.GRAVITY, grav, p);
                }
            }
        }
        // Буря: блискавка
        int storm = Gear.max(w, Flow.STORM);
        if (storm > 0) {
            double chance = Flow.STORM.v(storm);
            if (storm >= 3 && victim.getWorld().isThundering()) {
                chance *= 2;
            }
            if (Math.random() * 100 < chance && pay(p, Flow.STORM)) {
                double dmg = Flow.STORM.x("damage", storm, 4, 5, 6);
                Bukkit.getScheduler().runTask(pl, () -> {
                    if (victim.isValid() && !victim.isDead()) {
                        victim.getWorld().strikeLightningEffect(victim.getLocation());
                        hurt(victim, dmg, p);
                        pl.visuals.holo(victim, Flow.STORM, storm, p);
                    }
                });
            }
        }
        // Подорож: телепорт за спину цілі
        int jour = Gear.max(w, Flow.JOURNEY);
        if (jour > 0 && melee && Math.random() * 100 < Flow.JOURNEY.v(jour)) {
            Bukkit.getScheduler().runTask(pl, () -> {
                if (victim.isValid() && !victim.isDead() && p.isOnline() && behind(p, victim) && pay(p, Flow.JOURNEY)) {
                    if (jour >= 3) {
                        critReady.put(p.getUniqueId(), System.currentTimeMillis() + 3000);
                    }
                    pl.visuals.holo(victim, Flow.JOURNEY, jour, p);
                }
            });
        }
    }

    private static void pull(LivingEntity le, Location to, double force) {
        if (!le.isValid() || le.isDead()) {
            return;
        }
        Vector v = to.toVector().subtract(le.getLocation().toVector());
        v.setY(0);
        if (v.lengthSquared() < 1.0) {
            return;
        }
        le.setVelocity(v.normalize().multiply(force).setY(0.25));
        le.getWorld().spawnParticle(Particle.REVERSE_PORTAL, le.getLocation().add(0, 1, 0), 10, 0.2, 0.4, 0.2, 0.02);
    }

    /** Телепорт за спину цілі, якщо там безпечно. */
    private boolean behind(Player p, LivingEntity victim) {
        Location vl = victim.getLocation();
        Vector dir = vl.getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            dir = vl.toVector().subtract(p.getLocation().toVector()).setY(0);
        }
        if (dir.lengthSquared() < 0.01) {
            return false;
        }
        Location to = vl.clone().subtract(dir.normalize().multiply(1.3));
        Block feet = to.getBlock();
        if (!feet.isPassable() || !feet.getRelative(0, 1, 0).isPassable() || feet.getRelative(0, -1, 0).isPassable()) {
            return false;
        }
        Vector look = vl.toVector().subtract(to.toVector());
        to.setDirection(look);
        Location from = p.getLocation();
        p.getWorld().spawnParticle(Particle.PORTAL, from.add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.2);
        p.teleport(to);
        p.getWorld().spawnParticle(Particle.REVERSE_PORTAL, to.clone().add(0, 1, 0), 30, 0.3, 0.5, 0.3, 0.05);
        p.getWorld().playSound(to, Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f, 1.4f);
        return true;
    }

    // ============================================================ шкода по гравцю

    /** Зчеплення (-шкода) і Легкість (падіння). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        Map<Flow, List<Integer>> a = pl.gear.armor(p);
        if (a.isEmpty()) {
            return;
        }
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL) {
            double cut = Math.min(100, Gear.sum(a, Flow.LIGHTNESS));
            if (cut > 0 && pay(p, Flow.LIGHTNESS)) {
                if (cut >= 100) {
                    e.setCancelled(true);
                    return;
                }
                e.setDamage(e.getDamage() * (1.0 - cut / 100.0));
            }
        }
        double adh = Math.min(Flow.ADHESION.num("cap", 60), Gear.sum(a, Flow.ADHESION));
        if (adh > 0 && pay(p, Flow.ADHESION)) {
            e.setDamage(e.getDamage() * (1.0 - adh / 100.0));
        }
    }

    /** Світло й шкала «Жар» (Детонація, Імпульс, Луна). */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurtDone(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        Map<Flow, List<Integer>> a = pl.gear.armor(p);
        if (a.isEmpty()) {
            return;
        }
        LivingEntity from = e instanceof EntityDamageByEntityEvent be ? livingAttacker(be.getDamager()) : null;
        if (from != null && from.equals(p)) {
            from = null;
        }
        int light = Gear.max(a, Flow.LIGHT);
        if (light > 0 && from != null && !striking && pay(p, Flow.LIGHT)) {
            effect(from, PotionEffectType.GLOWING, (int) (Flow.LIGHT.v(light) * 20), 0);
            if (light >= 3) {
                effect(from, PotionEffectType.BLINDNESS, 40, 0);
            }
            from.getWorld().spawnParticle(Particle.END_ROD, from.getLocation().add(0, 1, 0), 8, 0.3, 0.4, 0.3, 0.03);
        }
        if (!a.containsKey(Flow.DETONATION) && !a.containsKey(Flow.IMPULSE) && !a.containsKey(Flow.ECHO)) {
            return;
        }
        double fin = Math.max(0.0, e.getFinalDamage());
        double rawD = raw.getOrDefault(e, e.getDamage());
        long now = System.currentTimeMillis();
        long win = pl.heatWindow() * 1000L;
        Map<Flow, Deque<Hit>> m = heat.computeIfAbsent(p.getUniqueId(), x -> new EnumMap<>(Flow.class));
        Map<Flow, Long> ready = heatReady.computeIfAbsent(p.getUniqueId(), x -> new EnumMap<>(Flow.class));
        double best = 0;
        boolean anyReady = false;
        for (Flow f : new Flow[]{Flow.DETONATION, Flow.IMPULSE, Flow.ECHO}) {
            int lvl = Gear.max(a, f);
            if (lvl == 0) {
                continue;
            }
            double amount = switch (f) {
                case IMPULSE -> Math.max(0.0, rawD - fin);
                case ECHO -> fin;
                default -> rawD;
            };
            Deque<Hit> dq = m.computeIfAbsent(f, x -> new ArrayDeque<>());
            if (amount > 0) {
                dq.addLast(new Hit(now, amount, from == null ? null : from.getUniqueId()));
            }
            while (!dq.isEmpty() && now - dq.peekFirst().at() > win) {
                dq.pollFirst();
            }
            double sum = 0;
            for (Hit h : dq) {
                sum += h.amount();
            }
            double threshold = Math.max(1, f.num("threshold", f == Flow.DETONATION ? 25 : f == Flow.IMPULSE ? 15 : 12));
            boolean cd = now < ready.getOrDefault(f, 0L);
            if (sum >= threshold && !cd) {
                if (!pay(p, f)) {
                    continue;
                }
                ready.put(f, now + pl.getConfig().getInt("heat.cooldown", 10) * 1000L);
                List<Hit> hits = new ArrayList<>(dq);
                dq.clear();
                Bukkit.getScheduler().runTask(pl, () -> fire(p, f, lvl, hits));
                continue;
            }
            if (!cd) {
                anyReady = true;
                best = Math.max(best, sum / threshold);
            }
        }
        if (best > 0 && anyReady) {
            p.sendActionBar(pl.text("&6Жар " + bar(Math.min(1.0, best))));
        }
    }

    static String bar(double frac) {
        int n = (int) Math.round(Math.max(0, Math.min(1, frac)) * 10);
        return "&6" + "▮".repeat(n) + "&8" + "▯".repeat(10 - n);
    }

    private void fire(Player p, Flow f, int lvl, List<Hit> hits) {
        if (!p.isOnline() || p.isDead()) {
            return;
        }
        Location c = p.getLocation();
        pl.visuals.holo(p, f, lvl, p);
        p.sendActionBar(pl.text(f.color() + "&l" + f.title + "!"));
        switch (f) {
            case DETONATION -> {
                double r = Flow.DETONATION.x("radius", lvl, 3, 4, 5);
                double dmg = Flow.DETONATION.v(lvl);
                for (int i = 0; i < 48; i++) {
                    double ang = Math.PI * 2 * i / 48;
                    for (double d = 1.0; d <= r; d += 1.0) {
                        c.getWorld().spawnParticle(Particle.FLAME, c.clone().add(Math.cos(ang) * d, 0.3, Math.sin(ang) * d), 1, 0.05, 0.1, 0.05, 0.02);
                    }
                }
                c.getWorld().spawnParticle(Particle.EXPLOSION, c.clone().add(0, 1, 0), 2, 0.3, 0.3, 0.3, 0);
                c.getWorld().spawnParticle(Particle.LAVA, c.clone().add(0, 1, 0), 12, 0.6, 0.4, 0.6, 0);
                c.getWorld().playSound(c, Sound.ENTITY_BLAZE_SHOOT, 1f, 0.7f);
                c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f, 1.3f);
                for (LivingEntity le : foesNear(p, c, r)) {
                    hurt(le, dmg, p);
                    le.setFireTicks(Math.max(le.getFireTicks(), 80));
                    push(le, c, 0.9, 0.45);
                }
            }
            case IMPULSE -> {
                double r = Flow.IMPULSE.num("radius", 4);
                double dmg = Flow.IMPULSE.v(lvl);
                for (int i = 0; i < 40; i++) {
                    double ang = Math.PI * 2 * i / 40;
                    c.getWorld().spawnParticle(Particle.CLOUD, c.clone().add(Math.cos(ang) * r * 0.8, 0.2, Math.sin(ang) * r * 0.8), 1, 0, 0, 0, 0.03);
                }
                c.getWorld().spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 0.8, 0.2, 0.8, 0);
                c.getWorld().playSound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1f, 0.9f);
                for (LivingEntity le : foesNear(p, c, r)) {
                    if (dmg > 0) {
                        hurt(le, dmg, p);
                    }
                    push(le, c, 1.3, 0.6);
                    if (lvl >= 3) {
                        effect(le, PotionEffectType.SLOWNESS, 20, 9);
                    }
                }
            }
            case ECHO -> {
                double pct = Flow.ECHO.v(lvl) / 100.0;
                Map<UUID, Double> by = new HashMap<>();
                for (Hit h : hits) {
                    if (h.from() != null) {
                        by.merge(h.from(), h.amount(), Double::sum);
                    }
                }
                for (Map.Entry<UUID, Double> en : by.entrySet()) {
                    Entity ent = Bukkit.getEntity(en.getKey());
                    if (ent instanceof LivingEntity le && le.isValid() && !le.isDead() && le.getWorld().equals(p.getWorld())
                            && le.getLocation().distanceSquared(c) <= 16 * 16) {
                        hurt(le, en.getValue() * pct, p);
                        le.getWorld().spawnParticle(Particle.SONIC_BOOM, le.getLocation().add(0, 1, 0), 1, 0, 0, 0, 0);
                    }
                }
                c.getWorld().playSound(c, Sound.ENTITY_WARDEN_SONIC_BOOM, 0.6f, 1.6f);
                if (lvl >= 3) {
                    double sr = Flow.ECHO.num("sense-radius", 12);
                    for (Entity en : p.getNearbyEntities(sr, sr, sr)) {
                        if (en instanceof LivingEntity le && !(en instanceof ArmorStand)) {
                            effect(le, PotionEffectType.GLOWING, 60, 0);
                        }
                    }
                }
            }
            default -> {
            }
        }
    }

    private static void push(LivingEntity le, Location c, double force, double up) {
        Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
        if (away.lengthSquared() < 0.01) {
            away = new Vector(0, 0, 1);
        }
        le.setVelocity(away.normalize().multiply(force).setY(up));
    }

    // ============================================================ вбивство

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || p.equals(e.getEntity())) {
            return;
        }
        Map<Flow, List<Integer>> a = pl.gear.armor(p);
        int sh = Gear.max(a, Flow.SHADOW);
        if (sh > 0 && pay(p, Flow.SHADOW)) {
            int ticks = (int) (Flow.SHADOW.v(sh) * 20);
            effect(p, PotionEffectType.INVISIBILITY, ticks, 0);
            if (sh >= 3) {
                effect(p, PotionEffectType.SPEED, ticks, 1);
            }
            p.getWorld().spawnParticle(Particle.SMOKE, p.getLocation().add(0, 1, 0), 20, 0.3, 0.5, 0.3, 0.02);
            p.playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.7f, 1.2f);
        }
        int gl = Gear.max(pl.gear.weapon(p), Flow.GLIDE);
        if (gl >= 3) {
            Vector dir = p.getLocation().getDirection().setY(0);
            if (dir.lengthSquared() > 0.01) {
                p.setVelocity(dir.normalize().multiply(Flow.GLIDE.num("dash", 1.1)).setY(0.2));
                p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 8, 0.2, 0.1, 0.2, 0.02);
            }
        }
    }

    // ============================================================ постійні Потоки

    /** Ковзання, Течія й подвійний стрибок Легкості III - раз на пів секунди. */
    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            Map<Flow, List<Integer>> w = pl.gear.weapon(p);
            Map<Flow, List<Integer>> a = pl.gear.armor(p);
            // Ковзання: швидкість атаки
            double glide = Gear.sum(w, Flow.GLIDE);
            boolean glideOn = glide > 0 && upkeep(p, Flow.GLIDE, now);
            modifier(p, Attribute.ATTACK_SPEED, k.glide, glideOn ? glide / 100.0 : 0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
            // Течія: у воді
            int cur = Gear.max(a, Flow.CURRENT);
            boolean wet = cur > 0 && p.isInWater() && upkeep(p, Flow.CURRENT, now);
            modifier(p, Attribute.WATER_MOVEMENT_EFFICIENCY, k.current, wet ? Math.min(1.0, Flow.CURRENT.num("swim", 0.35) * Flow.CURRENT.v(cur)) : 0,
                    AttributeModifier.Operation.ADD_NUMBER);
            if (wet && cur >= 2) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 60, 0, true, false, true));
            }
            if (wet && cur >= 3) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 60, 0, true, false, true));
            }
            // Легкість III: подвійний стрибок
            boolean can = Gear.max(a, Flow.LIGHTNESS) >= 3 && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
            if (can) {
                @SuppressWarnings("deprecation")
                boolean ground = ((Entity) p).isOnGround();
                if (ground && !p.getAllowFlight()) {
                    p.setAllowFlight(true);
                    doubleJump.add(p.getUniqueId());
                }
            } else if (doubleJump.remove(p.getUniqueId()) && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) {
                p.setAllowFlight(false);
                p.setFlying(false);
            }
        }
    }

    /** Платить за хвилину постійної дії; без енергії - пробує знову через 10 с. */
    private boolean upkeep(Player p, Flow f, long now) {
        Map<Flow, Long> m = paid.computeIfAbsent(p.getUniqueId(), x -> new EnumMap<>(Flow.class));
        Long v = m.get(f);
        if (v != null) {
            if (v > 0 && now < v) {
                return true;
            }
            if (v < 0 && now < -v) {
                return false;
            }
        }
        boolean ok = pay(p, f);
        m.put(f, ok ? now + 60_000 : -(now + 10_000));
        return ok;
    }

    private void modifier(Player p, Attribute attr, NamespacedKey key, double amount, AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attr);
        if (inst == null) {
            return;
        }
        AttributeModifier have = null;
        for (AttributeModifier m : inst.getModifiers()) {
            if (m.getKey().equals(key)) {
                have = m;
            }
        }
        if (have != null && Math.abs(have.getAmount() - amount) < 1e-6) {
            return;
        }
        if (have != null) {
            inst.removeModifier(have);
        }
        if (Math.abs(amount) > 1e-6) {
            inst.addTransientModifier(new AttributeModifier(key, amount, op, EquipmentSlotGroup.ANY));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlight(PlayerToggleFlightEvent e) {
        Player p = e.getPlayer();
        if (!e.isFlying() || !doubleJump.contains(p.getUniqueId())
                || p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        e.setCancelled(true);
        p.setAllowFlight(false);
        p.setFlying(false);
        if (!pay(p, Flow.LIGHTNESS)) {
            return;
        }
        Vector dir = p.getLocation().getDirection().setY(0);
        Vector v = dir.lengthSquared() > 0.01 ? dir.normalize().multiply(0.45) : new Vector();
        p.setVelocity(v.setY(Flow.LIGHTNESS.num("jump", 0.75)));
        p.setFallDistance(0f);
        p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 10, 0.3, 0.05, 0.3, 0.02);
        p.playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 0.7f, 1.3f);
    }

    private void clear(Player p) {
        modifier(p, Attribute.ATTACK_SPEED, k.glide, 0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
        modifier(p, Attribute.WATER_MOVEMENT_EFFICIENCY, k.current, 0, AttributeModifier.Operation.ADD_NUMBER);
        if (doubleJump.remove(p.getUniqueId()) && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE)) {
            p.setAllowFlight(false);
            p.setFlying(false);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        clear(p);
        UUID id = p.getUniqueId();
        heat.remove(id);
        heatReady.remove(id);
        critReady.remove(id);
        gravityHits.remove(id);
        frostChain.remove(id);
        paid.remove(id);
        fights.remove(id);
    }
}
