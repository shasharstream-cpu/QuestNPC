package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Заряджена зброя (поля «Заряд» і «Удар» кастомного предмета QuestNPC): завдай N шкоди - і удар у стрибку
 * (ЛКМ + пробіл) випускає унікальний удар. Потік Час прискорює набір заряду.
 */
final class Charged implements Listener {

    static final Map<String, String> STRIKES = Map.of(
            "shockwave", "Ударна хвиля",
            "fire", "Вогняний розтин",
            "chain", "Ланцюг блискавок",
            "blood", "Кривавий випад",
            "dash", "Ривок-проріз");

    private final QuestGlyphs pl;
    private final Keys k;
    private final Set<EntityDamageByEntityEvent> unleashed = Collections.newSetFromMap(new WeakHashMap<>());

    Charged(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    static String strikeName(String strike) {
        String key = strike == null ? "" : strike.split(":")[0].trim().toLowerCase(Locale.ROOT);
        return STRIKES.getOrDefault(key, key);
    }

    private int max(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return 0;
        }
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(k.qChargeMax, PersistentDataType.INTEGER, 0);
    }

    private String strike(ItemStack it) {
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(k.qStrike, PersistentDataType.STRING, "shockwave:8");
    }

    private double chargeOf(ItemStack it) {
        return it == null || !it.hasItemMeta() ? 0 : it.getItemMeta().getPersistentDataContainer().getOrDefault(k.weaponCharge, PersistentDataType.DOUBLE, 0.0);
    }

    private void setCharge(Player p, ItemStack hand, double v, int max) {
        ItemMeta m = hand.getItemMeta();
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        pdc.set(k.weaponCharge, PersistentDataType.DOUBLE, v);
        if (v >= max) {
            m.setEnchantmentGlintOverride(true);
        } else if (m.hasEnchantmentGlintOverride() && !m.hasEnchants()) {
            m.setEnchantmentGlintOverride(null);
        }
        hand.setItemMeta(m);
        p.getInventory().setItemInMainHand(hand);
    }

