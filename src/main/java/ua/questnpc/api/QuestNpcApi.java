package ua.questnpc.api;

import java.util.List;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Публічне API QuestNPC для аддонів (з 0.22.0).
 *
 * <p>Отримати: {@code Bukkit.getServicesManager().load(QuestNpcApi.class)}.
 * Усі методи викликаються лише з основного потоку сервера.
 * Формати секцій такі самі, як у файлах плагіна (quests.yml, npclife.yml), тож усе,
 * що створює аддон, видно й редагується Мізкоправом як звичайно.</p>
 */
public interface QuestNpcApi {

    /** Версія API. Зростає, коли додаються методи. */
    int API_VERSION = 1;

    // ------------------------------------------------------------ NPC

    /**
     * Створює NPC і одразу ставить його у світ.
     *
     * @param name    ім'я над головою (&-коди, hex, MiniMessage)
     * @param skin    нік гравця для скіна, або порожньо
     * @param loc     місце й напрям погляду
     * @param mobType тип моба (напр. "COW"), або порожньо для NPC-людини
     * @return номер нового NPC
     */
    int createNpc(String name, String skin, Location loc, String mobType);

    /** Видаляє NPC разом із сутністю й налаштуваннями «Живого NPC». false, якщо такого немає. */
    boolean removeNpc(int npcId);

    /** Номери всіх NPC. */
    Set<Integer> npcIds();

    /** Номер NPC для сутності, або null, якщо це не NPC QuestNPC. */
    Integer npcIdOf(Entity entity);

    /** Збережене місце NPC, або null. */
    Location npcLocation(int npcId);

    /**
     * Замінює дерево діалогу NPC. Формат JSON такий самий, як поле {@code tree} у npcs.yml:
     * {@code {"text":"Привіт, {player}!","choices":[{"label":"Квест","action":"quest:id","cond":"new:id","node":{"text":"..."}}]}}.
     *
     * @return false, якщо NPC немає або JSON пошкоджений
     */
    boolean setDialog(int npcId, String treeJson);

    /** Налаштування «Живого NPC» з секції у форматі npclife.yml (look-at, work-item, schedule, route...). */
    boolean setLife(int npcId, ConfigurationSection section);

    // ------------------------------------------------------------ Квести

    /**
     * Додає або замінює квест. Секція у форматі одного квесту з quests.yml (name, stages, rewards...).
     *
     * @return false, якщо id некоректний або в етапах є помилки (деталі в консолі)
     */
    boolean putQuest(String questId, ConfigurationSection section);

    /** Видаляє квест (прогрес гравців лишається у progress.yml, але квест більше не видно). */
    boolean removeQuest(String questId);

    boolean hasQuest(String questId);

    Set<String> questIds();

    /** Додає або замінює лінійку квестів: секція з name, description, quests, rewards.xp, rewards.commands. */
    boolean putLine(String lineId, ConfigurationSection section);

    boolean removeLine(String lineId);

    /** Стан квесту гравця: "ACTIVE", "READY" (чекає здачі), "DONE", або null, якщо не брав. */
    String questStatus(Player player, String questId);

    // ------------------------------------------------------------ Місця

    /**
     * Дошка оголошень на блоці.
     *
     * @param pick   0 = показувати всі квести, N = лише N випадкових
     * @param rotate "none", "day" або "week"
     * @return id дошки
     */
    String createBoard(String name, Location block, List<String> questIds, int pick, String rotate);

    boolean setBoardQuests(String boardId, List<String> questIds);

    boolean removeBoard(String boardId);

    /** Зона-коло з написами при вході й виході. Повертає її id. */
    String createZone(String name, Location center, double radius, String enterTitle, String enterSubtitle, String leaveText);

    boolean removeZone(String zoneId);

    // ------------------------------------------------------------ Репутація

    void addReputation(Player player, String faction, int delta);
}
