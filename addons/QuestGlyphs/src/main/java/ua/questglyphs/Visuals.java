package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Аура Потоків навколо зброї й броні та руна-голограма над ціллю, коли гліф спрацьовує. */
final class Visuals implements Listener {

    private final QuestGlyphs pl;
    private final Map<UUID, Long> lastHolo = new HashMap<>();
    private final Map<UUID, Boolean> powered = new HashMap<>();
    private final List<ItemDisplay> live = new ArrayList<>();
    private int tickNo;

    Visuals(QuestGlyphs pl) {
        this.pl = pl;
    }

    void start() {
        Bukkit.getScheduler().runTaskTimer(pl, this::aura, 20L, 10L);
    }

    void stop() {
        for (ItemDisplay d : live) {
            d.remove();
        }
        live.clear();
    }

    private void aura() {
        if (!pl.getConfig().getBoolean("visuals.aura", true)) {
            return;
        }
        tickNo++;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR || p.hasPotionEffect(PotionEffectType.INVISIBILITY)) {
                continue;
            }
            Map<Flow, List<Integer>> w = pl.gear.weapon(p);
            Map<Flow, List<Integer>> a = pl.gear.armor(p);
            if (w.isEmpty() && a.isEmpty()) {
                continue;
            }
            // енергію перевіряємо раз на 5 с: без неї аури немає
            if (tickNo % 10 == 1 || !powered.containsKey(p.getUniqueId())) {
                powered.put(p.getUniqueId(), p.getGameMode() == GameMode.CREATIVE || pl.energy.available(p) > 0);
            }
            if (!powered.getOrDefault(p.getUniqueId(), false)) {
                continue;
            }
            Location loc = p.getLocation();
            Vector dir = loc.getDirection().setY(0);
            if (dir.lengthSquared() < 0.01) {
                dir = new Vector(0, 0, 1);
            }
            dir.normalize();
            Vector right = new Vector(-dir.getZ(), 0, dir.getX());
            Location hand = loc.clone().add(right.multiply(0.4)).add(dir.clone().multiply(0.3)).add(0, 0.9, 0);
            for (Flow f : w.keySet()) {
                p.getWorld().spawnParticle(Particle.DUST, hand, 1, 0.08, 0.15, 0.08, 0, new Particle.DustOptions(f.bukkitColor(), 0.6f));
            }
            if (tickNo % 4 == 0) {
                for (Flow f : a.keySet()) {
                    p.getWorld().spawnParticle(Particle.DUST, loc.clone().add(0, 0.2 + Math.random() * 1.5, 0), 1, 0.35, 0.1, 0.35, 0,
                            new Particle.DustOptions(f.bukkitColor(), 0.7f));
                }
            }
        }
    }

    /** Руна Потоку на мить спалахує над ціллю (не частіше ніж раз на секунду для гравця). */
    void holo(LivingEntity target, Flow f, int lvl, Player who) {
        if (!pl.getConfig().getBoolean("visuals.holograms", true) || target == null || !target.isValid()) {
            return;
        }
        long now = System.currentTimeMillis();
        Long last = lastHolo.get(who.getUniqueId());
        if (last != null && now - last < 1000) {
            return;
        }
        lastHolo.put(who.getUniqueId(), now);
        Location at = target.getLocation().add(0, target.getHeight() + 0.5, 0);
        ItemStack icon = new ItemStack(Material.ECHO_SHARD);
        ItemMeta m = icon.getItemMeta();
        m.setItemModel(new NamespacedKey(pl, "glyph_" + f.id + "_" + Math.max(1, Math.min(3, lvl))));
        icon.setItemMeta(m);
        ItemDisplay d = at.getWorld().spawn(at, ItemDisplay.class, x -> {
            x.setItemStack(icon);
            x.setPersistent(false);
            x.setBillboard(Display.Billboard.CENTER);
            x.setBrightness(new Display.Brightness(15, 15));
            x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.55f), new AxisAngle4f()));
            x.getPersistentDataContainer().set(pl.keys.holo, PersistentDataType.BYTE, (byte) 1);
        });
        live.add(d);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (d.isValid()) {
                d.setInterpolationDelay(0);
                d.setInterpolationDuration(16);
                d.setTransformation(new Transformation(new Vector3f(0, 0.6f, 0), new AxisAngle4f(), new Vector3f(0.05f), new AxisAngle4f()));
            }
        }, 2L);
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            d.remove();
            live.remove(d);
        }, 20L);
        at.getWorld().spawnParticle(Particle.DUST, at, 10, 0.25, 0.25, 0.25, 0, new Particle.DustOptions(f.bukkitColor(), 1.0f));
    }
}