    private static boolean airborne(Player p) {
        @SuppressWarnings("deprecation")
        boolean ground = ((Entity) p).isOnGround();
        return !ground && p.getFallDistance() > 0.0f && !p.isInWater() && !p.isClimbing() && !p.isInsideVehicle();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || pl.combat.striking || !(e.getEntity() instanceof LivingEntity victim)) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        int max = max(hand);
        if (max <= 0 || chargeOf(hand) < max || !airborne(p)) {
            return;
        }
        unleashed.add(e);
        setCharge(p, hand, 0, max);
        String s = strike(hand);
        Bukkit.getScheduler().runTask(pl, () -> unleash(p, victim, s));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAttackDone(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || pl.combat.striking || unleashed.contains(e) || !(e.getEntity() instanceof LivingEntity)) {
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        int max = max(hand);
        double dealt = Math.max(0.0, e.getFinalDamage());
        if (max <= 0 || dealt <= 0) {
            return;
        }
        String name = strikeName(strike(hand));
        double before = chargeOf(hand);
        if (before >= max) {
            p.sendActionBar(pl.text("&6&l⚡ ЗАРЯДЖЕНО! &eУдар у стрибку: " + name));
            return;
        }
        double time = Gear.sum(pl.gear.armor(p), Flow.TIME);
        if (time > 0 && pl.energy.consume(p, Flow.TIME.cost())) {
            dealt *= 1.0 + time / 100.0;
        }
        double now = Math.min(max, before + dealt);
        setCharge(p, hand, now, max);
        if (now >= max) {
            p.sendActionBar(pl.text("&6&l⚡ ЗАРЯДЖЕНО! &eУдар у стрибку: " + name));
            p.playSound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.6f);
            p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.2f);
            p.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, p.getLocation().add(0, 1.2, 0), 25, 0.4, 0.5, 0.4, 0.1);
        } else {
            p.sendActionBar(pl.text("&e⚡ Заряд " + Combat.bar(now / max) + " &7" + (int) now + "/" + max));
        }
    }

    private void unleash(Player p, LivingEntity victim, String strike) {
        if (!p.isOnline() || p.isDead()) {
            return;
        }
        String[] a = strike.split(":");
        String type = a[0].trim().toLowerCase(Locale.ROOT);
        double dmg = 8;
        if (a.length > 1) {
            try {
                dmg = Math.max(1, Double.parseDouble(a[1].trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        p.sendActionBar(pl.text("&6&l" + strikeName(type) + "!"));
        switch (type) {
            case "fire" -> fireSlash(p, victim, dmg);
            case "chain" -> chain(p, victim, dmg);
            case "blood" -> blood(p, victim, dmg);
            case "dash" -> dash(p, victim, dmg);
            default -> shockwave(p, victim, dmg);
        }
    }

    private void shockwave(Player p, LivingEntity victim, double dmg) {
        Location c = p.getLocation();
        Set<LivingEntity> hit = new HashSet<>(pl.combat.foesNear(p, c, 4.0));
        if (victim.isValid()) {
            hit.add(victim);
        }
        for (LivingEntity le : hit) {
            pl.combat.hurt(le, dmg, p);
            Vector away = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) {
                away = new Vector(0, 0, 1);
            }
            le.setVelocity(away.normalize().multiply(0.6).setY(0.9));
        }
        for (int i = 0; i < 36; i++) {
            double ang = Math.PI * 2 * i / 36;
            c.getWorld().spawnParticle(Particle.CLOUD, c.clone().add(Math.cos(ang) * 3.5, 0.2, Math.sin(ang) * 3.5), 1, 0, 0, 0, 0.02);
        }
        c.getWorld().spawnParticle(Particle.EXPLOSION, c.clone().add(0, 0.5, 0), 3, 0.8, 0.2, 0.8, 0);
        c.getWorld().playSound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 0.8f);
        c.getWorld().playSound(c, Sound.ITEM_MACE_SMASH_GROUND_HEAVY, 1f, 0.9f);
    }

    private void fireSlash(Player p, LivingEntity victim, double dmg) {
        Vector dir = p.getEyeLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            dir = new Vector(0, 0, 1);
        }
        dir.normalize();
        Location c = p.getLocation();
        Set<LivingEntity> hit = new HashSet<>();
        if (victim.isValid()) {
            hit.add(victim);
        }
        for (LivingEntity le : pl.combat.foesNear(p, c, 6.0)) {
            Vector to = le.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (to.lengthSquared() < 0.01 || to.normalize().dot(dir) > 0.8) {
                hit.add(le);
            }
        }
        for (LivingEntity le : hit) {
            pl.combat.hurt(le, dmg, p);
            le.setFireTicks(Math.max(le.getFireTicks(), 80));
        }
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        for (double d = 1.0; d <= 6.0; d += 0.5) {
            for (double w = -d * 0.6; w <= d * 0.6; w += 0.5) {
                Location at = c.clone().add(dir.clone().multiply(d)).add(side.clone().multiply(w)).add(0, 1.0, 0);
                c.getWorld().spawnParticle(Particle.FLAME, at, 1, 0.05, 0.1, 0.05, 0.01);
            }
        }
        c.getWorld().playSound(c, Sound.ITEM_FIRECHARGE_USE, 1f, 0.8f);
        c.getWorld().playSound(c, Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 0.7f);
    }

    private void chain(Player p, LivingEntity victim, double dmg) {
        Set<LivingEntity> done = new HashSet<>();
        LivingEntity cur = victim;
        double d = dmg;
        for (int i = 0; i < 4 && cur != null && cur.isValid(); i++) {
            done.add(cur);
            cur.getWorld().strikeLightningEffect(cur.getLocation());
            pl.combat.hurt(cur, d, p);
            d *= 0.8;
            LivingEntity next = null;
            double best = 36.0;
            List<LivingEntity> near = pl.combat.foesNear(p, cur.getLocation(), 6.0);
            for (LivingEntity le : near) {
                double ds = le.getLocation().distanceSquared(cur.getLocation());
                if (!done.contains(le) && ds < best) {
                    best = ds;
                    next = le;
                }
            }
            cur = next;
        }
    }

    private void blood(Player p, LivingEntity victim, double dmg) {
        if (!victim.isValid()) {
            return;
        }
        Vector to = victim.getLocation().toVector().subtract(p.getLocation().toVector());
        if (to.lengthSquared() > 0.01) {
            p.setVelocity(to.normalize().multiply(0.6).setY(0.15));
        }
        pl.combat.hurt(victim, dmg, p);
        AttributeInstance mh = p.getAttribute(Attribute.MAX_HEALTH);
        double max = mh == null ? 20.0 : mh.getValue();
        p.setHealth(Math.min(max, p.getHealth() + dmg * 0.5));
        victim.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, victim.getLocation().add(0, 1, 0), 20, 0.4, 0.5, 0.4, 0.1);
        p.getWorld().spawnParticle(Particle.HEART, p.getLocation().add(0, 2, 0), 4, 0.3, 0.2, 0.3, 0);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 0.6f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 1f, 1.2f);
    }

    private void dash(Player p, LivingEntity victim, double dmg) {
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            dir = new Vector(0, 0, 1);
        }
        p.setVelocity(dir.normalize().multiply(1.6).setY(0.2));
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1f, 1.4f);
        Set<LivingEntity> hit = new HashSet<>();
        if (victim.isValid()) {
            hit.add(victim);
            pl.combat.hurt(victim, dmg, p);
        }
        final int[] ticks = {0};
        Bukkit.getScheduler().runTaskTimer(pl, task -> {
            if (++ticks[0] > 8 || !p.isOnline() || p.isDead()) {
                task.cancel();
                return;
            }
            Location c = p.getLocation();
            c.getWorld().spawnParticle(Particle.SWEEP_ATTACK, c.clone().add(0, 1, 0), 1, 0, 0, 0, 0);
            for (LivingEntity le : pl.combat.foesNear(p, c, 1.8)) {
                if (hit.add(le)) {
                    pl.combat.hurt(le, dmg, p);
                }
            }
        }, 1L, 1L);
    }
}
