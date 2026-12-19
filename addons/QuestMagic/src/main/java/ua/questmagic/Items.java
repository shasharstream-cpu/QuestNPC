package ua.questmagic;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.Consumable;
import io.papermc.paper.datacomponent.item.consumable.ItemUseAnimation;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/** Предмети магії. Тип і id - у PDC (questmagic:type, questmagic:id), гнізда пергаменту - questmagic:glyphs. */
final class Items {
    static final int PARCHMENT_SOCKETS = 3;

    final NamespacedKey type;
    final NamespacedKey id;
    final NamespacedKey glyphs;
    private final QuestMagic pl;

    Items(QuestMagic pl) {
        this.pl = pl;
        this.type = new NamespacedKey(pl, "type");
        this.id = new NamespacedKey(pl, "id");
        this.glyphs = new NamespacedKey(pl, "glyphs");
    }

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexColors().build();

    /** Текст з кодами &a, &l тощо і hex-кольорами &#rrggbb. */
    static Component text(String s) {
        return LEGACY.deserialize(s).decoration(TextDecoration.ITALIC, false);
    }

    private ItemStack base(Material m, String kind, String key, String model, String name, List<String> lore, int stack) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(text(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) {
            l.add(text(s));
        }
        meta.lore(l);
        if (stack > 0) {
            meta.setMaxStackSize(stack);
        }
        if (pl.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", model));
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(type, PersistentDataType.STRING, kind);
        pdc.set(id, PersistentDataType.STRING, key);
        it.setItemMeta(meta);
        return it;
    }

    ItemStack glyph(Spell s) {
        List<String> lore = new ArrayList<>();
        lore.add("&8Гліф Сили, рівень " + s.level);
        lore.add("&7" + s.describe());
        if (s.comp != null) {
            lore.add("&7Компонент: " + s.comp.color + s.comp.title + (s.compAmount > 1 ? " ×" + s.compAmount : ""));
        }
        if (s.cooldown > 0) {
            lore.add("&7Кулдаун: " + fmt(s.cooldown));
        }
        lore.add("");
        lore.add("&8Поклади на пергамент в інвентарі.");
        return base(Material.PAPER, "glyph", s.id, "glyph_" + s.id, s.rim() + "◈ " + s.tag() + s.title, lore, 16);
    }

    ItemStack focus(Focus f) {
        List<String> lore = new ArrayList<>();
        lore.add("&8Магічний фокус");
        lore.add("&7Комірки: &f" + f.slots[0] + " &7/ &f" + f.slots[1] + " &7/ &f" + f.slots[2] + " &8(рівні 1/2/3)");
        lore.add("&7Каст: &f" + String.format(java.util.Locale.ROOT, "%.2f", f.castTicks / 20.0).replace('.', ',') + " с");
        lore.add("&7" + f.perk);
        lore.add("");
        lore.add("&8Пергамент в одній руці, фокус в іншій: тримай ПКМ.");
        ItemStack it = base(Material.STICK, "focus", f.id, "focus_" + f.id, f.color + f.title, lore, 1);
        it.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable()
                .consumeSeconds(3600f)
                .animation(ItemUseAnimation.BOW)
                .hasConsumeParticles(false)
                .sound(Key.key("minecraft:intentionally_empty"))
                .build());
        return it;
    }

    ItemStack parchment() {
        ItemStack it = base(Material.PAPER, "parchment", "parchment", "parchment", "&fПергамент з гліфами",
                List.of(), 1);
        writeParchment(it, List.of());
        return it;
    }

    ItemStack pouch() {
        return base(Material.BUNDLE, "pouch", "pouch", "pouch", "&6Сумочка компонентів",
                List.of("&7Тут лежать цінні компоненти заклинань.", "&8Приймає лише компоненти."), 1);
    }

    ItemStack comp(Comp c, int amount) {
        ItemStack it = base(Material.PAPER, "comp", c.id, "comp_" + c.id, c.color + c.title,
                List.of("&8Цінний компонент заклинань", "&8Клади в Сумочку компонентів."), 64);
        it.setAmount(Math.max(1, amount));
        return it;
    }

    // ------------------------------------------------------------------ читання

    String kind(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(type, PersistentDataType.STRING);
    }

    String idOf(ItemStack it) {
        if (it == null || it.isEmpty() || !it.hasItemMeta()) {
            return null;
        }
        return it.getItemMeta().getPersistentDataContainer().get(id, PersistentDataType.STRING);
    }

    boolean is(ItemStack it, String k) {
        return k.equals(kind(it));
    }

    Spell spellOf(ItemStack it) {
        return is(it, "glyph") ? Spell.of(idOf(it)) : null;
    }

    Focus focusOf(ItemStack it) {
        return is(it, "focus") ? Focus.of(idOf(it)) : null;
    }

    Comp compOf(ItemStack it) {
        return is(it, "comp") ? Comp.of(idOf(it)) : null;
    }

    List<Spell> parchmentGlyphs(ItemStack it) {
        List<Spell> out = new ArrayList<>();
        if (!is(it, "parchment")) {
            return out;
        }
        String raw = it.getItemMeta().getPersistentDataContainer().get(glyphs, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String p : raw.split(",")) {
            Spell s = Spell.of(p);
            if (s != null) {
                out.add(s);
            }
        }
        return out;
    }

    void writeParchment(ItemStack it, List<Spell> list) {
        ItemMeta meta = it.getItemMeta();
        StringBuilder sb = new StringBuilder();
        for (Spell s : list) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(s.id);
        }
        meta.getPersistentDataContainer().set(glyphs, PersistentDataType.STRING, sb.toString());
        List<Component> lore = new ArrayList<>();
        lore.add(text("&8Гнізда: " + list.size() + "/" + PARCHMENT_SOCKETS));
        for (int i = 0; i < PARCHMENT_SOCKETS; i++) {
            if (i < list.size()) {
                Spell s = list.get(i);
                lore.add(text((i == 0 ? "&f◆ " : "&7◇ ") + s.tag() + s.title + " &8(рів. " + s.level + ")"));
            } else {
                lore.add(text("&8◇ порожньо"));
            }
        }
        if (!list.isEmpty()) {
            Combo c = Combo.of(list);
            lore.add(text(""));
            lore.add(text(c != null ? "&dКомбінація: &f" + c.describe : "&7Заклинання: &f" + list.get(0).title));
        }
        lore.add(text(""));
        lore.add(text("&8Поклади Гліф Сили на пергамент, щоб вставити."));
        lore.add(text("&8ПКМ по пергаменту в інвентарі - вийняти останній."));
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    static String fmt(int sec) {
        return sec >= 60 ? (sec / 60) + " хв" + (sec % 60 > 0 ? " " + sec % 60 + " с" : "") : sec + " с";
    }
}
