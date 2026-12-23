package ua.questglyphs;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

/**
 * Спис і Пір'їна Валькірії.
 * Спис - одноручний, зі щитом у другій руці: довший удар, прокол (ворог позаду цілі теж дістає), контрудар після блоку
 * щитом, натиск на бігу вибиває щит у супротивника. Без широкого удару мечем. Лагодження не лягає.
 * Пір'їна - поки в інвентарі, падіння з висоти переходить у плавне планерування; зі списом у руці перший удар після
 * такого приземлення - піке. Налаштування - magic.valk-spear.*.
 */
final class ValkGear implements Listener {
    private final Magic m;
    private final Map<UUID, Long> counterUntil = new HashMap<>();
    private final Map<UUID, Long> diveUntil = new HashMap<>();
    private final Set<UUID> gliding = new HashSet<>();
    private final Map<UUID, Long> bashReady = new HashMap<>();

    ValkGear(Magic m) {
        this.m = m;
        Bukkit.getScheduler().runTaskTimer(m.plugin, this::tickFeather, 40L, 4L);
    }

    private double cfg(String k, double def) {
        return m.getConfig().getDouble("valk-spear." + k, def);
    }

    private static Particle.DustOptions sun(float s) {
        return new Particle.DustOptions(Color.fromRGB(255, 214, 90), s);
    }

    boolean isSpear(ItemStack it) {
        return m.items.is(it, "valk_spear");
    }

    private boolean hasFeather(Player p) {
        if (m.items.compOf(p.getInventory().getItemInOffHand()) == Comp.VALK_FEATHER) {
            return true;
        }
        for (ItemStack it : p.getInventory().getStorageContents()) {
            if (it != null && it.getType() == Material.PAPER && m.items.compOf(it) == Comp.VALK_FEATHER) {
                return true;
            }
        }
        return false;
    }

