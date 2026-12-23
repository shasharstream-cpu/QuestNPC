package ua.questglyphs;

import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

/**
 * Стіл Заклинача без меню: усе кладеться прямо на стіл.
 * ПКМ сигілом - покласти сигіл (до трьох), ПКМ пергаментом - покласти пергамент,
 * ПКМ стилусом - ритуал: енергія з аметистів в інвентарі (×1,5) або заряд громового стилуса, сигіли згоряють, сувій вилітає гравцю.
 * ПКМ порожньою рукою - що вийде; Шифт+ПКМ порожньою рукою - забрати все назад.
 * Вміст зберігається в PDC моделі столу, предмети на столі - окремі ItemDisplay з міткою spell_vis.
 */
final class SpellTable {
    private final Magic m;
    private final NamespacedKey sigilsKey;
    private final NamespacedKey parchKey;
    private final NamespacedKey visKey;

    SpellTable(Magic m) {
        this.m = m;
        this.sigilsKey = new NamespacedKey(m.plugin, "spell_sigils");
        this.parchKey = new NamespacedKey(m.plugin, "spell_parch");
        this.visKey = new NamespacedKey(m.plugin, "spell_vis");
    }

    void stop() {
        // предмети на столі зберігаються в PDC, відображення - постійні сутності: нічого прибирати не треба
    }

    /** Енергія за один сигіл у сувої. */
    private double cost() {
        return Math.max(0, m.getConfig().getDouble("inscribe-cost", 25));
    }

    /** Оплата стилусом для інших обрядів: громовий - один заряд, звичайний - енергія з аметистів (×множник). */
    boolean payStylus(Player p, ItemStack stylus, double base) {
        if (p.getGameMode() == GameMode.CREATIVE && m.plugin.getConfig().getBoolean("energy.creative-free", true)) {
            return true;
        }
        int ch = m.items.chargesOf(stylus);
        if (ch > 0) {
            m.items.setCharges(stylus, ch - 1);
            return true;
        }
        return drain(p, base * mult());
    }

    /** Стилус бере дорожче, ніж колись аметист у руці. */
    private double mult() {
        return Math.max(1, m.getConfig().getDouble("stylus.cost-multiplier", 1.5));
    }

