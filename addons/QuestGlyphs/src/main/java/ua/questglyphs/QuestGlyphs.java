package ua.questglyphs;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * QuestGlyphs - аддон QuestNPC: гліфи-Потоки, заряджені аметисти, шкатулка, три станції заряджання,
 * Стіл гліфів і заряджена зброя. Працює й без QuestNPC; з ним бачить кастомні предмети, істот і союзників.
 */
public final class QuestGlyphs extends JavaPlugin implements TabExecutor {

    private static QuestGlyphs instance;
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&').hexColors().build();

    Keys keys;
    Gear gear;
    Energy energy;
    Furniture furniture;
    Casket casket;
    Stations stations;
    GlyphTable table;
    Combat combat;
    Charged charged;
    Visuals visuals;
    Loot loot;
    AdminMenu menu;
    Bedrock bedrock;

    static QuestGlyphs get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        keys = new Keys(this);
        gear = new Gear(this);
        energy = new Energy(this);
        furniture = new Furniture(this);
        casket = new Casket(this);
        stations = new Stations(this);
        table = new GlyphTable(this);
        combat = new Combat(this);
        charged = new Charged(this);
        visuals = new Visuals(this);
        loot = new Loot(this);
        menu = new AdminMenu(this);
        bedrock = new Bedrock(this);
        for (Object o : new Object[]{gear, energy, furniture, casket, stations, table, combat, charged, visuals, loot, menu, bedrock}) {
            Bukkit.getPluginManager().registerEvents((org.bukkit.event.Listener) o, this);
        }
        energy.start();
        stations.start();
        combat.start();
        visuals.start();
        bedrock.start();
        Recipes.register(this);
        installDatapack();
        if (getCommand("glyphs") != null) {
            getCommand("glyphs").setExecutor(this);
            getCommand("glyphs").setTabCompleter(this);
        }
        getLogger().info("QuestGlyphs увімкнено: " + Flow.values().length + " Потоків"
                + (Bukkit.getPluginManager().getPlugin("QuestNPC") != null ? ", QuestNPC знайдено." : ", без QuestNPC."));
    }

    @Override
    public void onDisable() {
        Recipes.unregister(this);
        if (combat != null) {
            combat.stop();
        }
        if (stations != null) {
            stations.stop();
        }
        if (casket != null) {
            casket.stop();
        }
        if (table != null) {
            table.stop();
        }
        if (visuals != null) {
            visuals.stop();
        }
    }

    // ============================================================ утиліти

    Component text(String s) {
        return LEGACY.deserialize(s == null ? "" : s).decoration(TextDecoration.ITALIC, false);
    }

    int heatWindow() {
        return Math.max(1, getConfig().getInt("heat.window", 5));
    }

    // ============================================================ датапак з обробками броні

    /**
     * Обробки броні (руна Потоку на броні) живуть у датапаку: шаблони й матеріали обробок
     * не можна додати з плагіна. Кладемо датапак у світ; він підхопиться після перезапуску сервера.
     */
    private void installDatapack() {
        if (!getConfig().getBoolean("armor-trims.install-datapack", true) || Bukkit.getWorlds().isEmpty()) {
            return;
        }
        World w = Bukkit.getWorlds().get(0);
        File root = levelRoot(w.getWorldFolder());
        File dir = new File(root, "datapacks/questglyphs");
        File misplaced = new File(w.getWorldFolder(), "datapacks/questglyphs");
        if (!misplaced.getAbsoluteFile().equals(dir.getAbsoluteFile()) && misplaced.isDirectory()) {
            // 1.0.0 на Minecraft 26.x клав датапак у теку виміру (world/dimensions/minecraft/overworld), де сервер його не бачить.
            deleteTree(misplaced);
            getLogger().info("Прибрано датапак обробок з неправильної теки: " + misplaced.getPath());
        }
        String ver = getPluginMeta().getVersion();
        File stamp = new File(dir, ".version");
        try {
            if (stamp.isFile() && Files.readString(stamp.toPath()).trim().equals(ver)) {
                return;
            }
            boolean fresh = !dir.isDirectory();
            try (JarFile jar = new JarFile(getFile())) {
                Enumeration<JarEntry> en = jar.entries();
                while (en.hasMoreElements()) {
                    JarEntry e = en.nextElement();
                    if (e.isDirectory() || !e.getName().startsWith("datapack/")) {
                        continue;
                    }
                    File out = new File(dir, e.getName().substring("datapack/".length()));
                    out.getParentFile().mkdirs();
                    try (InputStream in = jar.getInputStream(e)) {
                        Files.copy(in, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
            Files.writeString(stamp.toPath(), ver);
            getLogger().warning("Датапак обробок броні " + (fresh ? "встановлено" : "оновлено") + " у " + dir.getPath()
                    + ". Перезапустіть сервер, щоб руни з'явились на броні.");
        } catch (IOException ex) {
            getLogger().warning("Не вдалось встановити датапак обробок: " + ex.getMessage());
        }
    }

    /** Тека рівня (де level.dat і datapacks). У 26.x getWorldFolder() вказує на теку виміру всередині неї. */
    static File levelRoot(File worldFolder) {
        File f = worldFolder.getAbsoluteFile();
        while (f != null) {
            if (new File(f, "level.dat").isFile()) {
                return f;
            }
            f = f.getParentFile();
        }
        return worldFolder;
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) {
            for (File k : kids) {
                deleteTree(k);
            }
        }
        f.delete();
    }

    // ============================================================ команда /glyphs

    List<String> giveIds() {
        List<String> out = new ArrayList<>();
        for (Flow f : Flow.values()) {
            for (int l = 1; l <= 3; l++) {
                out.add("glyph_" + f.id + "_" + l);
            }
        }
        out.add("amethyst");
        out.add("radiant");
        out.add("casket");
        for (Furniture.Kind k : Furniture.Kind.values()) {
            if (k != Furniture.Kind.CASKET) {
                out.add(k.id);
            }
        }
        return out;
    }

    /** Предмет за id з команди. arg - заряд для аметистів. */
    ItemStack make(String id, String arg) {
        id = id.toLowerCase(Locale.ROOT);
        if (id.startsWith("glyph_") && !id.equals("glyph_table")) {
            String rest = id.substring(6);
            int cut = rest.lastIndexOf('_');
            if (cut < 0) {
                return null;
            }
            Flow f = Flow.of(rest.substring(0, cut));
            int lvl;
            try {
                lvl = Integer.parseInt(rest.substring(cut + 1));
            } catch (NumberFormatException ex) {
                return null;
            }
            return f == null || lvl < 1 || lvl > 3 ? null : gear.makeGlyph(f, lvl);
        }
        double ch = energy.capacity();
        if (arg != null) {
            try {
                ch = Math.max(0, Math.min(energy.capacity(), Double.parseDouble(arg)));
            } catch (NumberFormatException ignored) {
            }
        }
        if (id.equals("amethyst")) {
            return energy.make(false, ch);
        }
        if (id.equals("radiant")) {
            return energy.make(true, ch);
        }
        Furniture.Kind k = Furniture.Kind.of(id);
        return k == null ? null : furniture.makeItem(k);
    }

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length == 0) {
            s.sendMessage(text("&d/glyphs menu &7- меню з усіма предметами аддона (взяти на тест)"));
            s.sendMessage(text("&d/glyphs give <гравець> <id> [кількість|заряд] &7- видати гліф, аметист, шкатулку чи станцію"));
            s.sendMessage(text("&d/glyphs list &7- усі id;  &d/glyphs energy [гравець] &7- скільки енергії"));
            s.sendMessage(text("&d/glyphs reload &7- перечитати config.yml"));
            return true;
        }
        switch (a[0].toLowerCase(Locale.ROOT)) {
            case "reload" -> {
                reloadConfig();
                Recipes.register(this);
                s.sendMessage(text("&aQuestGlyphs: налаштування перечитано."));
            }
            case "menu" -> {
                if (!(s instanceof Player p)) {
                    s.sendMessage(text("&cМеню відкривається лише гравцю."));
                    return true;
                }
                menu.open(p, 0);
            }
            case "list" -> s.sendMessage(text("&7" + String.join(", ", giveIds())));
            case "energy" -> {
                Player p = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : s instanceof Player pp ? pp : null;
                if (p == null) {
                    s.sendMessage(text("&cГравця не знайдено."));
                    return true;
                }
                s.sendMessage(text("&d" + p.getName() + ": &f" + Flow.f(energy.available(p)) + " &7енергії в аметистах."));
            }
            case "give" -> {
                if (a.length < 3) {
                    s.sendMessage(text("&c/glyphs give <гравець> <id> [кількість|заряд]"));
                    return true;
                }
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) {
                    s.sendMessage(text("&cГравця не знайдено."));
                    return true;
                }
                boolean amethyst = a[2].equalsIgnoreCase("amethyst") || a[2].equalsIgnoreCase("radiant");
                ItemStack it = make(a[2], amethyst && a.length > 3 ? a[3] : null);
                if (it == null) {
                    s.sendMessage(text("&cНевідомий id. /glyphs list"));
                    return true;
                }
                int n = 1;
                if (!amethyst && a.length > 3) {
                    try {
                        n = Math.max(1, Math.min(64, Integer.parseInt(a[3])));
                    } catch (NumberFormatException ignored) {
                    }
                }
                for (int i = 0; i < n; i++) {
                    p.getInventory().addItem(it.clone()).values().forEach(r -> p.getWorld().dropItemNaturally(p.getLocation(), r));
                }
                s.sendMessage(text("&aВидано " + p.getName() + ": " + a[2] + " ×" + n));
            }
            default -> s.sendMessage(text("&c/glyphs menu|give|list|energy|reload"));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command cmd, String label, String[] a) {
        List<String> opts = new ArrayList<>();
        if (a.length == 1) {
            opts.addAll(List.of("menu", "give", "list", "energy", "reload"));
        } else if (a.length == 2 && (a[0].equalsIgnoreCase("give") || a[0].equalsIgnoreCase("energy"))) {
            Bukkit.getOnlinePlayers().forEach(p -> opts.add(p.getName()));
        } else if (a.length == 3 && a[0].equalsIgnoreCase("give")) {
            opts.addAll(giveIds());
        }
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase(Locale.ROOT);
        opts.removeIf(o -> !o.toLowerCase(Locale.ROOT).startsWith(last));
        return opts;
    }
}