    /** Хто може дістати проколом: живі, не свої тварини, не союзники; гравці - лише де дозволене PvP. */
    private boolean target(Entity e, Player p) {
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

    /** Спис не рубає навколо: широкий удар меча скасовуємо. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onSweep(EntityDamageByEntityEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK && e.getDamager() instanceof Player p
                && isSpear(p.getInventory().getItemInMainHand())) {
            e.setCancelled(true);
        }
    }

    /** Блок щитом зі списом у руці - на 1.5 с готовий контрудар. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlocked(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player p) || !isSpear(p.getInventory().getItemInMainHand())) {
            return;
        }
        boolean blocked = p.isBlocking() || p.isHandRaised() && p.getActiveItem().getType() == Material.SHIELD;
        try {
            blocked |= e.isApplicable(EntityDamageEvent.DamageModifier.BLOCKING) && e.getDamage(EntityDamageEvent.DamageModifier.BLOCKING) < 0;
        } catch (RuntimeException ignored) {
            // модифікаторів може не бути
        }
        if (!blocked) {
            return;
        }
        Entity src = e.getDamager() instanceof org.bukkit.entity.Projectile pr && pr.getShooter() instanceof Entity sh ? sh : e.getDamager();
        Vector look = p.getLocation().getDirection().setY(0);
        Vector to = src.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
        if (look.lengthSquared() < 1e-4 || to.lengthSquared() < 1e-4 || look.normalize().dot(to.normalize()) < 0.2) {
            return;
        }
        counterUntil.put(p.getUniqueId(), System.currentTimeMillis() + (long) (cfg("counter-window", 1.5) * 1000));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.6f, 1.8f);
        m.actionbar(p, "&#ffe08aКонтрудар готовий!");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p) || !(e.getEntity() instanceof LivingEntity le) || m.plugin.combat.striking
                || e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || !isSpear(p.getInventory().getItemInMainHand())) {
            return;
        }
        long now = System.currentTimeMillis();
        org.bukkit.World w = le.getWorld();
        Location mid = le.getLocation().add(0, le.getHeight() * 0.6, 0);
        Vector d0 = p.getLocation().getDirection().setY(0);
        final Vector dir = d0.lengthSquared() < 1e-4 ? new Vector(0, 0, 1) : d0.normalize();
        Long cu = counterUntil.remove(p.getUniqueId());
        if (cu != null && now <= cu) {
            e.setDamage(e.getDamage() * cfg("counter-multiplier", 2.0));
            Bukkit.getScheduler().runTask(m.plugin, () -> le.setVelocity(le.getVelocity().add(dir.clone().multiply(0.9).setY(0.3))));
            w.playSound(mid, Sound.ITEM_TRIDENT_HIT, 1.2f, 1.3f);
            w.spawnParticle(Particle.DUST, mid, 16, 0.3, 0.3, 0.3, 0, sun(1.3f));
            m.actionbar(p, "&#ffe08aКонтрудар!");
        }
        Long du = diveUntil.remove(p.getUniqueId());
        if (du != null && now <= du) {
            e.setDamage(e.getDamage() + cfg("dive-bonus", 6));
            w.playSound(mid, Sound.ENTITY_PHANTOM_BITE, 1.0f, 0.8f);
            w.spawnParticle(Particle.END_ROD, mid, 20, 0.3, 0.4, 0.3, 0.05);
            m.actionbar(p, "&#ffe08aПіке Валькірії!");
        }
        if (p.isSprinting()) {
            // натиск: вибиває щит із рук
            if (le instanceof Player o && (o.isBlocking() || o.getInventory().getItemInOffHand().getType() == Material.SHIELD
                    || o.getInventory().getItemInMainHand().getType() == Material.SHIELD)) {
                o.setCooldown(Material.SHIELD, (int) (cfg("charge-shield-seconds", 4) * 20));
                o.clearActiveItem();
                w.playSound(o.getLocation(), Sound.ITEM_SHIELD_BREAK, 1.0f, 1.0f);
                m.actionbar(o, "&#ffe08aНатиск списом вибив твій щит!");
            }
            Bukkit.getScheduler().runTask(m.plugin, () -> le.setVelocity(le.getVelocity().add(dir.clone().multiply(0.5).setY(0.1))));
        }
        // прокол: хто стоїть просто за ціллю на одній лінії
        double share = cfg("pierce-share", 0.5);
        double reach = cfg("pierce-reach", 2.5);
        double dmg = e.getDamage() * share;
        Location from = le.getLocation();
        LivingEntity behind = null;
        double best = Double.MAX_VALUE;
        for (Entity n : le.getNearbyEntities(reach + 1, 2, reach + 1)) {
            if (n.equals(p) || !target(n, p)) {
                continue;
            }
            Vector rel = n.getLocation().toVector().subtract(from.toVector()).setY(0);
            double along = rel.dot(dir);
            double side = rel.clone().subtract(dir.clone().multiply(along)).length();
            if (along > 0.2 && along <= reach && side <= 0.9 && along < best) {
                best = along;
                behind = (LivingEntity) n;
            }
        }
        if (behind != null && dmg > 0) {
            final LivingEntity b = behind;
            final double dist = best;
            Bukkit.getScheduler().runTask(m.plugin, () -> {
                if (b.isValid() && !b.isDead()) {
                    b.setNoDamageTicks(0);
                    m.plugin.combat.hurt(b, dmg, p);
                    for (double t = 0; t <= dist; t += 0.3) {
                        w.spawnParticle(Particle.DUST, from.clone().add(dir.clone().multiply(t)).add(0, 1.1, 0), 1, 0, 0, 0, 0, sun(0.8f));
                    }
                }
            });
        }
    }

    /** Пір'їна: довге падіння стає планеруванням. Після такого приземлення зі списом - піке. */
    private void tickFeather() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            UUID u = p.getUniqueId();
            if (gliding.contains(u)) {
                if (((org.bukkit.entity.Entity) p).isOnGround() || p.isInWater() || p.isFlying() || p.isGliding()) {
                    gliding.remove(u);
                    if (isSpear(p.getInventory().getItemInMainHand())) {
                        diveUntil.put(u, now + (long) (cfg("dive-window", 3) * 1000));
                        m.actionbar(p, "&#ffe08aПіке готове: б'єш першим.");
                    }
                    p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 0.1, 0), 8, 0.4, 0, 0.4, 0.02);
                } else {
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 12, 0, false, false, true));
                    p.getWorld().spawnParticle(Particle.END_ROD, p.getLocation().add(0, 0.6, 0), 1, 0.3, 0.2, 0.3, 0);
                }
                continue;
            }
            if (p.getFallDistance() < cfg("feather-fall-blocks", 4) || p.getVelocity().getY() > -0.4 || p.isGliding() || p.isFlying()
                    || p.isInWater() || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                continue;
            }
            if (!hasFeather(p)) {
                continue;
            }
            gliding.add(u);
            p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 12, 0, false, false, true));
            p.playSound(p.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.5f, 1.6f);
        }
    }

    /** Удар щитом: спис у правій, щит у лівій, клавіша F (поміняти руки). Відкидає всіх перед тобою, приголомшує,
     *  вибиває щит у гравців. Одразу після блоку (вікно контрудару) - сильніший і зупиняє ціль. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onShieldBash(org.bukkit.event.player.PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!isSpear(p.getInventory().getItemInMainHand()) || p.getInventory().getItemInOffHand().getType() != Material.SHIELD) {
            return;
        }
        e.setCancelled(true);
        shieldBash(p);
    }

    /** Те саме без клавіші F (і на Bedrock): тримаєш щит піднятим і натискаєш Shift. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneakBash(org.bukkit.event.player.PlayerToggleSneakEvent e) {
        Player p = e.getPlayer();
        if (!e.isSneaking() || !isSpear(p.getInventory().getItemInMainHand()) || p.getInventory().getItemInOffHand().getType() != Material.SHIELD) {
            return;
        }
        if (p.isBlocking() || p.isHandRaised() && p.getActiveItem().getType() == Material.SHIELD) {
            shieldBash(p);
        }
    }

    private void shieldBash(Player p) {
        long now = System.currentTimeMillis();
        Long ready = bashReady.get(p.getUniqueId());
        if (ready != null && now < ready) {
            m.actionbar(p, "&7Удар щитом: ще " + ((ready - now) / 1000 + 1) + " с");
            return;
        }
        if (p.isHandRaised()) {
            p.clearActiveItem();
        }
        if (p.hasCooldown(Material.SHIELD)) {
            m.actionbar(p, "&7Щит вибито - удар щитом неможливий.");
            return;
        }
        Long cu = counterUntil.get(p.getUniqueId());
        boolean strong = cu != null && now <= cu;
        bashReady.put(p.getUniqueId(), now + (long) (cfg("bash-cooldown", 5) * 1000));
        org.bukkit.World w = p.getWorld();
        Vector d0 = p.getLocation().getDirection().setY(0);
        final Vector dir = d0.lengthSquared() < 1e-4 ? new Vector(0, 0, 1) : d0.normalize();
        p.swingOffHand();
        p.setVelocity(p.getVelocity().add(dir.clone().multiply(0.35)));
        w.playSound(p.getLocation(), Sound.ITEM_SHIELD_BLOCK, 1.3f, strong ? 0.6f : 0.85f);
        double range = cfg("bash-range", 3.0);
        int hit = 0;
        for (Entity n : p.getNearbyEntities(range, 2, range)) {
            if (!target(n, p)) {
                continue;
            }
            Vector to = n.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (to.lengthSquared() > range * range || to.lengthSquared() < 1e-4 || to.clone().normalize().dot(dir) < 0.45) {
                continue;
            }
            LivingEntity le = (LivingEntity) n;
            hit++;
            le.setNoDamageTicks(0);
            m.plugin.combat.hurt(le, cfg("bash-damage", 3) * (strong ? 2 : 1), p);
            le.setVelocity(dir.clone().multiply(strong ? 1.5 : 1.0).setY(0.35));
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, strong ? 40 : 20, strong ? 3 : 1, false, false));
            if (le instanceof Player o) {
                o.setCooldown(Material.SHIELD, (int) (cfg("charge-shield-seconds", 4) * 20));
                o.clearActiveItem();
                m.actionbar(o, "&#ffe08aУдар щитом вибив твій щит!");
            } else if (strong && le instanceof org.bukkit.entity.Mob mob) {
                mob.setAI(false);
                Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
                    if (mob.isValid()) {
                        mob.setAI(true);
                    }
                }, 25L);
            }
            w.spawnParticle(Particle.CRIT, le.getLocation().add(0, le.getHeight() * 0.6, 0), 14, 0.3, 0.3, 0.3, 0.2);
        }
        w.spawnParticle(Particle.DUST, p.getLocation().add(dir.clone().multiply(1.2)).add(0, 1.1, 0), 18, 0.5, 0.4, 0.5, 0, sun(1.3f));
        if (strong) {
            counterUntil.put(p.getUniqueId(), now + (long) (cfg("counter-window", 1.5) * 1000));
            m.actionbar(p, "&#ffe08aБлок, удар щитом - і списом!" + (hit > 0 ? "" : " &7(нікого)"));
        } else {
            m.actionbar(p, hit > 0 ? "&#ffe08aУдар щитом!" : "&7Удар щитом у повітря.");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID u = e.getPlayer().getUniqueId();
        gliding.remove(u);
        counterUntil.remove(u);
        diveUntil.remove(u);
        bashReady.remove(u);
    }

    /** Лагодження на спис не лягає. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(org.bukkit.event.inventory.PrepareAnvilEvent e) {
        ItemStack r = e.getResult();
        if (r != null && isSpear(r) && r.containsEnchantment(org.bukkit.enchantments.Enchantment.MENDING)) {
            e.setResult(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEnchant(org.bukkit.event.enchantment.EnchantItemEvent e) {
        if (isSpear(e.getItem())) {
            e.getEnchantsToAdd().remove(org.bukkit.enchantments.Enchantment.MENDING);
            e.getEnchantsToAdd().remove(org.bukkit.enchantments.Enchantment.SWEEPING_EDGE);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMend(org.bukkit.event.player.PlayerItemMendEvent e) {
        if (isSpear(e.getItem())) {
            e.setCancelled(true);
        }
    }

    /** Переможена в чесній дуелі Валькірія лишає спис із шансом (пір'їну й сигіл дає creature-drops). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onValkDeath(EntityDeathEvent e) {
        String def = e.getEntity().getPersistentDataContainer().get(new org.bukkit.NamespacedKey("questnpc", "creature"),
                org.bukkit.persistence.PersistentDataType.STRING);
        if (!"valkyrie".equals(def) || e.getEntity().getKiller() == null) {
            return;
        }
        if (java.util.concurrent.ThreadLocalRandom.current().nextDouble() * 100 < cfg("drop-chance", 20)) {
            e.getDrops().add(m.items.valkSpear());
            m.actionbar(e.getEntity().getKiller(), "&#ffe08aВона лишила тобі свій спис.");
        }
    }
}
