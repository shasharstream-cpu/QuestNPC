package ua.questglyphs;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Заряджені аметисти: не стакаються, заряд видно смужкою міцності. Заряд витікає з часом
 * (відсоток від поточного заряду за годину: спершу швидко, далі повільніше) - рахується за годинником,
 * тож працює і в скрині, і в шкатулці, і поки сервер вимкнений.
 */
final class Energy implements Listener {

    static final byte CHARGED = 1;
    static final byte RADIANT = 2;
    private static final int BAR = 1000;

    private final QuestGlyphs pl;
    private final Keys k;
    private final Map<UUID, Long> warned = new HashMap<>();

    Energy(QuestGlyphs pl) {
        this.pl = pl;
        this.k = pl.keys;
    }

    void start() {
        // раз на хвилину оновлюємо смужки заряду в інвентарях (витікання)
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                refresh(p);
            }
        }, 200L, 1200L);
    }

    double capacity() {
        return Math.max(1, pl.getConfig().getDouble("amethyst.capacity", 100));
    }

    private double leakPerHour(boolean radiant) {
        return Math.max(0, Math.min(100, pl.getConfig().getDouble(radiant ? "amethyst.radiant-leak-per-hour" : "amethyst.leak-per-hour", radiant ? 1 : 3)));
    }

    // ============================================================ предмет

    /** 0 = не заряджений аметист, 1 = заряджений, 2 = Сяючий. */
    byte typeOf(ItemStack it) {
        if (it == null || it.getType() != Material.AMETHYST_SHARD || !it.hasItemMeta()) {
            return 0;
        }
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(k.amethyst, PersistentDataType.BYTE, (byte) 0);
    }

    boolean isAmethyst(ItemStack it) {
        return typeOf(it) != 0;
    }

    boolean isRadiant(ItemStack it) {
        return typeOf(it) == RADIANT;
    }

    /** Звичайний ванільний осколок аметиста - сировина для станцій. */
    static boolean isPlainShard(ItemStack it) {
        return it != null && it.getType() == Material.AMETHYST_SHARD
                && (!it.hasItemMeta() || !it.getItemMeta().getPersistentDataContainer().has(QuestGlyphs.get().keys.amethyst, PersistentDataType.BYTE));
    }

    /** Чим заряджено: conc - Концентраційна, inf - Наповнювальна; від цього залежить вигляд. */
    private NamespacedKey srcKey() {
        return new NamespacedKey(pl, "amethyst_src");
    }

    /** Запамʼятовує, яка станція зарядила аметист (змінює іконку). */
    void markSource(ItemStack it, String src) {
        if (!isAmethyst(it) || isRadiant(it)) {
            return;
        }
        ItemMeta m = it.getItemMeta();
        if (src.equals(m.getPersistentDataContainer().get(srcKey(), PersistentDataType.STRING))) {
            return;
        }
        m.getPersistentDataContainer().set(srcKey(), PersistentDataType.STRING, src);
        it.setItemMeta(m);
        write(it, rawCharge(it), System.currentTimeMillis());
    }

    ItemStack make(boolean radiant, double charge) {
        ItemStack st = new ItemStack(Material.AMETHYST_SHARD);
        ItemMeta m = st.getItemMeta();
        m.setMaxStackSize(1);
        if (m instanceof Damageable d) {
            d.setMaxDamage(BAR);
        }
        m.setItemModel(new NamespacedKey(pl, radiant ? "radiant_amethyst" : "charged_amethyst"));
        m.getPersistentDataContainer().set(k.amethyst, PersistentDataType.BYTE, radiant ? RADIANT : CHARGED);
        st.setItemMeta(m);
        write(st, charge, System.currentTimeMillis());
        return st;
    }

    /** Поточний заряд з урахуванням витікання. */
    double charge(ItemStack it) {
        if (!isAmethyst(it)) {
            return 0;
        }
        PersistentDataContainer pdc = it.getItemMeta().getPersistentDataContainer();
        double c = pdc.getOrDefault(k.charge, PersistentDataType.DOUBLE, 0.0);
        long at = pdc.getOrDefault(k.chargeAt, PersistentDataType.LONG, System.currentTimeMillis());
        double hours = Math.max(0, System.currentTimeMillis() - at) / 3_600_000.0;
        double rate = leakPerHour(isRadiant(it)) / 100.0;
        return c * Math.pow(1.0 - rate, hours);
    }

    /** Збережений заряд без витікання (станції тримають заряд). */
    double rawCharge(ItemStack it) {
        return !isAmethyst(it) ? 0 : it.getItemMeta().getPersistentDataContainer().getOrDefault(k.charge, PersistentDataType.DOUBLE, 0.0);
    }

    /** Записує заряд (без витікання від цієї миті) і оновлює смужку та опис. */
    void setCharge(ItemStack it, double v) {
        write(it, v, System.currentTimeMillis());
    }

    private void write(ItemStack it, double v, long at) {
        ItemMeta m = it.getItemMeta();
        boolean radiant = m.getPersistentDataContainer().getOrDefault(k.amethyst, PersistentDataType.BYTE, (byte) 0) == RADIANT;
        double cap = capacity();
        v = Math.max(0, Math.min(cap, v));
        m.getPersistentDataContainer().set(k.charge, PersistentDataType.DOUBLE, v);
        m.getPersistentDataContainer().set(k.chargeAt, PersistentDataType.LONG, at);
        if (m instanceof Damageable d) {
            d.setMaxDamage(BAR);
            d.setDamage(Math.max(0, Math.min(BAR - 1, (int) Math.round(BAR * (1.0 - v / cap)))));
        }
        String src = m.getPersistentDataContainer().get(srcKey(), PersistentDataType.STRING);
        m.setItemModel(new NamespacedKey(pl, radiant ? "radiant_amethyst"
                : "conc".equals(src) ? "charged_amethyst_conc" : "inf".equals(src) ? "charged_amethyst_inf" : "charged_amethyst"));
        int pct = (int) Math.floor(v / cap * 100.0 + 1e-6);
        m.displayName(pl.text(radiant ? "&#f0c8ff&lСяючий аметист" : "&#c890ffЗаряджений аметист"));
        List<Component> lore = new ArrayList<>();
        lore.add(pl.text("&7Заряд: " + (pct >= 50 ? "&a" : pct >= 20 ? "&e" : "&c") + pct + "%"));
        lore.add(pl.text("&8Живить гліфи, поки лежить в інвентарі"));
        lore.add(pl.text("&8чи в шкатулці. Витікає " + Flow.f(leakPerHour(radiant)) + "% заряду за годину."));
        if (radiant) {
            lore.add(pl.text("&dПотрібен для злиття гліфів до III рівня."));
            lore.add(pl.text("&8Заряджений блискавкою."));
        } else if ("conc".equals(src)) {
            lore.add(pl.text("&8Заряджений Концентраційною станцією."));
        } else if ("inf".equals(src)) {
            lore.add(pl.text("&8Заряджений Наповнювальною станцією."));
        }
        m.lore(lore);
        m.setEnchantmentGlintOverride(radiant ? Boolean.TRUE : null);
        it.setItemMeta(m);
    }

    /** Переписує витік у сам предмет, щоб смужка показувала правду. */
    void refreshItem(ItemStack it) {
        if (isAmethyst(it)) {
            write(it, charge(it), System.currentTimeMillis());
        }
    }

    void refresh(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (isAmethyst(it)) {
                refreshItem(it);
                inv.setItem(i, it);
            } else if (pl.casket.isCasket(it) && !(p.getOpenInventory().getTopInventory().getHolder() instanceof Casket.Held)) {
                List<ItemStack> c = pl.casket.contents(it);
                for (ItemStack a : c) {
                    if (a != null) {
                        refreshItem(a);
                    }
                }
                pl.casket.store(it, c);
                inv.setItem(i, it);
            }
        }
    }

    // ============================================================ витрата

    /** Скільки енергії має гравець: шкатулки + аметисти в інвентарі. */
    double available(Player p) {
        double sum = 0;
        int openCasket = p.getOpenInventory().getTopInventory().getHolder() instanceof Casket.Held h ? h.slot : -1;
        ItemStack[] all = p.getInventory().getContents();
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (isAmethyst(it)) {
                sum += charge(it);
            } else if (pl.casket.isCasket(it) && i != openCasket) {
                for (ItemStack a : pl.casket.contents(it)) {
                    sum += charge(a);
                }
            }
        }
        return sum;
    }

    /**
     * Знімає енергію. Порядок: звичайні аметисти зі шкатулки, звичайні з інвентаря, Сяючі останніми.
     * false (і нічого не знято), якщо не вистачає. Порожній аметист стає звичайним осколком.
     */
    boolean consume(Player p, double amount) {
        if (amount <= 0) {
            return true;
        }
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE && pl.getConfig().getBoolean("energy.creative-free", true)) {
            return true;
        }
        if (available(p) + 1e-9 < amount) {
            warn(p);
            return false;
        }
        double left = amount;
        PlayerInventory inv = p.getInventory();
        // відкриту з руки шкатулку не чіпаємо: її вміст зараз у вікні
        int openCasket = p.getOpenInventory().getTopInventory().getHolder() instanceof Casket.Held h ? h.slot : -1;
        for (int pass = 0; pass < 3 && left > 1e-9; pass++) {
            boolean radiantPass = pass == 2;
            for (int i = 0; i < inv.getSize() && left > 1e-9; i++) {
                ItemStack it = inv.getItem(i);
                if (i == openCasket) {
                    continue;
                }
                if (pass == 0 && pl.casket.isCasket(it) || pass == 2 && pl.casket.isCasket(it)) {
                    List<ItemStack> c = pl.casket.contents(it);
                    boolean changed = false;
                    for (int j = 0; j < c.size() && left > 1e-9; j++) {
                        ItemStack a = c.get(j);
                        if (isAmethyst(a) && isRadiant(a) == radiantPass) {
                            left = drain(a, left);
                            if (charge(a) <= 1e-6) {
                                c.set(j, new ItemStack(Material.AMETHYST_SHARD));
                            }
                            changed = true;
                        }
                    }
                    if (changed) {
                        pl.casket.store(it, c);
                        inv.setItem(i, it);
                    }
                } else if ((pass == 1 || pass == 2) && isAmethyst(it) && isRadiant(it) == radiantPass) {
                    left = drain(it, left);
                    inv.setItem(i, charge(it) <= 1e-6 ? new ItemStack(Material.AMETHYST_SHARD) : it);
                }
            }
        }
        return true;
    }

    private double drain(ItemStack a, double need) {
        double have = charge(a);
        double take = Math.min(have, need);
        write(a, have - take, System.currentTimeMillis());
        return need - take;
    }

    /** «Гліфам бракує енергії» над хотбаром, не частіше ніж раз на 8 с. */
    void warn(Player p) {
        long now = System.currentTimeMillis();
        Long last = warned.get(p.getUniqueId());
        if (last != null && now - last < 8000) {
            return;
        }
        warned.put(p.getUniqueId(), now);
        p.sendActionBar(pl.text("&5Гліфам бракує енергії: &7заряди аметисти."));
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_STEP, 0.6f, 0.5f);
    }
}
