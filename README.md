# QuestNPC

NPC зі скінами, діалогами, торгівлею, квестами та лінійками квестів для Paper.
Усе налаштовується в грі Мізкоправом.

- Повна документація та історія оновлень: [DOCS.md](DOCS.md)
- Список команд, дій і умов діалогів, полів квестів та налаштувань: [COMMANDS.md](COMMANDS.md)
- Що нового: [CHANGELOG.md](CHANGELOG.md)

Збірка (потрібні JDK 25 і Maven): `mvn package`, готовий jar буде в `target/`.

## Аддони

- [QuestGlyphs](addons/QuestGlyphs/README.md): гліфи-Потоки для зброї й броні, заряджені аметисти, шкатулка,
  станції заряджання й заряджена зброя. Збірка: `mvn -f addons/QuestGlyphs/pom.xml package`.