    /** Знімає енергію з усіх заряджених аметистів в інвентарі; false - не вистачило, нічого не знято. */
    private boolean drain(Player p, double need) {
        List<ItemStack> pool = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) {
            if (it != null && m.plugin.energy.isAmethyst(it) && m.plugin.energy.charge(it) > 0) {
                pool.add(it);
            }
        }
        double have = 0;
        double usable = 0;
        for (ItemStack it : pool) {
            have += m.plugin.energy.charge(it) * it.getAmount();
            if (it.getAmount() == 1) {
                usable += m.plugin.energy.charge(it);
            }
        }
        if (have + 1e-9 < need) {
            deny(p, "&cУ твоїх аметистах разом " + Flow.f(Math.floor(have)) + " енергії, а стилус просить " + Flow.f(need) + ".");
            return false;
        }
        if (usable + 1e-9 < need) {
            deny(p, "&cНе вдалося зібрати енергію: розклади аметисти по одному в слот.");
            return false;
        }
        double left = need;
        for (ItemStack it : pool) {
            if (left <= 1e-9) {
                break;
            }
            if (it.getAmount() != 1) {
                continue;
            }
            double c = m.plugin.energy.charge(it);
            double take = Math.min(c, left);
            m.plugin.energy.setCharge(it, c - take);
            left -= take;
        }
        return true;
    }

    // ================================================================== стан столу

    List<Sigil> sigils(ItemDisplay d) {
        List<Sigil> out = new ArrayList<>();
        String raw = d.getPersistentDataContainer().get(sigilsKey, PersistentDataType.STRING);
        if (raw != null && !raw.isBlank()) {
            for (String s : raw.split(",")) {
                Sigil g = Sigil.of(s);
                if (g != null) {
                    out.add(g);
                }
            }
        }
        return out;
    }

    private void setSigils(ItemDisplay d, List<Sigil> list) {
        StringBuilder sb = new StringBuilder();
        for (Sigil g : list) {
            sb.append(sb.isEmpty() ? "" : ",").append(g.id);
        }
        d.getPersistentDataContainer().set(sigilsKey, PersistentDataType.STRING, sb.toString());
    }

    ItemStack parchment(ItemDisplay d) {
        byte[] b = d.getPersistentDataContainer().get(parchKey, PersistentDataType.BYTE_ARRAY);
        return b == null || b.length == 0 ? null : ItemStack.deserializeBytes(b);
    }

    private void setParchment(ItemDisplay d, ItemStack it) {
        PersistentDataContainer pdc = d.getPersistentDataContainer();
        if (it == null) {
            pdc.remove(parchKey);
        } else {
            pdc.set(parchKey, PersistentDataType.BYTE_ARRAY, it.serializeAsBytes());
        }
    }

    // ================================================================== взаємодія

    /** ПКМ по столу. */
    void use(Player p, Block b, ItemDisplay d) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean creative = p.getGameMode() == GameMode.CREATIVE;
        List<Sigil> list = sigils(d);
        ItemStack parch = parchment(d);
        Sigil sg = m.items.sigilOf(hand);
        if (sg != null) {
            if (list.size() >= MagicItems.PARCHMENT_SOCKETS) {
                deny(p, "&cНа столі вже три сигіли. Шифт+ПКМ порожньою рукою - забрати.");
                return;
            }
            if (list.contains(sg)) {
                deny(p, "&cЦей сигіл уже лежить на столі.");
                return;
            }
            list.add(sg);
            setSigils(d, list);
            if (!creative) {
                hand.setAmount(hand.getAmount() - 1);
            }
            p.swingMainHand();
            b.getWorld().playSound(b.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_PLACE, 0.8f, 1.3f);
            refresh(b, d);
            preview(p, list, parch);
            return;
        }
        if (m.items.is(hand, "parchment")) {
            if (parch != null) {
                deny(p, "&cНа столі вже лежить пергамент.");
                return;
            }
            ItemStack one = hand.clone();
            one.setAmount(1);
            setParchment(d, one);
            if (!creative) {
                hand.setAmount(hand.getAmount() - 1);
            }
            p.swingMainHand();
            b.getWorld().playSound(b.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.0f);
            refresh(b, d);
            preview(p, list, one);
            return;
        }
        if (m.items.isStylus(hand)) {
            ritual(p, b, d, hand, list, parch);
            return;
        }
        if (m.plugin.energy.isAmethyst(hand) && (parch != null || !list.isEmpty())) {
            deny(p, "&cАметистом більше не пишуть: потрібен Стилус Заклинача (осколок аметиста, мідь і паличка).");
            return;
        }
        if (hand.getType().isAir() && p.isSneaking()) {
            List<ItemStack> back = new ArrayList<>();
            for (Sigil g : list) {
                back.add(m.items.sigil(g));
            }
            if (parch != null) {
                back.add(parch);
            }
            if (back.isEmpty()) {
                deny(p, "&7Стіл порожній.");
                return;
            }
            setSigils(d, List.of());
            setParchment(d, null);
            give(p, back);
            refresh(b, d);
            b.getWorld().playSound(b.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.2f);
            return;
        }
        preview(p, list, parch);
    }

    private void preview(Player p, List<Sigil> list, ItemStack parch) {
        if (list.isEmpty() && parch == null) {
            p.sendMessage(m.plugin.text("&dСтіл Заклинача: &7поклади на нього сигіли (ПКМ сигілом) і пергамент,"));
            p.sendMessage(m.plugin.text("&7потім ПКМ стилусом - і сувій готовий. Шифт+ПКМ порожньою рукою - забрати все."));
            return;
        }
        if (list.isEmpty()) {
            p.sendActionBar(m.plugin.text("&7Поклади на стіл сигіли (до трьох)."));
            return;
        }
        Incant inc = Incant.of(list, null);
        p.sendMessage(m.plugin.text("&8— &dНа столі: &f" + names(list) + (parch == null ? " &8(немає пергаменту)" : "")));
        for (String l : inc.lore()) {
            p.sendMessage(m.plugin.text("  " + l));
        }
        p.sendMessage(m.plugin.text("  &7Ціна сувою: &d" + Flow.f(cost() * list.size() * mult()) + " енергії &7з аметистів в інвентарі (стилусом) або &b1 заряд &7громового стилуса."));
    }

    private static String names(List<Sigil> list) {
        StringBuilder sb = new StringBuilder();
        for (Sigil g : list) {
            sb.append(sb.isEmpty() ? "" : "&7 + ").append(g.tag()).append(g.title);
        }
        return sb.toString();
    }

    private void ritual(Player p, Block b, ItemDisplay d, ItemStack stylus, List<Sigil> list, ItemStack parch) {
        if (parch == null) {
            deny(p, "&cСпершу поклади на стіл пергамент.");
            return;
        }
        if (list.isEmpty()) {
            deny(p, "&cПоклади на стіл хоча б один сигіл.");
            return;
        }
        boolean free = p.getGameMode() == GameMode.CREATIVE && m.plugin.getConfig().getBoolean("energy.creative-free", true);
        boolean thunder = false;
        double need = cost() * list.size() * mult();
        if (!free) {
            int ch = m.items.chargesOf(stylus);
            if (ch > 0) {
                // громовий стилус: один заряд на сувій, аметисти не потрібні
                m.items.setCharges(stylus, ch - 1);
                thunder = true;
                if (ch - 1 <= 0) {
                    p.sendMessage(m.plugin.text("&7Громовий стилус згас. Наступна гроза зарядить його знову."));
                }
            } else if (!drain(p, need)) {
                return;
            }
        }
        if (thunder) {
            Location at = b.getLocation().add(0.5, 1.1, 0.5);
            b.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, at, 30, 0.3, 0.3, 0.3, 0.2);
            b.getWorld().playSound(at, Sound.ITEM_TRIDENT_THUNDER, 0.4f, 1.8f);
        }
        m.items.writeParchment(parch, list);
        setParchment(d, null);
        setSigils(d, List.of());
        refresh(b, d);
        Incant inc = Incant.of(list, null);
        // промені від сигілів до центру
        Location top = b.getLocation().add(0.5, 0.9, 0.5);
        Particle.DustOptions dust = new Particle.DustOptions(inc.color(), 1.0f);
        for (int i = 0; i < list.size(); i++) {
            Location from = sigilSpot(b, i, list.size());
            b.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, from, 8, 0.08, 0.12, 0.08, 0.01);
            Vector v = top.toVector().subtract(from.toVector());
            for (double t = 0; t <= 1; t += 0.1) {
                b.getWorld().spawnParticle(Particle.DUST, from.clone().add(v.clone().multiply(t)), 1, 0, 0, 0, 0,
                        new Particle.DustOptions(list.get(i).color(), 0.9f));
            }
        }
        b.getWorld().spawnParticle(Particle.DUST, top, 20, 0.2, 0.2, 0.2, 0, dust);
        p.swingMainHand();
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_RESONATE, 1f, 1.0f);
        p.playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
        ritual(b, parch, inc.color());
        Bukkit.getScheduler().runTaskLater(m.plugin, () -> {
            if (p.isOnline()) {
                give(p, List.of(parch));
            } else {
                b.getWorld().dropItemNaturally(top, parch);
            }
        }, 36L);
        if (inc.named() != null) {
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.4f);
            p.sendMessage(m.plugin.text("&d✦ Ти відкрив іменне заклинання: " + inc.tag() + "&l" + inc.title() + "&d!"));
            m.guides.learn(p, "spell", Guides.sigilKey(list));
        }
        p.sendActionBar(m.plugin.text("&7Сувій створено: " + inc.tag() + inc.title() + (free ? "" : thunder ? " &8(-1 заряд стилуса)" : " &8(-" + Flow.f(need) + " енергії)")));
    }

    /** Стіл зламано: вміст випадає. */
    List<ItemStack> onBroken(ItemDisplay d) {
        List<ItemStack> out = new ArrayList<>();
        for (Sigil g : sigils(d)) {
            out.add(m.items.sigil(g));
        }
        ItemStack parch = parchment(d);
        if (parch != null) {
            out.add(parch);
        }
        clearVisuals(Furniture.blockOf(d));
        return out;
    }

    private void give(Player p, List<ItemStack> items) {
        for (ItemStack it : items) {
            p.getInventory().addItem(it).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
        }
    }

    private void deny(Player p, String msg) {
        p.sendActionBar(m.plugin.text(msg));
        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.6f);
    }

    // ================================================================== предмети на столі

    private Location sigilSpot(Block b, int i, int n) {
        double x = n == 1 ? 0 : (i - (n - 1) / 2.0) * 0.3;
        return b.getLocation().add(0.5 + x, 1.08, 0.5);
    }

    private void clearVisuals(Block b) {
        Location c = b.getLocation().add(0.5, 1.2, 0.5);
        for (Entity e : b.getWorld().getNearbyEntities(c, 0.8, 0.6, 0.8)) {
            if (e instanceof ItemDisplay x && x.getPersistentDataContainer().has(visKey, PersistentDataType.BYTE)) {
                x.remove();
            }
        }
    }

    private void refresh(Block b, ItemDisplay d) {
        clearVisuals(b);
        List<Sigil> list = sigils(d);
        for (int i = 0; i < list.size(); i++) {
            ItemStack show = m.items.sigil(list.get(i));
            spawnVis(sigilSpot(b, i, list.size()), show, Display.Billboard.VERTICAL, new AxisAngle4f(), 0.32f);
        }
        ItemStack parch = parchment(d);
        if (parch != null) {
            spawnVis(b.getLocation().add(0.5, 0.80, 0.5), parch, Display.Billboard.FIXED,
                    new AxisAngle4f((float) Math.toRadians(-90), 1, 0, 0), 0.45f);
        }
    }

    private void spawnVis(Location at, ItemStack it, Display.Billboard bb, AxisAngle4f rot, float scale) {
        ItemStack show = it.clone();
        show.setAmount(1);
        at.getWorld().spawn(at, ItemDisplay.class, x -> {
            x.setItemStack(show);
            x.setPersistent(true);
            x.setBillboard(bb);
            x.setTransformation(new Transformation(new Vector3f(), rot, new Vector3f(scale), new AxisAngle4f()));
            x.getPersistentDataContainer().set(visKey, PersistentDataType.BYTE, (byte) 1);
            x.getPersistentDataContainer().set(m.plugin.keys.mirror, PersistentDataType.BYTE, (byte) 1);
        });
    }

    /** Готовий сувій здіймається над столом, крутиться й розсипається кольором заклинання. */
    private void ritual(Block b, ItemStack glyphItem, org.bukkit.Color col) {
        if (b == null || glyphItem == null) {
            return;
        }
        Location c = b.getLocation().add(0.5, 1.15, 0.5);
        ItemStack show = glyphItem.clone();
        show.setAmount(1);
        ItemDisplay d = c.getWorld().spawn(c, ItemDisplay.class, x -> {
            x.setItemStack(show);
            x.setPersistent(false);
            x.setBillboard(Display.Billboard.FIXED);
            x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.45f), new AxisAngle4f()));
            x.getPersistentDataContainer().set(m.plugin.keys.holo, PersistentDataType.BYTE, (byte) 1);
        });
        Particle.DustOptions dust = new Particle.DustOptions(col, 1.1f);
        int[] tick = {0};
        Bukkit.getScheduler().runTaskTimer(m.plugin, task -> {
            int n = ++tick[0];
            if (n > 36 || !d.isValid()) {
                d.remove();
                task.cancel();
                return;
            }
            float rise = Math.min(0.6f, n * 0.02f);
            d.setInterpolationDelay(0);
            d.setInterpolationDuration(2);
            d.setTransformation(new Transformation(new Vector3f(0, rise, 0), new AxisAngle4f(n * 0.35f, 0, 1, 0),
                    new Vector3f(0.45f), new AxisAngle4f()));
            Location at = c.clone().add(0, rise, 0);
            at.getWorld().spawnParticle(Particle.DUST, at, 3, 0.25, 0.25, 0.25, 0, dust);
            if (n % 8 == 0) {
                at.getWorld().spawnParticle(Particle.ENCHANT, at, 20, 0.4, 0.4, 0.4, 0.6);
            }
            if (n == 34) {
                at.getWorld().spawnParticle(Particle.END_ROD, at, 16, 0.2, 0.2, 0.2, 0.08);
                at.getWorld().playSound(at, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 1f, 1.6f);
            }
        }, 1L, 1L);
    }

}
