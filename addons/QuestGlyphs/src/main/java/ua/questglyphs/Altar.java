package ua.questglyphs;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Ритуальний Вівтар (2x2 блоки): станція без меню. Працює, лише коли в межах magic.altar.radius блоків росте гліцинія.
 * ПКМ предметом кладе один компонент (Шифт+ПКМ - увесь стос), до 7 різних компонентів; вони висять колом над стільницею.
 * Шифт+ПКМ порожньою рукою - забрати все. ПКМ стилусом - обряд: якщо розкладене збігається з рецептом печаті, вона народжується.
 */
final class Altar {
    static final int KINDS = 7;
    private final Magic m;
    private final org.bukkit.NamespacedKey items;
    private final org.bukkit.NamespacedKey vis;

    Altar(Magic m) {
        this.m = m;
        this.items = new org.bukkit.NamespacedKey(m.plugin, "altar_items");
        this.vis = new org.bukkit.NamespacedKey(m.plugin, "altar_vis");
    }

    // ================================================================== вміст

    List<ItemStack> contents(ItemDisplay d) {
        List<ItemStack> out = new ArrayList<>();
        List<byte[]> raw = d.getPersistentDataContainer().get(items, PersistentDataType.LIST.byteArrays());
        if (raw != null) {
            for (byte[] b : raw) {
                try {
                    out.add(ItemStack.deserializeBytes(b));
                } catch (RuntimeException ignored) {
                    // зіпсований запис пропускаємо
                }
            }
        }
        return out;
    }

    private void save(ItemDisplay d, List<ItemStack> list) {
        List<byte[]> raw = new ArrayList<>();
        for (ItemStack it : list) {
            if (it != null && !it.isEmpty()) {
                raw.add(it.serializeAsBytes());
            }
        }
        d.getPersistentDataContainer().set(items, PersistentDataType.LIST.byteArrays(), raw);
    }

    /** Чи росте поруч гліцинія (її грона в межах радіуса). */
    Location wisteriaNear(Block b) {
        double r = Math.max(1, m.getConfig().getDouble("altar.radius", 10));
        Location c = b.getLocation().add(1.0, 0.5, 1.0);
        Location best = null;
        double bd = Double.MAX_VALUE;
        for (Entity en : b.getWorld().getNearbyEntities(c, r, r, r)) {
            if (en instanceof ItemDisplay x && m.wisteria.isCluster(x)) {
                double dd = x.getLocation().distanceSquared(c);
                if (dd <= r * r && dd < bd) {
                    bd = dd;
                    best = x.getLocation();
                }
            }
        }
        return best;
    }

    // ================================================================== взаємодія

