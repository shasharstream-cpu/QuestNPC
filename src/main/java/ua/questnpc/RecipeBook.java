package ua.questnpc;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Recipe;

/**
 * Книга рецептів: відкриває гравцям рецепти серверних плагінів (QuestNPC, QuestGlyphs, QuestTP),
 * щоб їх було видно в книзі рецептів верстака одразу, без потреби спершу тримати інгредієнти.
 */
final class RecipeBook implements Listener {
    private static final Set<String> NAMESPACES = Set.of("questnpc", "questglyphs", "questtp", "questmagic");
    private final QuestNPC pl;

    RecipeBook(QuestNPC pl) {
        this.pl = pl;
    }

    void start() {
        Bukkit.getPluginManager().registerEvents(this, pl);
        // Інші плагіни реєструють рецепти у своєму onEnable: відкриваємо їх онлайн-гравцям, коли сервер уже піднявся.
        Bukkit.getScheduler().runTaskLater(pl, () -> Bukkit.getOnlinePlayers().forEach(this::discover), 40L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline()) {
                discover(p);
            }
        }, 20L);
    }

    private void discover(Player p) {
        List<NamespacedKey> keys = new ArrayList<>();
        Iterator<Recipe> it = Bukkit.recipeIterator();
        while (it.hasNext()) {
            if (it.next() instanceof Keyed k && NAMESPACES.contains(k.getKey().getNamespace()) && !p.hasDiscoveredRecipe(k.getKey())) {
                keys.add(k.getKey());
            }
        }
        if (!keys.isEmpty()) {
            p.discoverRecipes(keys);
        }
    }
}
