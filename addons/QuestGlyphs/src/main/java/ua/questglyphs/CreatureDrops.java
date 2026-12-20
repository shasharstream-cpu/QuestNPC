package ua.questglyphs;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Стихійні істоти QuestNPC (мітка questnpc:creature) з шансом лишають свій сигіл,
 * якщо їх убив гравець. Налаштування - magic.creature-drops.
 */
final class CreatureDrops implements Listener {

    private final Magic m;
    private final NamespacedKey keyDef = new NamespacedKey("questnpc", "creature");
    private final NamespacedKey keyRevenge = new NamespacedKey("questnpc", "creature_revenge");

    CreatureDrops(Magic m) {
        this.m = m;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        if (e.getEntity().getKiller() == null) {
            return;
        }
        PersistentDataContainer pdc = e.getEntity().getPersistentDataContainer();
        String def = pdc.get(keyDef, PersistentDataType.STRING);
        if (def == null) {
            return;
        }
        ConfigurationSection c = m.getConfig().getConfigurationSection("creature-drops." + def);
        if (c == null) {
            return;
        }
        Sigil s = Sigil.of(c.getString("sigil"));
        if (s == null) {
            return;
        }
        double chance = pdc.has(keyRevenge, PersistentDataType.BYTE)
                ? c.getDouble("revenge-chance", c.getDouble("chance", 0))
                : c.getDouble("chance", 0);
        if (ThreadLocalRandom.current().nextDouble() * 100 < chance) {
            e.getDrops().add(m.items.sigil(s));
        }
        // додаткові трофеї: "id_компонента:шанс"
        for (String ex : c.getStringList("extra")) {
            String[] kv = ex.split(":");
            Comp comp = Comp.of(kv[0].trim());
            if (comp == null || kv.length < 2) {
                continue;
            }
            try {
                if (ThreadLocalRandom.current().nextDouble() * 100 < Double.parseDouble(kv[1].trim())) {
                    e.getDrops().add(m.items.comp(comp, 1));
                }
            } catch (NumberFormatException ignored) {
                // неправильний шанс - пропускаємо
            }
        }
    }
}
