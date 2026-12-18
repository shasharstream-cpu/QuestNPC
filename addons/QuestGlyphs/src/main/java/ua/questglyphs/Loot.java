package ua.questglyphs;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.inventory.InventoryHolder;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;

/** Гліфи випадають у скринях з лутом (поки єдине джерело). Шанси й список скринь - у config.yml (loot). */
final class Loot implements Listener {

    private final QuestGlyphs pl;

    Loot(QuestGlyphs pl) {
        this.pl = pl;
    }

    @EventHandler(ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        ConfigurationSection c = pl.getConfig().getConfigurationSection("loot");
        if (c == null || !c.getBoolean("enabled", true) || !(e.getInventoryHolder() instanceof InventoryHolder)) {
            return;
        }
        String table = e.getLootTable().getKey().getKey().toLowerCase(Locale.ROOT);
        if (!table.startsWith("chests/")) {
            return;
        }
        double chance = c.getDouble("chance", 12);
        ConfigurationSection per = c.getConfigurationSection("tables");
        if (per != null) {
            for (String key : per.getKeys(false)) {
                if (table.equals("chests/" + key) || table.equals(key)) {
                    chance = per.getDouble(key, chance);
                }
            }
        }
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (r.nextDouble() * 100 >= chance) {
            return;
        }
        int lvl = r.nextDouble() * 100 < c.getDouble("level-2-chance", 10) ? 2 : 1;
        if (lvl == 2 && r.nextDouble() * 100 < c.getDouble("level-3-chance", 10)) {
            lvl = 3;
        }
        Flow[] all = Flow.values();
        List<String> only = c.getStringList("flows");
        Flow f;
        int guard = 0;
        do {
            f = all[r.nextInt(all.length)];
        } while (!only.isEmpty() && !only.contains(f.id) && ++guard < 100);
        e.getLoot().add(pl.gear.makeGlyph(f, lvl));
        if (r.nextDouble() * 100 < c.getDouble("amethyst-chance", 0)) {
            e.getLoot().add(pl.energy.make(false, pl.energy.capacity() * r.nextDouble(0.2, 0.6)));
        }
    }
}
