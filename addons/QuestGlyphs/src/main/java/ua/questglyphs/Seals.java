package ua.questglyphs;

import java.util.List;
import org.bukkit.inventory.ItemStack;

/** Печаті: одноразові предмети з дивними ефектами, що народжуються на Ритуальному Вівтарі. Рецепти - згодом. */
final class Seals {
    record Recipe(String seal, double energy) {
    }

    private final Magic m;

    Seals(Magic m) {
        this.m = m;
    }

    /** Рецепт, що точно збігається з розкладеним на вівтарі, або null. */
    Recipe match(List<ItemStack> on) {
        return null;
    }

    ItemStack item(String id) {
        return new ItemStack(org.bukkit.Material.PAPER);
    }
}
