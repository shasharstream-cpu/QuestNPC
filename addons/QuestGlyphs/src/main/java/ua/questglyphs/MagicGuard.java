package ua.questglyphs;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/** Сумочка лише для компонентів, захист від ванільних крафтів, дроп компонентів. */
final class MagicGuard implements Listener {
    private final Magic pl;

    MagicGuard(Magic pl) {
        this.pl = pl;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || p.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        MagicItems it = pl.items;
        // ---- сумочка приймає лише компоненти
        boolean curPouch = it.is(cur, "pouch");
        boolean cursorPouch = it.is(cursor, "pouch");
        if (curPouch && cursor != null && !cursor.isEmpty() && it.compOf(cursor) == null) {
            e.setCancelled(true);
            pl.actionbar(p, "&cУ Сумочку компонентів можна класти лише компоненти.");
        } else if (cursorPouch && cur != null && !cur.isEmpty() && it.compOf(cur) == null && e.getClick().isRightClick()) {
            e.setCancelled(true);
            pl.actionbar(p, "&cУ Сумочку компонентів можна класти лише компоненти.");
        }
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack s : e.getInventory().getMatrix()) {
            if (pl.items.kind(s) != null) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer == null) {
            return;
        }
        String type = e.getEntityType().name();
        for (Map<?, ?> m : pl.getConfig().getMapList("drops")) {
            if (!type.equalsIgnoreCase(String.valueOf(m.get("mob")))) {
                continue;
            }
            Object biome = m.get("biome");
            if (biome != null) {
                String b = e.getEntity().getLocation().getBlock().getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
                if (!b.contains(String.valueOf(biome).toLowerCase(Locale.ROOT))) {
                    continue;
                }
            }
            if (Boolean.TRUE.equals(m.get("thunder")) && !e.getEntity().getWorld().isThundering()) {
                continue;
            }
            if (Boolean.TRUE.equals(m.get("captain")) && !captain(e.getEntity())) {
                continue;
            }
            double chance = m.get("chance") instanceof Number n ? n.doubleValue() : 0;
            Comp c = Comp.of(String.valueOf(m.get("component")));
            if (c != null && ThreadLocalRandom.current().nextDouble() < chance) {
                e.getDrops().add(pl.items.comp(c, 1));
            }
        }
    }

    /** Капітан патруля чи рейду носить на голові зловісний прапор. */
    private static boolean captain(org.bukkit.entity.LivingEntity le) {
        var eq = le.getEquipment();
        return eq != null && eq.getHelmet() != null && org.bukkit.Tag.BANNERS.isTagged(eq.getHelmet().getType());
    }
}
