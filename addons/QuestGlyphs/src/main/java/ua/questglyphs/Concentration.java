package ua.questglyphs;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Зосередження: магія сигілів не поєднується з напоями BreweryX. Поки гравець пʼяний або на ньому
 * ефекти, які дав напій, каст неможливий. Гліфи на спорядженні працюють як завжди.
 * Підключення через рефлексію: без BreweryX нічого не змінюється.
 */
final class Concentration implements Listener {

    private final Magic pl;
    private Method bpGet;
    private Method bpDrunk;
    /** Ефекти, які гравцю дав BreweryX, і до коли вони діють. */
    private final Map<UUID, Map<PotionEffectType, Long>> brewed = new HashMap<>();
    private final Map<UUID, Long> drankAt = new HashMap<>();

    Concentration(Magic pl) {
        this.pl = pl;
    }

    @SuppressWarnings("unchecked")
    void start() {
        Plugin bx = Bukkit.getPluginManager().getPlugin("BreweryX");
        if (bx == null) {
            return;
        }
        ClassLoader cl = bx.getClass().getClassLoader();
        try {
            Class<?> bp = Class.forName("com.dre.brewery.BPlayer", true, cl);
            bpGet = bp.getMethod("get", org.bukkit.OfflinePlayer.class);
            bpDrunk = bp.getMethod("getDrunkeness");
        } catch (ReflectiveOperationException ex) {
            pl.plugin.getLogger().warning("Зосередження: BPlayer не знайдено (" + ex.getMessage() + ")");
        }
        try {
            Class<?> ev = Class.forName("com.dre.brewery.api.events.PlayerEffectEvent", true, cl);
            Method player = ev.getMethod("getPlayer");
            Method effects = ev.getMethod("getEffects");
            Bukkit.getPluginManager().registerEvent((Class<? extends Event>) ev, this, EventPriority.MONITOR, (l, e) -> {
                if (!ev.isInstance(e) || ((org.bukkit.event.Cancellable) e).isCancelled()) {
                    return;
                }
                try {
                    Player p = (Player) player.invoke(e);
                    long now = System.currentTimeMillis();
                    Map<PotionEffectType, Long> m = brewed.computeIfAbsent(p.getUniqueId(), k -> new HashMap<>());
                    for (PotionEffect pe : (List<PotionEffect>) effects.invoke(e)) {
                        long until = pe.isInfinite() ? Long.MAX_VALUE : now + pe.getDuration() * 50L;
                        m.merge(pe.getType(), until, Math::max);
                    }
                } catch (ReflectiveOperationException | ClassCastException ignored) {
                }
            }, pl.plugin, true);
            Class<?> drink = Class.forName("com.dre.brewery.api.events.brew.BrewDrinkEvent", true, cl);
            Method dp = drink.getMethod("getPlayer");
            Bukkit.getPluginManager().registerEvent((Class<? extends Event>) drink, this, EventPriority.MONITOR, (l, e) -> {
                if (!drink.isInstance(e) || ((org.bukkit.event.Cancellable) e).isCancelled()) {
                    return;
                }
                try {
                    drankAt.put(((Player) dp.invoke(e)).getUniqueId(), System.currentTimeMillis());
                } catch (ReflectiveOperationException ignored) {
                }
            }, pl.plugin, true);
            pl.plugin.getLogger().info("Зосередження: BreweryX знайдено, під напоями магія сигілів не кастується.");
        } catch (ReflectiveOperationException | ClassCastException ex) {
            pl.plugin.getLogger().warning("Зосередження: події BreweryX не підключено (" + ex.getMessage() + ")");
        }
    }

    private int drunk(Player p) {
        if (bpGet == null) {
            return 0;
        }
        try {
            Object b = bpGet.invoke(null, p);
            return b == null ? 0 : (int) bpDrunk.invoke(b);
        } catch (ReflectiveOperationException | ClassCastException ex) {
            return 0;
        }
    }

    /** null - зосередження в порядку; інакше текст для actionbar. */
    String broken(Player p) {
        if (!pl.getConfig().getBoolean("concentration.enabled", true)) {
            return null;
        }
        int min = pl.getConfig().getInt("concentration.max-drunkenness", 0);
        int d = drunk(p);
        if (d > min) {
            return "&cНе можеш зосередитись: ти пʼяний (" + d + "%). Магія сигілів не слухається.";
        }
        long now = System.currentTimeMillis();
        long grace = (long) (pl.getConfig().getDouble("concentration.after-drink-seconds", 10) * 1000);
        Long at = drankAt.get(p.getUniqueId());
        if (at != null && now - at < grace) {
            return "&cНапій ще розходиться тілом. Зосередження повернеться за " + (int) Math.ceil((grace - (now - at)) / 1000.0) + " с.";
        }
        Map<PotionEffectType, Long> m = brewed.get(p.getUniqueId());
        if (m == null || m.isEmpty()) {
            return null;
        }
        long left = 0;
        Set<PotionEffectType> gone = new HashSet<>();
        for (Map.Entry<PotionEffectType, Long> en : m.entrySet()) {
            // ефект скінчився або його зняли (молоко, тотем): більше не заважає
            if (en.getValue() <= now || !p.hasPotionEffect(en.getKey())) {
                gone.add(en.getKey());
            } else {
                left = Math.max(left, en.getValue() - now);
            }
        }
        gone.forEach(m::remove);
        if (m.isEmpty()) {
            return null;
        }
        String t = left == Long.MAX_VALUE - now || left > 3_600_000L ? "доки діє напій" : "ще " + (int) Math.ceil(left / 1000.0) + " с";
        return "&cНе можеш зосередитись: на тобі сила напою (" + t + "). Молоко прибере її.";
    }

    void forget(UUID id) {
        brewed.remove(id);
        drankAt.remove(id);
    }
}
