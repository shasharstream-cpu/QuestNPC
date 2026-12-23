package ua.questglyphs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Меч Дівчати Трояндового Куща. Сам по собі: терен (рана кровить 3 с). У парі з Червоною Трояндою Дівчати в другій руці:
 * вампіризм, ПКМ - Червона стежка (ривок, пелюстки ранять ворогів), Shift+ПКМ - Терновий полон.
 * Леді лишає його з шансом magic.lady-sword.drop-chance. Налаштування - magic.lady-sword.*.
 */
final class LadySword implements Listener {
    private final Magic m;
    private final Map<UUID, Long> dashReady = new HashMap<>();
    private final Map<UUID, Long> prisonReady = new HashMap<>();
    private final Set<UUID> bleeding = new HashSet<>();

    LadySword(Magic m) {
        this.m = m;
    }

    private double cfg(String k, double def) {
        return m.getConfig().getDouble("lady-sword." + k, def);
    }

    private static Particle.DustOptions dust(int r, int g, int b, float s) {
        return new Particle.DustOptions(Color.fromRGB(r, g, b), s);
    }

    boolean isSword(ItemStack it) {
        return m.items.is(it, "lady_sword");
    }

    private boolean paired(Player p) {
        return m.items.compOf(p.getInventory().getItemInOffHand()) == Comp.LADY_ROSE;
    }

    /** Терен бере будь-кого живого: моби (і мирні теж), гравці там, де дозволене PvP. Не чіпає своїх тварин,
     *  союзників, стійки і креатив. Захист регіонів і PvPManager усе одно можуть скасувати шкоду. */
    boolean target(Entity e, Player p) {
        if (!(e instanceof LivingEntity le) || e.equals(p) || e instanceof org.bukkit.entity.ArmorStand || le.isInvulnerable() || le.isDead()) {
            return false;
        }
        if (e instanceof Player o) {
            return m.plugin.getConfig().getBoolean("pvp.enabled", true) && e.getWorld().getPVP()
                    && o.getGameMode() != org.bukkit.GameMode.CREATIVE && o.getGameMode() != org.bukkit.GameMode.SPECTATOR
                    && PvpGuard.allowed(m.plugin, p, o);
        }
        org.bukkit.persistence.PersistentDataContainer pdc = e.getPersistentDataContainer();
        if (pdc.has(m.plugin.keys.qAlly, org.bukkit.persistence.PersistentDataType.BYTE)
                || pdc.has(m.plugin.keys.qOwner, org.bukkit.persistence.PersistentDataType.STRING)) {
            return false;
        }
        return !(e instanceof org.bukkit.entity.Tameable t && t.isTamed() && p.equals(t.getOwner()));
    }

