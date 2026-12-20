package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;

/** Рецепти Столу гліфів, шкатулки й трьох станцій (можна вимкнути: recipes.enabled). */
final class Recipes {

    private Recipes() {
    }

    private static final String[] IDS = {"glyph_table", "spell_table", "casket", "concentrator", "infuser", "lightning_catcher", "ritual_altar"};

    static boolean ours(Recipe r) {
        return r instanceof Keyed kd && kd.getKey().getNamespace().equals("questglyphs");
    }

    static void unregister(QuestGlyphs pl) {
        for (String id : IDS) {
            Bukkit.removeRecipe(new NamespacedKey(pl, id));
        }
    }

    static void register(QuestGlyphs pl) {
        unregister(pl);
        if (!pl.getConfig().getBoolean("recipes.enabled", true)) {
            return;
        }
        // Стіл гліфів: золото й аметист, дошки темного дуба, полірований глибинний сланець
        ShapedRecipe table = new ShapedRecipe(new NamespacedKey(pl, "glyph_table"), pl.furniture.makeItem(Furniture.Kind.GLYPH_TABLE));
        table.shape("GAG", "PPP", " S ");
        table.setIngredient('G', Material.GOLD_INGOT);
        table.setIngredient('A', Material.AMETHYST_SHARD);
        table.setIngredient('P', Material.DARK_OAK_PLANKS);
        table.setIngredient('S', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(table);
        // Шкатулка: темний дуб, золото, аметист
        ShapedRecipe spell = new ShapedRecipe(new NamespacedKey(pl, "spell_table"), pl.furniture.makeItem(Furniture.Kind.SPELL_TABLE));
        spell.shape("ABA", "GLG", " S ");
        spell.setIngredient('A', Material.AMETHYST_SHARD);
        spell.setIngredient('B', Material.BOOK);
        spell.setIngredient('G', Material.GOLD_INGOT);
        spell.setIngredient('L', Material.LECTERN);
        spell.setIngredient('S', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(spell);

        ShapedRecipe casket = new ShapedRecipe(new NamespacedKey(pl, "casket"), pl.furniture.makeItem(Furniture.Kind.CASKET));
        casket.shape(" G ", "PAP", "PPP");
        casket.setIngredient('G', Material.GOLD_INGOT);
        casket.setIngredient('A', Material.AMETHYST_SHARD);
        casket.setIngredient('P', Material.DARK_OAK_SLAB);
        Bukkit.addRecipe(casket);
        // Концентраційна (перша сходинка): блок аметиста в обрамленні міді, під ним мох - живиться життям
        ShapedRecipe conc = new ShapedRecipe(new NamespacedKey(pl, "concentrator"), pl.furniture.makeItem(Furniture.Kind.CONCENTRATOR));
        conc.shape("ACA", "CBC", "MMM");
        conc.setIngredient('A', Material.AMETHYST_SHARD);
        conc.setIngredient('C', Material.COPPER_INGOT);
        conc.setIngredient('B', Material.AMETHYST_BLOCK);
        conc.setIngredient('M', Material.MOSS_BLOCK);
        Bukkit.addRecipe(conc);
        // Наповнювальна (друга): редстоун і лазурит, а в центрі заряджений аметист з Концентратора
        ShapedRecipe inf = new ShapedRecipe(new NamespacedKey(pl, "infuser"), pl.furniture.makeItem(Furniture.Kind.INFUSER));
        inf.shape("RAL", "IEI", "DDD");
        inf.setIngredient('R', Material.REDSTONE_BLOCK);
        inf.setIngredient('L', Material.LAPIS_BLOCK);
        inf.setIngredient('A', Material.AMETHYST_SHARD);
        inf.setIngredient('I', Material.IRON_INGOT);
        inf.setIngredient('E', Material.AMETHYST_SHARD); // перевіряє Guard: лише заряджений
        inf.setIngredient('D', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(inf);
        // Ловець Блискавок (вершина): Концентраційна станція, обкладена сигілами бурі, громовідвід і мідь
        ShapedRecipe cat = new ShapedRecipe(new NamespacedKey(pl, "lightning_catcher"), pl.furniture.makeItem(Furniture.Kind.CATCHER));
        cat.shape("TRT", "WKH", "CCC");
        cat.setIngredient('R', new RecipeChoice.MaterialChoice(Material.LIGHTNING_ROD));
        cat.setIngredient('K', new RecipeChoice.ExactChoice(pl.furniture.makeItem(Furniture.Kind.CONCENTRATOR)));
        cat.setIngredient('C', Material.COPPER_BLOCK);
        if (pl.magic != null) {
            cat.setIngredient('T', new RecipeChoice.ExactChoice(pl.magic.items.sigil(Sigil.THURISAZ)));
            cat.setIngredient('W', new RecipeChoice.ExactChoice(pl.magic.items.sigil(Sigil.RAIDHO)));
            cat.setIngredient('H', new RecipeChoice.ExactChoice(pl.magic.items.sigil(Sigil.HAGALAZ)));
        } else {
            cat.setIngredient('T', Material.PAPER);
            cat.setIngredient('W', Material.PAPER);
            cat.setIngredient('H', Material.PAPER);
        }
        Bukkit.addRecipe(cat);
        // Ритуальний Вівтар: пелюстки гліцинії, мох, золото, блок аметиста, глибинний сланець
        if (pl.magic != null) {
            ShapedRecipe alt = new ShapedRecipe(new NamespacedKey(pl, "ritual_altar"), pl.furniture.makeItem(Furniture.Kind.RITUAL_ALTAR));
            alt.shape("PGP", "MBM", "DDD");
            alt.setIngredient('P', new RecipeChoice.ExactChoice(pl.magic.wisteria.petals(1)));
            alt.setIngredient('G', Material.GOLD_INGOT);
            alt.setIngredient('M', Material.MOSSY_COBBLESTONE);
            alt.setIngredient('B', Material.AMETHYST_BLOCK);
            alt.setIngredient('D', Material.POLISHED_DEEPSLATE);
            Bukkit.addRecipe(alt);
        }
    }

    /**
     * Інші слухачі забороняють станції, сигіли й заряджені аметисти як інгредієнти.
     * Для сходинок станцій цей слухач (останнім) перевіряє рецепт сам і повертає результат.
     */
    static final class Guard implements Listener {
        private final QuestGlyphs pl;

        Guard(QuestGlyphs pl) {
            this.pl = pl;
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onCraft(PrepareItemCraftEvent e) {
            if (!(e.getRecipe() instanceof ShapedRecipe r) || !r.getKey().getNamespace().equals("questglyphs")) {
                return;
            }
            String id = r.getKey().getKey();
            ItemStack[] m = e.getInventory().getMatrix();
            if (m.length < 9) {
                return;
            }
            if (id.equals("infuser")) {
                e.getInventory().setResult(charged(m[4]) && plainAll(m, 4) ? r.getResult() : null);
            } else if (id.equals("lightning_catcher")) {
                e.getInventory().setResult(catcherOk(m) ? r.getResult() : null);
            }
        }

        /** Заряджений аметист, наповнений щонайменше на recipes.charged-amethyst-min відсотків. */
        private boolean charged(ItemStack it) {
            if (!pl.energy.isAmethyst(it)) {
                return false;
            }
            double min = pl.getConfig().getDouble("recipes.charged-amethyst-min", 90) / 100.0;
            return pl.energy.charge(it) + 1e-6 >= pl.energy.capacity() * min;
        }

        /** Решта слотів - звичайні предмети, без заряджених аметистів і предметів магії. */
        private boolean plainAll(ItemStack[] m, int skip) {
            for (int i = 0; i < m.length; i++) {
                if (i != skip && (pl.energy.isAmethyst(m[i]) || pl.furniture.kindOfItem(m[i]) != null
                        || pl.magic != null && pl.magic.items.kind(m[i]) != null)) {
                    return false;
                }
            }
            return true;
        }

        private boolean catcherOk(ItemStack[] m) {
            if (pl.magic == null || pl.furniture.kindOfItem(m[4]) != Furniture.Kind.CONCENTRATOR) {
                return false;
            }
            Sigil[] need = {Sigil.THURISAZ, null, Sigil.THURISAZ, Sigil.RAIDHO, null, Sigil.HAGALAZ};
            for (int i = 0; i < need.length; i++) {
                if (need[i] != null && pl.magic.items.sigilOf(m[i]) != need[i]) {
                    return false;
                }
            }
            return true;
        }
    }
}
