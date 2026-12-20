package ua.questnpc;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;

/**
 * 0.25: інтеграція з BreweryX. У зонах «Місць» можна вимкнути вибрані ефекти алкоголю.
 * Підключення через рефлексію: без BreweryX плагін працює як раніше.
 */
final class BreweryZones implements Listener {

    /** Код → [назва, пояснення]. Порядок - як у меню. */
    static final Map<String, String[]> FLAGS = new LinkedHashMap<>();

    static {
        FLAGS.put("drink", new String[]{"Заборона пити", "напої BreweryX у зоні не пʼються"});
        FLAGS.put("push", new String[]{"Без хитання", "пʼяний гравець не хитається і не збивається з кроку"});
        FLAGS.put("puke", new String[]{"Без блювання", "немає блювання від перепою"});
        FLAGS.put("chat", new String[]{"Без пʼяного чату", "повідомлення не спотворюються"});
        FLAGS.put("alcohol", new String[]{"Без ефектів сп'яніння", "нудота, сліпота тощо від рівня алкоголю"});
        FLAGS.put("brew", new String[]{"Без ефектів напою", "ефекти, прописані в рецепті напою"});
        FLAGS.put("quality", new String[]{"Без ефектів поганої якості", "погані ефекти від кепсько звареного напою"});
        FLAGS.put("hangover", new String[]{"Без похмілля", "ефекти похмілля після сну/входу"});
    }

    private final QuestNPC pl;
    private final Places places;
    private boolean on;

    BreweryZones(QuestNPC pl, Places places) {
        this.pl = pl;
        this.places = places;
    }

    boolean present() {
        return on;
    }

    @SuppressWarnings("unchecked")
    void start() {
        Plugin bx = Bukkit.getPluginManager().getPlugin("BreweryX");
        if (bx == null) {
            bx = Bukkit.getPluginManager().getPlugin("Brewery");
        }
        if (bx == null) {
            return;
        }
        ClassLoader cl = bx.getClass().getClassLoader();
        String base = "com.dre.brewery.api.events.";
        on |= hook(cl, base + "brew.BrewDrinkEvent", "drink", null);
        on |= hook(cl, base + "PlayerPushEvent", "push", null);
        on |= hook(cl, base + "PlayerPukeEvent", "puke", null);
        on |= hook(cl, base + "PlayerChatDistortEvent", "chat", null);
        try {
            Class<?> c = Class.forName(base + "PlayerEffectEvent", true, cl);
            Method type = c.getMethod("getEffectType");
            Method get = c.getMethod("getEffects");
            Method set = c.getMethod("setEffects", List.class);
            Method player = c.getMethod("getPlayer");
            Bukkit.getPluginManager().registerEvent((Class<? extends Event>) c, this, EventPriority.HIGH, (l, ev) -> {
                if (!c.isInstance(ev)) {
                    return;
                }
                try {
                    Player p = (Player) player.invoke(ev);
                    Set<String> block = places.breweryBlocked(p.getLocation());
                    if (block.isEmpty()) {
                        return;
                    }
                    String t = String.valueOf(type.invoke(ev)).toLowerCase(Locale.ROOT);
                    String flag = switch (t) {
                        case "drink" -> "brew";
                        default -> t;
                    };
                    if (block.contains(flag)) {
                        ((Cancellable) ev).setCancelled(true);
                        return;
                    }
                    List<PotionEffect> list = new ArrayList<>((List<PotionEffect>) get.invoke(ev));
                    if (list.removeIf(pe -> block.contains("effect:" + pe.getType().getKey().getKey().toUpperCase(Locale.ROOT)))) {
                        set.invoke(ev, list);
                    }
                } catch (ReflectiveOperationException | ClassCastException ignored) {
                }
            }, pl, true);
            on = true;
        } catch (ReflectiveOperationException | ClassCastException ex) {
            pl.getLogger().warning("BreweryX: ефекти не підключено (" + ex.getMessage() + ")");
        }
        if (on) {
            pl.getLogger().info("BreweryX знайдено: зони «Місць» можуть вимикати його ефекти.");
        }
    }

    @SuppressWarnings("unchecked")
    private boolean hook(ClassLoader cl, String cls, String flag, Object unused) {
        try {
            Class<?> c = Class.forName(cls, true, cl);
            Method player = c.getMethod("getPlayer");
            Bukkit.getPluginManager().registerEvent((Class<? extends Event>) c, this, EventPriority.HIGH, (l, ev) -> {
                if (!c.isInstance(ev)) {
                    return;
                }
                try {
                    Object o = player.invoke(ev);
                    if (o instanceof Player p && places.breweryBlocked(p.getLocation()).contains(flag)) {
                        ((Cancellable) ev).setCancelled(true);
                        if (flag.equals("drink")) {
                            p.sendActionBar(pl.text("&cТут не можна пити."));
                        }
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }, pl, true);
            return true;
        } catch (ReflectiveOperationException | ClassCastException ex) {
            pl.getLogger().warning("BreweryX: не вдалося підключити " + flag + " (" + ex.getMessage() + ")");
            return false;
        }
    }
}
