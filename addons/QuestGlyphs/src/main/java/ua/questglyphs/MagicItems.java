package ua.questglyphs;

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

/** Предмети магії. Тип і id - у PDC (questmagic:type, questmagic:id), гнізда пергаменту (сигіли) - questmagic:glyphs. */
final class MagicItems {
    static final int PARCHMENT_SOCKETS = 3;

    final NamespacedKey type;
    final NamespacedKey id;
    final NamespacedKey glyphs;
    final NamespacedKey charges;
    final NamespacedKey hallow;
    private final Magic pl;

    MagicItems(Magic pl) {
        this.pl = pl;
        this.type = new NamespacedKey(pl.plugin, "magic_type");
        this.id = new NamespacedKey(pl.plugin, "magic_id");
        this.glyphs = new NamespacedKey(pl.plugin, "magic_glyphs");
        this.charges = new NamespacedKey(pl.plugin, "magic_stylus_charges");
        this.hallow = new NamespacedKey(pl.plugin, "magic_hallow");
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

    ItemStack sigil(Sigil s) {
        List<String> lore = new ArrayList<>();
        lore.add("&8" + s.latin + " · " + s.meaning);
        lore.add(s.role.color + s.role.title + "&7: " + s.describe);
        lore.add("");
        lore.add("&8Впиши в пергамент на Столі Заклинача.");
        lore.add("&8Поєднання сигілів складає заклинання.");
        return base(Material.PAPER, "sigil", s.id, "sigil_" + s.id, s.tag() + "◈ " + s.title, lore, 16);
    }

    ItemStack focus(Focus f) {
        List<String> lore = new ArrayList<>();
        lore.add("&8Магічний фокус");
        lore.add("&7Комірки: &f" + f.slots[0] + " &7/ &f" + f.slots[1] + " &7/ &f" + f.slots[2] + " &8(рівні 1/2/3)");
        lore.add("&7Каст: &f" + String.format(java.util.Locale.ROOT, "%.2f", f.castTicks / 20.0).replace('.', ',') + " с");
        for (String line : f.perk.split("\\|")) {
            lore.add("&7" + line);
        }
        lore.add("");
        lore.add("&8Пергамент в одній руці, фокус в іншій: тримай ПКМ.");
        ItemStack it = base(Material.STICK, "focus", f.id, "focus_" + f.id, f.color + f.title, lore, 1);
        it.setData(DataComponentTypes.CONSUMABLE, Consumable.consumable()
                .consumeSeconds(3600f)
                .animation(ItemUseAnimation.BOW)
                .hasConsumeParticles(false)
                .sound(Key.key("minecraft:intentionally_empty"))
                .build());
        if (f == Focus.COPPER && pl.perks != null) {
            pl.perks.refresh(it);
        }
        return it;
    }

    ItemStack parchment() {
        ItemStack it = base(Material.PAPER, "parchment", "parchment", "parchment", "&fПергамент заклинання",
                List.of(), 1);
        writeParchment(it, List.of());
        return it;
    }

    /** Печать: багаторазовий талісман із вівтаря гліцинії (див. Seals). */
    ItemStack seal(String id, String name, List<String> lore) {
        return base(Material.PAPER, "seal", id, "seal_" + id, name, lore, 1);
    }

    /** Стилус: без власної енергії, тягне її з аметистів в інвентарі за підвищеною ціною. */
    ItemStack stylus() {
        double mult = pl.getConfig().getDouble("stylus.cost-multiplier", 1.5);
        return base(Material.STICK, "stylus", "stylus", "stylus", "&dСтилус Заклинача",
                List.of("&7Ним вписують сигіли в пергамент на Столі Заклинача.",
                        "&7Своєї енергії не має: тягне її з заряджених аметистів",
                        "&7в інвентарі, і бере &f×" + Flow.f(mult) + "&7 від ціни.",
                        "",
                        "&8Поклади в Ловця Блискавок під час грози,",
                        "&8щоб зарядити його небесним вогнем."), 1);
    }

    /** Громовий стилус: заряди замість аметистів, один заряд на сувій. */
    ItemStack thunderStylus(int n) {
        ItemStack it = base(Material.STICK, "stylus", "thunder", "thunder_stylus", "&bГромовий стилус", List.of(), 1);
        setCharges(it, n);
        return it;
    }

    boolean isStylus(ItemStack it) {
        return is(it, "stylus");
    }

    int chargesOf(ItemStack it) {
        if (!isStylus(it)) {
            return 0;
        }
        return it.getItemMeta().getPersistentDataContainer().getOrDefault(charges, PersistentDataType.INTEGER, 0);
    }

    /** Заряди громового стилуса; 0 повертає його до звичайного. */
    void setCharges(ItemStack it, int n) {
        if (n <= 0) {
            ItemStack plain = stylus();
            it.setItemMeta(plain.getItemMeta());
            return;
        }
        int max = Math.max(1, pl.getConfig().getInt("stylus.thunder-charges", 4));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(text("&bГромовий стилус"));
        StringBuilder bar = new StringBuilder();
        for (int i = 0; i < max; i++) {
            bar.append(i < n ? "&e⚡" : "&8⚡");
        }
        meta.lore(List.of(text("&7Небесний вогонь у наконечнику."),
                text("&7Заряди: " + bar + " &f" + n + "&7/&f" + max),
                text("&7Кожен сувій забирає один заряд,"),
                text("&7скільки б сигілів у ньому не було. Аметисти не потрібні."),
                text(""),
                text("&8Згаснувши, стане звичайним стилусом.")));
        meta.setEnchantmentGlintOverride(true);
        if (pl.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", "thunder_stylus"));
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(id, PersistentDataType.STRING, "thunder");
        pdc.set(charges, PersistentDataType.INTEGER, n);
        it.setItemMeta(meta);
    }

    ItemStack pouch() {
        ItemStack it = base(Material.PAPER, "pouch", "pouch", "pouch", "&6Сумочка компонентів",
                List.of("&7ПКМ - відкрити. Компонент на сумочку (ПКМ) - вкласти.", "&7Автозбір: &aувімкнено", "&8Порожньо."), 1);
        return it;
    }

    /** Меч Дівчати Трояндового Куща: залізний меч з власною моделлю; бонуси - у LadySword. */
    ItemStack ladySword() {
        ItemStack it = base(Material.IRON_SWORD, "lady_sword", "lady_sword", "lady_sword", "&#ff4a5eМеч Дівчати Трояндового Куща", List.of(
                "&8&oЛезо обплетене тереном, що не в'яне.",
                "&7Терен: удар лишає рану, що кровить 3 с.",
                "",
                "&#ff4a5eУ парі з Червоною Трояндою Дівчати &7(у другій руці):",
                "&7 · кожен удар повертає трохи здоров'я;",
                "&7 · &fПКМ&7: Червона стежка - ривок уперед, пелюстки ранять ворогів;",
                "&7 · &fShift+ПКМ&7: Терновий полон - пагони тримають ворога 3 с.",
                "",
                "&8Лагодження (Mending) на нього не лягає."), 0);
        ItemMeta meta = it.getItemMeta();
        meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_DAMAGE, new org.bukkit.attribute.AttributeModifier(
                new NamespacedKey(pl.plugin, "lady_sword_damage"), 7.0, org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER,
                org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_SPEED, new org.bukkit.attribute.AttributeModifier(
                new NamespacedKey(pl.plugin, "lady_sword_speed"), -2.3, org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER,
                org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        if (meta instanceof org.bukkit.inventory.meta.Damageable dm) {
            dm.setMaxDamage(Math.max(1, pl.getConfig().getInt("lady-sword.durability", 900)));
        }
        it.setItemMeta(meta);
        return it;
    }

    /** Спис Валькірії: одноручний, зі щитом у другій руці. Бонуси - у ValkGear. */
    ItemStack valkSpear() {
        ItemStack it = base(Material.IRON_SWORD, "valk_spear", "valk_spear", "valk_spear", "&#ffe08aСпис Валькірії", List.of(
                "&8&oЯсеневе древко, вістря з вушками. Створений для строю зі щитом.",
                "&7Довгий: дістає на 1.5 блока далі за меч. Не рубає навколо.",
                "&7Прокол: ворог просто за ціллю дістає половину шкоди.",
                "&7Контрудар: прийняв удар на щит - наступний укол за 1.5 с подвійний.",
                "&7Натиск: удар на бігу вибиває щит із рук супротивника.",
                "&7Удар щитом: щит піднятий + &fShift&7 (або &fF&7). Одразу після блоку - сильніший.",
                "",
                "&#ffe08aУ парі з Пір'їною Валькірії &7(в інвентарі): після планерування - піке.",
                "",
                "&8Лагодження (Mending) на нього не лягає."), 0);
        ItemMeta meta = it.getItemMeta();
        meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_DAMAGE, new org.bukkit.attribute.AttributeModifier(
                new NamespacedKey(pl.plugin, "valk_spear_damage"), pl.getConfig().getDouble("valk-spear.damage", 6.0),
                org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER, org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(org.bukkit.attribute.Attribute.ATTACK_SPEED, new org.bukkit.attribute.AttributeModifier(
                new NamespacedKey(pl.plugin, "valk_spear_speed"), -2.6, org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER,
                org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(org.bukkit.attribute.Attribute.ENTITY_INTERACTION_RANGE, new org.bukkit.attribute.AttributeModifier(
                new NamespacedKey(pl.plugin, "valk_spear_reach"), pl.getConfig().getDouble("valk-spear.reach", 1.5),
                org.bukkit.attribute.AttributeModifier.Operation.ADD_NUMBER, org.bukkit.inventory.EquipmentSlotGroup.MAINHAND));
        if (meta instanceof org.bukkit.inventory.meta.Damageable dm) {
            dm.setMaxDamage(Math.max(1, pl.getConfig().getInt("valk-spear.durability", 1100)));
        }
        it.setItemMeta(meta);
        return it;
    }

    ItemStack comp(Comp c, int amount) {
        if (!c.trophy()) {
            return new ItemStack(c.vanilla, Math.max(1, Math.min(c.vanilla.getMaxStackSize(), amount)));
        }
        ItemStack it = base(Material.PAPER, "comp", c.id, "comp_" + c.id, c.color + c.title,
                List.of("&8&o" + c.flavor, (c.id.startsWith("mara_") ? "&8Трофей Мари: компонент тіньових заклинань." : c.id.startsWith("storm_") ? "&8Трофей Грозового Блукача: компонент громових заклинань." : c.id.startsWith("lady_") ? "&8Трофей Дівчати Трояндового Куща. Колись із неї зроблять іншу печать." : c.id.startsWith("valk_") ? "&7Поки при тобі: падіння з висоти стає плавним планеруванням. &8Зі Списом Валькірії - піке." : "&8Трофей іллагерів: компонент сильних заклинань."), "&8Клади в Сумочку компонентів."), 64);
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

    Sigil sigilOf(ItemStack it) {
        return is(it, "sigil") ? Sigil.of(idOf(it)) : null;
    }

    Focus focusOf(ItemStack it) {
        return is(it, "focus") ? Focus.of(idOf(it)) : null;
    }

    Comp compOf(ItemStack it) {
        if (it == null || it.isEmpty()) {
            return null;
        }
        if (is(it, "comp")) {
            Comp c = Comp.of(idOf(it));
            return c != null && c.trophy() ? c : null;
        }
        // лише звичайний ванільний предмет: заряджені аметисти й інші предмети з даними плагінів не рахуються
        if (it.hasItemMeta() && !it.getItemMeta().getPersistentDataContainer().isEmpty()) {
            return null;
        }
        return Comp.ofMaterial(it.getType());
    }

    List<Sigil> parchmentSigils(ItemStack it) {
        List<Sigil> out = new ArrayList<>();
        if (!is(it, "parchment")) {
            return out;
        }
        String raw = it.getItemMeta().getPersistentDataContainer().get(glyphs, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String p : raw.split(",")) {
            Sigil s = Sigil.of(p);
            if (s != null) {
                out.add(s);
            }
        }
        return out;
    }

    /** Освячення сувою трофеями: трофей -> заряди (порядок збережено). */
    java.util.Map<Comp, Integer> hallowOf(ItemStack it) {
        java.util.Map<Comp, Integer> out = new java.util.LinkedHashMap<>();
        if (!is(it, "parchment")) {
            return out;
        }
        String raw = it.getItemMeta().getPersistentDataContainer().get(hallow, PersistentDataType.STRING);
        if (raw == null || raw.isBlank()) {
            return out;
        }
        for (String p : raw.split(",")) {
            String[] a = p.split(":");
            Comp c = Comp.of(a[0]);
            int n = 0;
            try {
                n = a.length > 1 ? Integer.parseInt(a[1].trim()) : 0;
            } catch (NumberFormatException ignored) {
            }
            if (c != null && n > 0) {
                out.put(c, n);
            }
        }
        return out;
    }

    void writeHallow(ItemStack it, java.util.Map<Comp, Integer> m) {
        ItemMeta meta = it.getItemMeta();
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<Comp, Integer> en : m.entrySet()) {
            if (en.getValue() <= 0) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(en.getKey().id).append(':').append(en.getValue());
        }
        if (sb.isEmpty()) {
            meta.getPersistentDataContainer().remove(hallow);
        } else {
            meta.getPersistentDataContainer().set(hallow, PersistentDataType.STRING, sb.toString());
        }
        it.setItemMeta(meta);
        writeParchment(it, parchmentSigils(it));
    }

    void writeParchment(ItemStack it, List<Sigil> list) {
        ItemMeta meta = it.getItemMeta();
        StringBuilder sb = new StringBuilder();
        for (Sigil s : list) {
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
                Sigil s = list.get(i);
                lore.add(text("&7◆ " + s.tag() + s.title + " &8(" + s.role.title + ")"));
            } else {
                lore.add(text("&8◇ порожньо"));
            }
        }
        String name = "&fПергамент заклинання";
        if (!list.isEmpty()) {
            Incant inc = Incant.of(list, null);
            if (inc.problem() != null) {
                name = "&7Незавершений сувій";
            } else if (inc.named() != null) {
                name = "&d✦ Сувій: " + inc.tag() + "&l" + inc.title();
            } else if (inc.wild()) {
                name = "&cСувій дикої магії";
            } else {
                name = "&fСувій: " + inc.tag() + inc.title();
            }
        }
        meta.displayName(text(name));
        if (pl.getConfig().getBoolean("use-item-models", true)) {
            meta.setItemModel(new NamespacedKey("questmagic", scrollModel(list)));
        }
        if (!list.isEmpty()) {
            lore.add(text(""));
            for (String l : Incant.of(list, null).lore()) {
                lore.add(text(l));
            }
        }
        java.util.Map<Comp, Integer> hal = hallowOf(it);
        if (!hal.isEmpty()) {
            lore.add(text(""));
            lore.add(text("&#ffe08a✦ Освячено:"));
            for (java.util.Map.Entry<Comp, Integer> en : hal.entrySet()) {
                lore.add(text(en.getKey().color + "  " + Hallow.title(en.getKey()) + " &8(" + en.getValue() + " зар.)&7 - " + Hallow.describe(en.getKey())));
            }
        }
        lore.add(text(""));
        lore.add(text("&8Сигіли вписуються й виймаються на Столі Заклинача."));
        meta.lore(lore);
        it.setItemMeta(meta);
    }

    /** Вигляд сувою: чистий пергамент, сувій своєї Стихії, золотий для іменного, потрісканий для дикої магії. */
    static String scrollModel(List<Sigil> list) {
        if (list.isEmpty()) {
            return "parchment";
        }
        Incant inc = Incant.of(list, null);
        if (inc.problem() != null) {
            return "parchment";
        }
        if (inc.wild()) {
            return "scroll_wild";
        }
        Sigil el = inc.element();
        if (el == null) {
            for (Sigil s : list) {
                if (s.role == Sigil.Role.ELEMENT) {
                    el = s;
                    break;
                }
            }
        }
        if (el == null) {
            return "parchment";
        }
        return (inc.named() != null ? "scroll_named_" : "scroll_") + el.id;
    }

    static String fmt(int sec) {
        return sec >= 60 ? (sec / 60) + " хв" + (sec % 60 > 0 ? " " + sec % 60 + " с" : "") : sec + " с";
    }
}
