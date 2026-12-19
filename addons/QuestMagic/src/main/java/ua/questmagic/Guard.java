package ua.questmagic;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;

/** Вставка гліфів у пергамент, сумочка лише для компонентів, захист від ванільних крафтів, дроп компонентів. */
final class Guard implements Listener {
    private final QuestMagic pl;

    Guard(QuestMagic pl) {
        this.pl = pl;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p) || p.getGameMode() == GameMode.CREATIVE) {
            return;
        }
        ItemStack cur = e.getCurrentItem();
        ItemStack cursor = e.getCursor();
        Items it = pl.items;
        // ---- пергамент: вставити гліф / вийняти останній
        if (it.is(cur, "parchment")) {
            Spell s = it.spellOf(cursor);
            if (s != null) {
                e.setCancelled(true);
                List<Spell> list = new ArrayList<>(it.parchmentGlyphs(cur));
                if (list.size() >= Items.PARCHMENT_SOCKETS) {
                    pl.actionbar(p, "&cНа пергаменті вже " + Items.PARCHMENT_SOCKETS + " гліфи.");
                    return;
                }
                if (list.contains(s)) {
                    pl.actionbar(p, "&cЦей гліф уже на пергаменті.");
                    return;
                }
                list.add(s);
                ItemStack np = cur.clone();
                it.writeParchment(np, list);
                e.setCurrentItem(np);
                ItemStack nc = cursor.clone();
                nc.setAmount(cursor.getAmount() - 1);
                p.setItemOnCursor(nc.getAmount() <= 0 ? null : nc);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.8f, 1.4f);
                return;
            }
            if ((cursor == null || cursor.isEmpty()) && e.getClick() == ClickType.RIGHT) {
                List<Spell> list = new ArrayList<>(it.parchmentGlyphs(cur));
                if (list.isEmpty()) {
                    return;
                }
                e.setCancelled(true);
                Spell last = list.remove(list.size() - 1);
                ItemStack np = cur.clone();
                it.writeParchment(np, list);
                e.setCurrentItem(np);
                p.setItemOnCursor(it.glyph(last));
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_BREAK, 0.8f, 1.4f);
                return;
            }
        }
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
            double chance = m.get("chance") instanceof Number n ? n.doubleValue() : 0;
            Comp c = Comp.of(String.valueOf(m.get("component")));
            if (c != null && ThreadLocalRandom.current().nextDouble() < chance) {
                e.getDrops().add(pl.items.comp(c, 1));
            }
        }
    }
}