    private List<LivingEntity> targetsNear(Player p, Location c, double r) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity en : c.getWorld().getNearbyEntities(c, r, r, r)) {
            if (target(en, p) && en.getLocation().distanceSquared(c) <= r * r) {
                out.add((LivingEntity) en);
            }
        }
        return out;
    }

    /** Шкода терену: знімаємо невразливість після удару, щоб рана й стежка не губились у ній. */
    private void sting(LivingEntity le, double dmg, Player by) {
        le.setNoDamageTicks(0);
        m.plugin.combat.hurt(le, dmg, by);
    }

    private void bleed(LivingEntity le, Player by) {
        if (!bleeding.add(le.getUniqueId())) {
            return;
        }
        double dmg = cfg("bleed-damage", 1.0);
        for (int i = 1; i <= 3; i++) {
            final int k = i;
            Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                if (le.isValid() && !le.isDead()) {
                    sting(le, dmg, by);
                    le.getWorld().spawnParticle(Particle.DUST, le.getLocation().add(0, le.getHeight() * 0.6, 0), 6, 0.25, 0.3, 0.25, 0, dust(170, 10, 30, 1.0f));
                }
                if (k == 3) {
                    bleeding.remove(le.getUniqueId());
                }
            }, 20L * i);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity le) || m.plugin.combat.striking) {
            return;
        }
        if (!isSword(p.getInventory().getItemInMainHand())) {
            return;
        }
        bleed(le, p);
        if (paired(p)) {
            double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
            double heal = Math.min(cfg("lifesteal-max", 2.0), e.getFinalDamage() * cfg("lifesteal", 0.15));
            p.setHealth(Math.min(max, p.getHealth() + heal));
            le.getWorld().spawnParticle(Particle.DUST, le.getLocation().add(0, le.getHeight() * 0.5, 0), 10, 0.3, 0.3, 0.3, 0, dust(230, 40, 60, 1.3f));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        if (!isSword(p.getInventory().getItemInMainHand())) {
            return;
        }
        if (!paired(p)) {
            m.actionbar(p, "&7Без її троянди в другій руці меч мовчить.");
            return;
        }
        long now = System.currentTimeMillis();
        if (p.isSneaking()) {
            long ready = prisonReady.getOrDefault(p.getUniqueId(), 0L);
            if (now < ready) {
                m.actionbar(p, "&7Терновий полон: ще " + (int) Math.ceil((ready - now) / 1000.0) + " с");
                return;
            }
            if (prison(p)) {
                prisonReady.put(p.getUniqueId(), now + (long) (cfg("prison-cooldown", 25) * 1000));
            }
            return;
        }
        long ready = dashReady.getOrDefault(p.getUniqueId(), 0L);
        if (now < ready) {
            m.actionbar(p, "&7Червона стежка: ще " + (int) Math.ceil((ready - now) / 1000.0) + " с");
            return;
        }
        dashReady.put(p.getUniqueId(), now + (long) (cfg("dash-cooldown", 12) * 1000));
        dash(p);
    }

    /** Ривок уперед; за спиною лишається смуга пелюсток, що 5 с ранить ворогів. */
    private void dash(Player p) {
        World w = p.getWorld();
        Location from = p.getLocation();
        Vector dir = from.getDirection().setY(0);
        if (dir.lengthSquared() < 0.01) {
            return;
        }
        dir.normalize();
        p.setVelocity(dir.clone().multiply(1.6).setY(0.25));
        p.swingMainHand();
        w.playSound(from, Sound.ENTITY_BREEZE_JUMP, 1.0f, 0.8f);
        w.playSound(from, Sound.BLOCK_AZALEA_LEAVES_BREAK, 1.0f, 0.6f);
        double len = cfg("dash-length", 7);
        List<Location> trail = new ArrayList<>();
        for (double t = 0; t <= len; t += 0.7) {
            trail.add(from.clone().add(dir.clone().multiply(t)));
        }
        double dmg = cfg("trail-damage", 4);
        Set<UUID> hit = new HashSet<>();
        for (int tick = 0; tick < 25; tick++) {
            final int k = tick;
            Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                for (Location l : trail) {
                    if (k % 2 == 0) {
                        w.spawnParticle(Particle.DUST, l.clone().add(0, 0.1, 0), 2, 0.25, 0, 0.25, 0, dust(200, 20, 40, 1.4f));
                    }
                }
                if (k % 5 != 0) {
                    return;
                }
                for (Location l : trail) {
                    for (LivingEntity le : targetsNear(p, l, 1.2)) {
                        if (hit.add(le.getUniqueId())) {
                            sting(le, dmg, p);
                            bleed(le, p);
                        }
                    }
                }
                if (k % 10 == 0) {
                    hit.clear();
                }
            }, tick);
        }
    }

    /** Ворог, на якого дивишся (до 14 блоків), 3 с у пагонах. */
    private boolean prison(Player p) {
        Entity seen = p.getTargetEntity(14);
        if (!(seen instanceof LivingEntity le) || !target(le, p)) {
            m.actionbar(p, "&7Подивись на ціль, щоб скувати його тереном.");
            return false;
        }
        Location hold = le.getLocation();
        World w = le.getWorld();
        w.playSound(hold, Sound.BLOCK_VINE_STEP, 1.5f, 0.5f);
        w.playSound(hold, Sound.BLOCK_SWEET_BERRY_BUSH_BREAK, 1.2f, 0.6f);
        sting(le, cfg("prison-damage", 3), p);
        int ticks = (int) (cfg("prison-seconds", 3) * 20);
        le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 10, false, false));
        for (int t = 0; t < ticks; t += 2) {
            final int k = t;
            Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                if (!le.isValid() || le.isDead()) {
                    return;
                }
                Location now = le.getLocation();
                if (now.distanceSquared(hold) > 0.04) {
                    Location back = hold.clone();
                    back.setYaw(now.getYaw());
                    back.setPitch(now.getPitch());
                    le.teleport(back);
                }
                for (int a = 0; a < 8; a++) {
                    double ang = Math.PI * 2 * a / 8 + k * 0.3;
                    w.spawnParticle(Particle.DUST, hold.clone().add(Math.cos(ang) * 0.7, 0.2 + (a % 4) * le.getHeight() / 4, Math.sin(ang) * 0.7),
                            1, 0, 0, 0, 0, a % 4 == 0 ? dust(220, 30, 50, 1.2f) : dust(40, 90, 30, 1.2f));
                }
            }, t);
        }
        m.actionbar(p, "&#ff4a5eТерновий полон!");
        return true;
    }

    /** Лагодження на меч не лягає: ні на ковадлі, ні на столі зачарувань, ні досвідом. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack r = e.getResult();
        if (r != null && isSword(r) && r.containsEnchantment(org.bukkit.enchantments.Enchantment.MENDING)) {
            e.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchant(org.bukkit.event.enchantment.EnchantItemEvent e) {
        if (isSword(e.getItem())) {
            e.getEnchantsToAdd().remove(org.bukkit.enchantments.Enchantment.MENDING);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMend(org.bukkit.event.player.PlayerItemMendEvent e) {
        if (isSword(e.getItem())) {
            e.setCancelled(true);
        }
    }

    /** Дівча лишає меч із шансом. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onLadyDeath(EntityDeathEvent e) {
        String def = e.getEntity().getPersistentDataContainer().get(new org.bukkit.NamespacedKey("questnpc", "creature"),
                org.bukkit.persistence.PersistentDataType.STRING);
        if (!"rose_lady".equals(def) || e.getEntity().getKiller() == null) {
            return;
        }
        if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 100 < cfg("drop-chance", 4)) {
            e.getDrops().add(m.items.ladySword());
            for (Player p : e.getEntity().getWorld().getPlayers()) {
                if (p.getLocation().distanceSquared(e.getEntity().getLocation()) < 40 * 40) {
                    m.actionbar(p, "&#ff4a5eНа землі лишився її меч.");
                }
            }
        }
    }
}
