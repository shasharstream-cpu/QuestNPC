package ua.questglyphs;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;

/** Рецепти Столу гліфів, шкатулки й трьох станцій (можна вимкнути: recipes.enabled). */
final class Recipes {

    private Recipes() {
    }

    private static final String[] IDS = {"glyph_table", "spell_table", "casket", "concentrator", "infuser", "lightning_catcher"};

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
        // Концентраційна: блок аметиста в обрамленні міді й глибинного сланцю
        ShapedRecipe conc = new ShapedRecipe(new NamespacedKey(pl, "concentrator"), pl.furniture.makeItem(Furniture.Kind.CONCENTRATOR));
        conc.shape("ACA", "CBC", "DDD");
        conc.setIngredient('A', Material.AMETHYST_SHARD);
        conc.setIngredient('C', Material.COPPER_INGOT);
        conc.setIngredient('B', Material.AMETHYST_BLOCK);
        conc.setIngredient('D', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(conc);
        // Наповнювальна: редстоун і лазурит навколо аметиста
        ShapedRecipe inf = new ShapedRecipe(new NamespacedKey(pl, "infuser"), pl.furniture.makeItem(Furniture.Kind.INFUSER));
        inf.shape("RAL", "IBI", "DDD");
        inf.setIngredient('R', Material.REDSTONE_BLOCK);
        inf.setIngredient('L', Material.LAPIS_BLOCK);
        inf.setIngredient('A', Material.AMETHYST_SHARD);
        inf.setIngredient('I', Material.IRON_INGOT);
        inf.setIngredient('B', Material.AMETHYST_BLOCK);
        inf.setIngredient('D', Material.POLISHED_DEEPSLATE);
        Bukkit.addRecipe(inf);
        // Ловець Блискавок: мідь, громовідвід, аметист
        ShapedRecipe cat = new ShapedRecipe(new NamespacedKey(pl, "lightning_catcher"), pl.furniture.makeItem(Furniture.Kind.CATCHER));
        cat.shape("CRC", "ABA", "CCC");
        cat.setIngredient('C', Material.COPPER_BLOCK);
        cat.setIngredient('R', new RecipeChoice.MaterialChoice(Material.LIGHTNING_ROD));
        cat.setIngredient('A', Material.AMETHYST_SHARD);
        cat.setIngredient('B', Material.AMETHYST_BLOCK);
        Bukkit.addRecipe(cat);
    }
}
