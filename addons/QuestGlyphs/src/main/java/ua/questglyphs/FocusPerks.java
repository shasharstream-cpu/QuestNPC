package ua.questglyphs;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Особливості фокусів, яким потрібні власні події: окислення Мідного Кинджала, крижаний відгук Амулета Блукача,
 * тиша Ехо-Ліхтаря і втеча від вогню з Оком Краю на Жердині.
 */
final class FocusPerks implements Listener {
    static final String[] STAGES = {"свіжа мідь", "потьмяніла мідь", "вкрита патиною", "окислена"};
    private static final double[] BLOOD = {4.0, 3.5, 3.0, 2.0};
    private static final double[] LIGHTNING = {1.2, 1.15, 1.1, 1.05};
    static final int CASTS_PER_STAGE = 20;

    private final Magic pl;
    private final NamespacedKey oxid;
    private final NamespacedKey waxed;
    private final NamespacedKey casts;
    private final Map<UUID, Long> blink = new HashMap<>();

    FocusPerks(Magic pl) {
        this.pl = pl;
        this.oxid = new NamespacedKey(pl.plugin, "magic_oxid");
        this.waxed = new NamespacedKey(pl.plugin, "magic_waxed");
        this.casts = new NamespacedKey(pl.plugin, "magic_casts");
    }

    // ------------------------------------------------------------------ Мідний Кинджал

    private ItemStack dagger(Player p) {
        ItemStack m = p.getInventory().getItemInMainHand();
        if (pl.items.focusOf(m) == Focus.COPPER) {
            return m;
        }
        ItemStack o = p.getInventory().getItemInOffHand();
        return pl.items.focusOf(o) == Focus.COPPER ? o : null;
    }

    int stage(ItemStack it) {
        if (it == null || !it.hasItemMeta()) {
            return 0;
        }
        Integer s = it.getItemMeta().getPersistentDataContainer().get(oxid, PersistentDataType.INTEGER);
        return s == null ? 0 : Math.max(0, Math.min(3, s));
    }

    boolean isWaxed(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(waxed, PersistentDataType.BYTE);
    }

    /** Скільки здоровʼя коштує Наутіз (4 = два серця). */
    double bloodCost(Player p) {
        ItemStack d = dagger(p);
        return d == null ? 4.0 : BLOOD[stage(d)];
    }

    double lightningMul(Player p) {
        ItemStack d = dagger(p);
        return d == null ? 1.0 : LIGHTNING[stage(d)];
    }

    void afterCast(Player p, ItemStack item, Focus focus) {
        if (focus != Focus.COPPER || item == null || isWaxed(item)) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int n = pdc.getOrDefault(casts, PersistentDataType.INTEGER, 0) + 1;
        int st = stage(item);
        if (n >= CASTS_PER_STAGE && st < 3) {
            n = 0;
            st++;
            pdc.set(oxid, PersistentDataType.INTEGER, st);
            p.getWorld().spawnParticle(Particle.SCRAPE, p.getLocation().add(0, 1.2, 0), 20, 0.4, 0.4, 0.4, 0.5);
            p.playSound(p.getLocation(), Sound.BLOCK_COPPER_BULB_TURN_OFF, 0.8f, 0.7f);
            pl.actionbar(p, "&#5aa58aКинджал темніє: " + STAGES[st] + ". Кров тепер коштує " + Flow.f(BLOOD[st] / 2) + " серця.");
        }
        pdc.set(casts, PersistentDataType.INTEGER, n);
        item.setItemMeta(meta);
        refresh(item);
    }