    void use(Player p, Block b, ItemDisplay d) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        List<ItemStack> list = contents(d);
        if (m.items.isStylus(hand)) {
            rite(p, b, d, list);
            return;
        }
        if (hand.getType().isAir()) {
            if (p.isSneaking() && !list.isEmpty()) {
                for (ItemStack it : list) {
                    for (ItemStack left : p.getInventory().addItem(it).values()) {
                        p.getWorld().dropItemNaturally(p.getLocation(), left);
                    }
                }
                save(d, List.of());
                refresh(b, d);
                b.getWorld().playSound(b.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.1f);
                return;
            }
            info(p, b, list);
            return;
        }
        int n = p.isSneaking() ? hand.getAmount() : 1;
        ItemStack put = hand.clone();
        put.setAmount(n);
        boolean merged = false;
        for (ItemStack it : list) {
            if (it.isSimilar(put)) {
                int room = it.getMaxStackSize() - it.getAmount();
                if (room <= 0) {
                    m.actionbar(p, "&cЦього компонента на вівтарі вже повний стос.");
                    return;
                }
                n = Math.min(n, room);
                it.setAmount(it.getAmount() + n);
                merged = true;
                break;
            }
        }
        if (!merged) {
            if (list.size() >= KINDS) {
                m.actionbar(p, "&cНа вівтарі вже сім різних компонентів. Шифт+ПКМ порожньою рукою - забрати.");
                return;
            }
            put.setAmount(n);
            list.add(put);
        }
        save(d, list);
        if (p.getGameMode() != org.bukkit.GameMode.CREATIVE) {
            hand.setAmount(hand.getAmount() - n);
        }
        p.swingMainHand();
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_AZALEA_LEAVES_PLACE, 0.8f, 1.2f);
        refresh(b, d);
    }

    private void info(Player p, Block b, List<ItemStack> list) {
        boolean near = wisteriaNear(b) != null;
        p.sendMessage(MagicItems.text("&#c8a0ffРитуальний Вівтар&7: " + (near ? "&aгліцинія поруч, вівтар живий"
                : "&cпоруч немає гліцинії (до " + (int) m.getConfig().getDouble("altar.radius", 10) + " блоків), вівтар мовчить")));
        if (list.isEmpty()) {
            p.sendMessage(MagicItems.text("&7Розклади компоненти (ПКМ, Шифт+ПКМ - увесь стос), потім ПКМ стилусом - обряд."));
            return;
        }
        // ванільні предмети - перекладною назвою (клієнт покаже її своєю мовою)
        net.kyori.adventure.text.Component line = MagicItems.text("&7На вівтарі: ");
        for (int i = 0; i < list.size(); i++) {
            ItemStack it = list.get(i);
            net.kyori.adventure.text.Component n = it.hasItemMeta() && it.getItemMeta().hasDisplayName()
                    ? MagicItems.text("&f" + name(it))
                    : net.kyori.adventure.text.Component.translatable(it.getType().translationKey())
                            .color(net.kyori.adventure.text.format.NamedTextColor.WHITE);
            line = line.append(MagicItems.text("&f" + it.getAmount() + "× ")).append(n);
            if (i < list.size() - 1) {
                line = line.append(MagicItems.text("&7, "));
            }
        }
        p.sendMessage(line);
    }

    private static String name(ItemStack it) {
        if (it.hasItemMeta() && it.getItemMeta().hasDisplayName()) {
            return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName());
        }
        return it.getType().name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    /** Обряд: перевіряє гліцинію, шукає рецепт печаті, бере енергію стилуса. */
    private void rite(Player p, Block b, ItemDisplay d, List<ItemStack> list) {
        Location tree = wisteriaNear(b);
        if (tree == null) {
            m.actionbar(p, "&cВівтар мовчить: поруч має рости гліцинія.");
            return;
        }
        if (list.isEmpty()) {
            m.actionbar(p, "&7Спершу розклади на вівтарі компоненти.");
            return;
        }
        // перший обряд: дари пробудження (Зірка Незеру, гліф «Світло», Беркана, Інгваз) будять гліцинію
        int aw = m.wisteria.altarAwaken(p, tree, list);
        if (aw == 2) {
            save(d, List.of());
            refresh(b, d);
            Location top = b.getLocation().add(1.0, 1.5, 1.0);
            Vector v = tree.toVector().subtract(top.toVector());
            for (double s = 0; s <= 1; s += 0.04) {
                b.getWorld().spawnParticle(Particle.END_ROD, top.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0);
            }
        }
        if (aw != 0) {
            return;
        }
        // освячення сувою трофеєм
        ItemStack[] blessed = new ItemStack[1];
        String hal = m.hallow.consecrate(p, list, blessed);
        if (hal != null) {
            if (!hal.isEmpty()) {
                m.actionbar(p, hal);
                return;
            }
            if (!m.table.payStylus(p, p.getInventory().getItemInMainHand(), m.hallow.consecrateEnergy())) {
                return;
            }
            save(d, List.of());
            refresh(b, d);
            Location top = b.getLocation().add(1.0, 1.5, 1.0);
            b.getWorld().spawnParticle(Particle.DUST, top, 30, 0.35, 0.3, 0.35, 0, new Particle.DustOptions(Color.fromRGB(0xFFE08A), 1.2f));
            b.getWorld().spawnParticle(Particle.END_ROD, top, 20, 0.3, 0.3, 0.3, 0.04);
            b.getWorld().playSound(top, Sound.BLOCK_BEACON_POWER_SELECT, 0.8f, 1.4f);
            for (ItemStack left : p.getInventory().addItem(blessed[0]).values()) {
                p.getWorld().dropItemNaturally(p.getLocation(), left);
            }
            p.sendMessage(MagicItems.text("&#ffe08aСувій освячено. &7Заряди тануть з кожним кастом."));
            for (Comp c : m.items.hallowOf(blessed[0]).keySet()) {
                m.guides.learn(p, "hallow", c.id);
            }
            return;
        }
        Seals.Recipe r = m.seals == null ? null : m.seals.match(list);
        if (r == null) {
            m.actionbar(p, "&7Гліцинія не впізнає цього поєднання. Нічого не сталося.");
            if (m.seals != null) {
                String h = m.seals.hint(list);
                if (!h.isEmpty()) {
                    p.sendMessage(MagicItems.text(h));
                }
            }
            b.getWorld().spawnParticle(Particle.SMOKE, b.getLocation().add(1.0, 1.3, 1.0), 10, 0.3, 0.1, 0.3, 0.01);
            return;
        }
        if (!m.table.payStylus(p, p.getInventory().getItemInMainHand(), r.energy())) {
            return;
        }
        save(d, List.of());
        refresh(b, d);
        Location top = b.getLocation().add(1.0, 1.5, 1.0);
        Vector v = top.toVector().subtract(tree.toVector());
        for (double s = 0; s <= 1; s += 0.05) {
            b.getWorld().spawnParticle(Particle.DUST, tree.clone().add(v.clone().multiply(s)), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(Color.fromRGB(0xB48CFF), 1.0f));
        }
        b.getWorld().spawnParticle(Particle.END_ROD, top, 30, 0.3, 0.3, 0.3, 0.05);
        b.getWorld().playSound(top, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 0.7f);
        b.getWorld().playSound(top, Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 0.8f);
        ItemStack seal = m.seals.item(r.seal());
        m.guides.learn(p, "seal", r.seal());
        for (ItemStack left : p.getInventory().addItem(seal).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
        p.sendMessage(MagicItems.text("&#c8a0ffГліцинія відповіла: &f" + name(seal)));
    }

    // ================================================================== вигляд

    void refresh(Block b, ItemDisplay d) {
        Location c = b.getLocation().add(1.0, 1.25, 1.0);
        for (Entity e : b.getWorld().getNearbyEntities(c, 1.2, 0.8, 1.2)) {
            if (e instanceof ItemDisplay x && x.getPersistentDataContainer().has(vis, PersistentDataType.BYTE)) {
                x.remove();
            }
        }
        List<ItemStack> list = contents(d);
        for (int i = 0; i < list.size(); i++) {
            double ang = -Math.PI / 2 + i * 2 * Math.PI / KINDS;
            Location at = c.clone().add(Math.cos(ang) * 0.6, 0.1, Math.sin(ang) * 0.6);
            ItemStack show = list.get(i).clone();
            show.setAmount(1);
            b.getWorld().spawn(at, ItemDisplay.class, x -> {
                x.setItemStack(show);
                x.setPersistent(true);
                x.setBillboard(Display.Billboard.VERTICAL);
                x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.35f), new AxisAngle4f()));
                x.getPersistentDataContainer().set(vis, PersistentDataType.BYTE, (byte) 1);
                x.getPersistentDataContainer().set(m.plugin.keys.mirror, PersistentDataType.BYTE, (byte) 1);
            });
        }
    }

    List<ItemStack> onBroken(Block b, ItemDisplay d) {
        List<ItemStack> list = contents(d);
        save(d, List.of());
        refresh(b, d);
        return list;
    }
}
