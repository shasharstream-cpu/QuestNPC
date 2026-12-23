package ua.questglyphs;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.BundleMeta;

/**
 * Магія QuestGlyphs (з 1.1.0): Гліфи Сили, Пергамент з гліфами, фокуси, Сумочка компонентів, комірки заклинань,
 * Стіл Заклинача. Налаштування - секція magic у config.yml, команда /magic.
 */
final class Magic implements org.bukkit.command.TabExecutor {
    final QuestGlyphs plugin;
    MagicItems items;
    Pouch pouch;
    Wisteria wisteria;
    Altar altar;
    Seals seals;
    Caster caster;
    Effects effects;
    SpellTable table;
    FocusPerks perks;
    Hallow hallow;
    Guides guides;
    Codex codex;
    private final List<NamespacedKey> recipes = new ArrayList<>();

    Magic(QuestGlyphs plugin) {
        this.plugin = plugin;
    }

    /** Секція magic конфігу (зі значеннями за замовчуванням з jar). */
    org.bukkit.configuration.ConfigurationSection getConfig() {
        org.bukkit.configuration.ConfigurationSection s = plugin.getConfig().getConfigurationSection("magic");
        return s != null ? s : plugin.getConfig().createSection("magic");
    }

    Concentration concentration;

    void start() {
        items = new MagicItems(this);
        effects = new Effects(this);
        hallow = new Hallow(this);
        caster = new Caster(this);
        table = new SpellTable(this);
        perks = new FocusPerks(this);
        concentration = new Concentration(this);
        concentration.start();
        Bukkit.getPluginManager().registerEvents(perks, plugin);
        Bukkit.getPluginManager().registerEvents(caster, plugin);
        Bukkit.getPluginManager().registerEvents(effects, plugin);
        Bukkit.getPluginManager().registerEvents(hallow, plugin);
        guides = new Guides(this);
        guides.startScan();
        codex = new Codex(this);
        codex.load();
        Bukkit.getPluginManager().registerEvents(codex, plugin);
        Bukkit.getPluginManager().registerEvents(guides, plugin);
        Bukkit.getPluginManager().registerEvents(new MagicGuard(this), plugin);
        pouch = new Pouch(this);
        Bukkit.getPluginManager().registerEvents(pouch, plugin);
        wisteria = new Wisteria(this);
        Bukkit.getPluginManager().registerEvents(wisteria, plugin);
        wisteria.start();
        altar = new Altar(this);
        seals = new Seals(this);
        Bukkit.getPluginManager().registerEvents(seals, plugin);
        Bukkit.getPluginManager().registerEvents(new CreatureDrops(this), plugin);
        Bukkit.getPluginManager().registerEvents(new LadySword(this), plugin);
        Bukkit.getPluginManager().registerEvents(new ValkGear(this), plugin);
        caster.start();
        registerRecipes();
        if (plugin.getCommand("magic") != null) {
            plugin.getCommand("magic").setExecutor(this);
            plugin.getCommand("magic").setTabCompleter(this);
        }
    }

    void stop() {
        if (seals != null) {
            seals.stop();
        }
        if (wisteria != null) {
            wisteria.stop();
        }
        if (table != null) {
            table.stop();
        }
        if (caster != null) {
            caster.stop();
        }
        if (effects != null) {
            effects.stop();
        }
        for (NamespacedKey k : recipes) {
            Bukkit.removeRecipe(k);
        }
    }

    // ================================================================== рецепти