    /** Модель і опис кинджала за стадією окислення. */
    void refresh(ItemStack it) {
        int st = stage(it);
        boolean w = isWaxed(it);
        ItemMeta meta = it.getItemMeta();
        if (pl.plugin.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", st == 0 ? "focus_copper" : "focus_copper_" + st));
        }
        List<net.kyori.adventure.text.Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).startsWith("Стан:"));
        lore.add(Math.min(lore.size(), 1), MagicItems.text("&7Стан: &#5aa58a" + STAGES[st] + (w ? " &6(навощений)" : "")
                + " &8| блискавка +" + Math.round((LIGHTNING[st] - 1) * 100) + "%, кров " + Flow.f(BLOOD[st] / 2) + " серця"));
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    /** Сота в правій руці і кинджал у лівій - віск; сокира - зішкребти віск або шар патини. */
    @EventHandler(priority = EventPriority.LOW)
    public void onTreat(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) {
            return;
        }
        Player p = e.getPlayer();
        ItemStack tool = p.getInventory().getItemInMainHand();
        ItemStack d = p.getInventory().getItemInOffHand();
        if (pl.items.focusOf(d) != Focus.COPPER) {
            return;
        }
        if (tool.getType() == Material.HONEYCOMB) {
            e.setCancelled(true);
            if (isWaxed(d)) {
                pl.actionbar(p, "&7Кинджал уже навощений.");
                return;
            }
            ItemMeta meta = d.getItemMeta();
            meta.getPersistentDataContainer().set(waxed, PersistentDataType.BYTE, (byte) 1);
            d.setItemMeta(meta);
            refresh(d);
            tool.setAmount(tool.getAmount() - 1);
            p.getWorld().spawnParticle(Particle.WAX_ON, p.getLocation().add(0, 1.2, 0), 15, 0.4, 0.4, 0.4, 0.5);
            p.playSound(p.getLocation(), Sound.ITEM_HONEYCOMB_WAX_ON, 1f, 1f);
            pl.actionbar(p, "&6Віск тримає мідь: стан кинджала більше не зміниться.");
        } else if (Tag.ITEMS_AXES.isTagged(tool.getType())) {
            e.setCancelled(true);
            ItemMeta meta = d.getItemMeta();
            if (isWaxed(d)) {
                meta.getPersistentDataContainer().remove(waxed);
                p.getWorld().spawnParticle(Particle.WAX_OFF, p.getLocation().add(0, 1.2, 0), 15, 0.4, 0.4, 0.4, 0.5);
                p.playSound(p.getLocation(), Sound.ITEM_AXE_WAX_OFF, 1f, 1f);
                pl.actionbar(p, "&7Віск зішкребено.");
            } else if (stage(d) > 0) {
                int st = stage(d) - 1;
                meta.getPersistentDataContainer().set(oxid, PersistentDataType.INTEGER, st);
                meta.getPersistentDataContainer().set(casts, PersistentDataType.INTEGER, 0);
                p.getWorld().spawnParticle(Particle.SCRAPE, p.getLocation().add(0, 1.2, 0), 15, 0.4, 0.4, 0.4, 0.5);
                p.playSound(p.getLocation(), Sound.ITEM_AXE_SCRAPE, 1f, 1f);
                pl.actionbar(p, "&7Патину зішкребено: " + STAGES[st] + ".");
            } else {
                pl.actionbar(p, "&7Мідь і так свіжа.");
                return;
            }
            d.setItemMeta(meta);
            refresh(d);
        }
    }

    // ------------------------------------------------------------------ інші фокуси

    private boolean holds(Player p, Focus f) {
        return pl.items.focusOf(p.getInventory().getItemInMainHand()) == f
                || pl.items.focusOf(p.getInventory().getItemInOffHand()) == f;
    }

    /** Амулет Блукача: стрілець отримує холодний відгук. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onShot(EntityDamageByEntityEvent e) {
        if (e.getEntity() instanceof Player p && e.getDamager() instanceof Projectile pr
                && pr.getShooter() instanceof LivingEntity sh && !sh.equals(p) && holds(p, Focus.FROST)) {
            sh.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 1));
            sh.setFreezeTicks(Math.max(sh.getFreezeTicks(), 120));
            sh.getWorld().spawnParticle(Particle.SNOWFLAKE, sh.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
        }
    }

    /** Ехо-Ліхтар: моби не помічають гравця здалеку. */
    @EventHandler(ignoreCancelled = true)
    public void onNotice(EntityTargetLivingEntityEvent e) {
        if (e.getTarget() instanceof Player p && e.getReason() == EntityTargetEvent.TargetReason.CLOSEST_PLAYER
                && holds(p, Focus.SILENCE) && p.getWorld().equals(e.getEntity().getWorld())
                && p.getLocation().distanceSquared(e.getEntity().getLocation()) > 64) {
            e.setCancelled(true);
        }
    }

    /** Око Краю на Жердині: вогонь і лава кидають гравця в сторону, як ендермена. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBurn(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) {
            return;
        }
        EntityDamageEvent.DamageCause c = e.getCause();
        if (c != EntityDamageEvent.DamageCause.FIRE && c != EntityDamageEvent.DamageCause.FIRE_TICK
                && c != EntityDamageEvent.DamageCause.LAVA && c != EntityDamageEvent.DamageCause.HOT_FLOOR) {
            return;
        }
        if (!holds(p, Focus.WANDERER)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (blink.getOrDefault(p.getUniqueId(), 0L) > now) {
            return;
        }
        Location dest = safeSpot(p.getLocation());
        if (dest == null) {
            return;
        }
        blink.put(p.getUniqueId(), now + 4000);
        Location from = p.getLocation();
        p.getWorld().spawnParticle(Particle.PORTAL, from.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
        p.teleport(dest);
        p.setFireTicks(Math.min(p.getFireTicks(), 20));
        p.getWorld().playSound(from, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
        p.getWorld().playSound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
        p.getWorld().spawnParticle(Particle.PORTAL, dest.clone().add(0, 1, 0), 40, 0.4, 0.8, 0.4, 0.3);
    }

    private static Location safeSpot(Location o) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 24; i++) {
            int x = o.getBlockX() + r.nextInt(-8, 9);
            int z = o.getBlockZ() + r.nextInt(-8, 9);
            for (int dy = 4; dy >= -6; dy--) {
                Block feet = o.getWorld().getBlockAt(x, o.getBlockY() + dy, z);
                Block below = feet.getRelative(0, -1, 0);
                if (below.getType().isSolid() && below.getType() != Material.MAGMA_BLOCK
                        && feet.isPassable() && !feet.isLiquid() && feet.getType() != Material.FIRE && feet.getType() != Material.SOUL_FIRE
                        && feet.getRelative(0, 1, 0).isPassable() && !feet.getRelative(0, 1, 0).isLiquid()) {
                    Location l = feet.getLocation().add(0.5, 0, 0.5);
                    l.setYaw(o.getYaw());
                    l.setPitch(o.getPitch());
                    return l;
                }
            }
        }
        return null;
    }
}
