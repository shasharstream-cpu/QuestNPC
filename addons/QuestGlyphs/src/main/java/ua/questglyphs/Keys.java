package ua.questglyphs;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Усі ключі PersistentDataContainer аддона й ключі QuestNPC, які він читає. */
final class Keys {

    // --- свої
    final NamespacedKey glyph;
    final NamespacedKey sockets;
    final NamespacedKey loreN;
    final NamespacedKey amethyst;
    final NamespacedKey charge;
    final NamespacedKey chargeAt;
    final NamespacedKey casket;
    final NamespacedKey casketId;
    final NamespacedKey contents;
    final NamespacedKey furniture;
    final NamespacedKey last;
    final NamespacedKey fuel;
    final NamespacedKey weaponCharge;
    final NamespacedKey gui;
    final NamespacedKey glide;
    final NamespacedKey current;
    final NamespacedKey holo;
    /** ItemDisplay, який Bedrock-гравцям показується завислим предметом (Bedrock не бачить дисплеїв). */
    final NamespacedKey mirror;

    // --- QuestNPC (читаємо, якщо він стоїть)
    final NamespacedKey qCustomItem = new NamespacedKey("questnpc", "custom_item");
    final NamespacedKey qChargeMax = new NamespacedKey("questnpc", "charge_max");
    final NamespacedKey qStrike = new NamespacedKey("questnpc", "strike");
    final NamespacedKey qCreature = new NamespacedKey("questnpc", "creature");
    final NamespacedKey qOwner = new NamespacedKey("questnpc", "creature_owner");
    final NamespacedKey qAlly = new NamespacedKey("questnpc", "creature_ally");

    Keys(Plugin pl) {
        glyph = new NamespacedKey(pl, "glyph");
        sockets = new NamespacedKey(pl, "sockets");
        loreN = new NamespacedKey(pl, "lore_n");
        amethyst = new NamespacedKey(pl, "amethyst");
        charge = new NamespacedKey(pl, "charge");
        chargeAt = new NamespacedKey(pl, "charge_at");
        casket = new NamespacedKey(pl, "casket");
        casketId = new NamespacedKey(pl, "casket_id");
        contents = new NamespacedKey(pl, "contents");
        furniture = new NamespacedKey(pl, "furniture");
        last = new NamespacedKey(pl, "last");
        fuel = new NamespacedKey(pl, "fuel");
        weaponCharge = new NamespacedKey(pl, "weapon_charge");
        gui = new NamespacedKey(pl, "gui");
        glide = new NamespacedKey(pl, "glide");
        current = new NamespacedKey(pl, "current");
        holo = new NamespacedKey(pl, "holo");
        mirror = new NamespacedKey(pl, "bedrock_mirror");
    }
}