    private void registerRecipes() {
        for (NamespacedKey k : recipes) {
            Bukkit.removeRecipe(k);
        }
        recipes.clear();
        ShapelessRecipe wood = new ShapelessRecipe(key("focus_wood"), items.focus(Focus.WOOD));
        wood.addIngredient(Material.STICK);
        wood.addIngredient(Material.DEAD_BUSH);
        wood.addIngredient(Material.STRING);
        wood.addIngredient(Material.AMETHYST_SHARD);
        add(wood);

        ShapedRecipe copper = new ShapedRecipe(key("focus_copper"), items.focus(Focus.COPPER));
        copper.shape(" C ", " A ", " L ");
        copper.setIngredient('C', Material.COPPER_INGOT);
        copper.setIngredient('A', Material.AMETHYST_SHARD);
        copper.setIngredient('L', Material.LEATHER);
        add(copper);

        ShapedRecipe flint = new ShapedRecipe(key("focus_flint"), items.focus(Focus.FLINT));
        flint.shape(" F ", " A ", " B ");
        flint.setIngredient('F', Material.FLINT);
        flint.setIngredient('A', Material.AMETHYST_SHARD);
        flint.setIngredient('B', Material.BONE);
        add(flint);

        ShapedRecipe am = new ShapedRecipe(key("focus_amethyst"), items.focus(Focus.AMETHYST));
        am.shape(" Y ", "BCB", " B ");
        am.setIngredient('Y', Material.AMETHYST_BLOCK);
        am.setIngredient('C', Material.CALCITE);
        am.setIngredient('B', Material.BONE);
        add(am);

        ShapelessRecipe parch = new ShapelessRecipe(key("parchment"), items.parchment());
        parch.addIngredient(Material.PAPER);
        parch.addIngredient(Material.LEATHER);
        parch.addIngredient(Material.GOLD_NUGGET);
        add(parch);

        ShapedRecipe stylus = new ShapedRecipe(key("stylus"), items.stylus());
        stylus.shape("  A", " C ", "S  ");
        stylus.setIngredient('A', Material.AMETHYST_SHARD);
        stylus.setIngredient('C', Material.COPPER_INGOT);
        stylus.setIngredient('S', Material.STICK);
        add(stylus);

        ShapedRecipe pouch = new ShapedRecipe(key("pouch"), items.pouch());
        pouch.shape(" S ", "L L", "LLL");
        pouch.setIngredient('S', Material.STRING);
        pouch.setIngredient('L', Material.LEATHER);
        add(pouch);

        // сигіли: аметист + лазурит + реагент; Форми ще залізний самородок, Сили - золотий злиток
        for (Sigil g : Sigil.values()) {
            ShapelessRecipe r = new ShapelessRecipe(key("sigil_" + g.id), items.sigil(g));
            r.addIngredient(Material.AMETHYST_SHARD);
            r.addIngredient(Material.LAPIS_LAZULI);
            r.addIngredient(g.reagent);
            if (g.role == Sigil.Role.FORM) {
                r.addIngredient(Material.IRON_NUGGET);
            } else if (g.role == Sigil.Role.POWER) {
                r.addIngredient(Material.GOLD_INGOT);
            }
            add(r);
        }
    }

    private NamespacedKey key(String k) {
        return new NamespacedKey(plugin, "magic_" + k);
    }

    private void add(org.bukkit.inventory.Recipe r) {
        Bukkit.addRecipe(r);
        recipes.add(((org.bukkit.Keyed) r).getKey());
    }

    // ================================================================== повідомлення

    void actionbar(Player p, String legacy) {
        p.sendActionBar(MagicItems.text(legacy));
    }

    void msg(CommandSender s, String legacy) {
        s.sendMessage(MagicItems.text("&5[Магія] &r" + legacy));
    }

    // ================================================================== команди

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            if (!(s instanceof Player p)) {
                msg(s, "/magic give|rest|list|reload|wisteria [awakened]");
                return true;
            }
            info(p);
            return true;
        }
        if (a[0].equalsIgnoreCase("read") && s instanceof Player rp && a.length > 1) {
            Guides.Kind gk = Guides.Kind.of(a[1]);
            if (gk != null && guides.owns(rp, gk)) {
                guides.open(rp, gk);
            }
            return true;
        }
        if (!s.hasPermission("questmagic.admin")) {
            msg(s, "&cНемає прав.");
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "give" -> give(s, a);
            case "wisteria" -> {
                if (!(s instanceof Player p)) {
                    return true;
                }
                org.bukkit.block.Block tb = p.getTargetBlockExact(32);
                if (tb == null) {
                    msg(s, "&cДивись на землю, де виросте дерево.");
                    return true;
                }
                boolean aw = a.length > 1 && a[1].equalsIgnoreCase("awakened");
                wisteria.grow(tb.getRelative(org.bukkit.block.BlockFace.UP), aw, System.nanoTime());
                msg(s, aw ? "Пробуджена вістерія виросла." : "Гліцинія виросла.");
            }
            case "rest" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player p ? p : null;
                if (t == null) {
                    msg(s, "&cГравця не знайдено.");
                    return true;
                }
                caster.rest(t, true);
                msg(s, "Комірки " + t.getName() + " відновлено.");
            }
            case "list" -> {
                msg(s, "&fСигіли:");
                for (Sigil g : Sigil.values()) {
                    s.sendMessage(MagicItems.text("&8- &7" + g.id + " " + g.tag() + g.title + " &8(" + g.role.title + ")"));
                }
                msg(s, "&fІменні заклинання (секрет для гравців):");
                for (Spell sp : Spell.values()) {
                    s.sendMessage(MagicItems.text("&8- &" + sp.hex + sp.title + " &8= &7" + sp.recipeText()));
                }
                msg(s, "&fФокуси:");
                for (Focus f : Focus.values()) {
                    s.sendMessage(MagicItems.text("&8- &7" + f.id + " &f" + f.title));
                }
                msg(s, "&fКомпоненти:");
                for (Comp c : Comp.values()) {
                    s.sendMessage(MagicItems.text("&8- &7" + c.id + " &f" + c.title));
                }
            }
            case "reload" -> {
                plugin.reloadConfig();
                registerRecipes();
                msg(s, "Налаштування перезавантажено.");
            }
            default -> msg(s, "/magic give|rest|list|reload|wisteria [awakened]");
        }
        return true;
    }

    private void info(Player p) {
        Focus f = items.focusOf(p.getInventory().getItemInMainHand());
        if (f == null) {
            f = items.focusOf(p.getInventory().getItemInOffHand());
        }
        int[] u = caster.used(p);
        msg(p, "&fКомірки заклинань" + (f != null ? " (" + f.title + "&f)" : " &8(візьми фокус у руку, щоб бачити максимум)") + ":");
        for (int l = 1; l <= 3; l++) {
            String max = f != null ? String.valueOf(f.slots(l)) : "?";
            String left = f != null ? String.valueOf(Math.max(0, f.slots(l) - u[l - 1])) : "-" + u[l - 1];
            p.sendMessage(MagicItems.text("&8- &7Рівень " + l + ": &f" + left + "&7/" + max));
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Long> en : caster.cooldowns(p).entrySet()) {
            long left = en.getValue() - System.currentTimeMillis();
            if (left > 0) {
                sb.append("&f").append(en.getKey()).append(" &7").append(MagicItems.fmt((int) Math.ceil(left / 1000.0))).append("  ");
            }
        }
        if (!sb.isEmpty()) {
            p.sendMessage(MagicItems.text("&7Кулдауни: " + sb));
        }
    }

    ItemStack fullPouch(int each) {
        return pouch.full(each);
    }

    /** Тестовий набір: Стіл, фокус Майстра, 3 пергаменти, сумочка з компонентами, усі 24 сигіли. */
    List<ItemStack> kit() {
        List<ItemStack> out = new ArrayList<>();
        out.add(plugin.furniture.makeItem(Furniture.Kind.SPELL_TABLE));
        out.add(items.focus(Focus.MASTER));
        for (int i = 0; i < 3; i++) {
            out.add(items.parchment());
        }
        out.add(fullPouch(8));
        out.add(items.stylus());
        out.add(items.thunderStylus(Math.max(1, getConfig().getInt("stylus.thunder-charges", 4))));
        for (Sigil g : Sigil.values()) {
            out.add(items.sigil(g));
        }
        return out;
    }

    private void give(CommandSender s, String[] a) {
        if (a.length < 2) {
            msg(s, "/magic give <sigil|focus|comp|parchment|stylus|thunder-stylus|pouch|table|altar|kit|wisteria-sapling|wisteria-petals|seal|lady-sword|valk-spear|guide> [id] [гравець] [кількість]");
            return;
        }
        String what = a[1].toLowerCase(Locale.ROOT);
        boolean needsId = what.equals("sigil") || what.equals("focus") || what.equals("comp") || what.equals("seal") || what.equals("guide");
        int pi = needsId ? 3 : 2;
        Player t = a.length > pi ? Bukkit.getPlayerExact(a[pi]) : s instanceof Player p ? p : null;
        if (t == null) {
            msg(s, "&cГравця не знайдено.");
            return;
        }
        int amount = 1;
        if (a.length > pi + 1) {
            try {
                amount = Math.max(1, Integer.parseInt(a[pi + 1]));
            } catch (NumberFormatException ignored) {
                // лишаємо 1
            }
        }
        List<ItemStack> out = new ArrayList<>();
        switch (what) {
            case "sigil" -> {
                Sigil sg = a.length > 2 ? Sigil.of(a[2]) : null;
                if (sg == null) {
                    msg(s, "&cНевідомий сигіл. /magic list");
                    return;
                }
                ItemStack it = items.sigil(sg);
                it.setAmount(Math.min(16, amount));
                out.add(it);
            }
            case "focus" -> {
                Focus f = a.length > 2 ? Focus.of(a[2]) : null;
                if (f == null) {
                    msg(s, "&cНевідомий фокус. /magic list");
                    return;
                }
                out.add(items.focus(f));
            }
            case "comp" -> {
                Comp c = a.length > 2 ? Comp.of(a[2]) : null;
                if (c == null) {
                    msg(s, "&cНевідомий компонент. /magic list");
                    return;
                }
                out.add(items.comp(c, Math.min(64, amount)));
            }
            case "parchment" -> out.add(items.parchment());
            case "stylus" -> out.add(items.stylus());
            case "thunder-stylus" -> out.add(items.thunderStylus(Math.max(1, getConfig().getInt("stylus.thunder-charges", 4))));
            case "pouch" -> out.add(items.pouch());
            case "wisteria-sapling" -> {
                ItemStack sp = wisteria.sapling();
                sp.setAmount(Math.min(64, amount));
                out.add(sp);
            }
            case "wisteria-petals" -> out.add(wisteria.petals(Math.min(64, amount)));
            case "lady-sword" -> out.add(items.ladySword());
            case "valk-spear" -> out.add(items.valkSpear());
            case "guide" -> {
                if (a.length > 2 && a[2].equalsIgnoreCase("all")) {
                    for (Guides.Kind g : Guides.Kind.values()) {
                        out.add(guides.item(g));
                    }
                } else if (a.length > 2 && Guides.Kind.of(a[2]) != null) {
                    out.add(guides.item(Guides.Kind.of(a[2])));
                } else {
                    msg(s, "&cЯкий довідник? spell, glyph, ritual або all");
                    return;
                }
            }
            case "seal" -> {
                if (a.length > 2 && a[2].equalsIgnoreCase("all")) {
                    for (Seals.Def d : Seals.ALL) {
                        out.add(seals.item(d.id()));
                    }
                } else if (a.length > 2 && Seals.def(a[2].toLowerCase(Locale.ROOT)) != null) {
                    out.add(seals.item(a[2].toLowerCase(Locale.ROOT)));
                } else {
                    msg(s, "&cНевідома печать. Є: all, thurisaz, raidho, perthro, algiz, wisteria, isa, ehwaz, jera, ingwaz");
                    return;
                }
            }
            case "table" -> out.add(plugin.furniture.makeItem(Furniture.Kind.SPELL_TABLE));
            case "altar" -> out.add(plugin.furniture.makeItem(Furniture.Kind.RITUAL_ALTAR));
            case "kit" -> out.addAll(kit());
            default -> {
                msg(s, "&cЩо видати? sigil, focus, comp, parchment, stylus, thunder-stylus, pouch, table, altar, kit, wisteria-sapling, wisteria-petals, seal");
                return;
            }
        }
        for (ItemStack it : out) {
            for (ItemStack left : t.getInventory().addItem(it).values()) {
                t.getWorld().dropItem(t.getLocation(), left);
            }
        }
        msg(s, "Видано " + t.getName() + ": " + what + (needsId ? " " + a[2] : "") + ".");
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> opts = new ArrayList<>();
        if (a.length == 1) {
            opts.addAll(s.hasPermission("questmagic.admin") ? List.of("give", "rest", "list", "reload", "wisteria") : List.of());
        } else if (a.length == 2 && a[0].equalsIgnoreCase("give")) {
            opts.addAll(List.of("sigil", "focus", "comp", "parchment", "stylus", "thunder-stylus", "pouch", "table", "altar", "kit", "wisteria-sapling", "wisteria-petals", "seal", "lady-sword", "valk-spear", "guide"));
        } else if (a.length == 3 && a[0].equalsIgnoreCase("give")) {
            switch (a[1].toLowerCase(Locale.ROOT)) {
                case "sigil" -> { for (Sigil g : Sigil.values()) opts.add(g.id); }
                case "focus" -> { for (Focus f : Focus.values()) opts.add(f.id); }
                case "comp" -> { for (Comp c : Comp.values()) opts.add(c.id); }
                case "guide" -> { opts.add("all"); opts.addAll(Guides.ids()); }
                case "seal" -> { opts.add("all"); for (Seals.Def d : Seals.ALL) opts.add(d.id()); }
                default -> Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
            }
        } else if ((a.length == 2 && a[0].equalsIgnoreCase("rest")) || (a.length == 4 && a[0].equalsIgnoreCase("give"))) {
            Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
        }
        String last = a[a.length - 1].toLowerCase(Locale.ROOT);
        opts.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return opts;
    }
}
