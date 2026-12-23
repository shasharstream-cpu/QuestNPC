# Правила проєкту (для Claude)

## Bedrock (Geyser + GeyserModelEngine)
- Після БУДЬ-якої зміни моделей мобів для Bedrock підіймай версію пакета GeyserModelEngine.
  Пакет має сталий uuid, і Bedrock-клієнт бере старий зі свого кешу, якщо версія та сама:
  нові моби стають невидимими, змінені виглядають по-старому.
  Конвертер робить це сам: `python3 tools/bedrock/bb2bedrock.py <input> <моделі.bbmodel...> --bump <ResourcePack розширення>`
  (тека розширення: `plugins/Geyser-Spigot/extensions/geysermodelengineextension/`).
- Розширення GeyserModelEngine НЕ перезаписує файли, що вже є в `ResourcePack/generated_pack`: без чистки Bedrock бачить старі моделі,
  а нові анімації випадають (номери анімацій з'їжджають: моби не анімовані або крихітні). `--bump` відсуває стару теку в `old-packs/`.
  Запускати при вимкненому сервері: пакет збирається під час запуску.
- Те саме з іншими Bedrock-пакетами (.mcpack у `Geyser-Spigot/packs`): змінив вміст - підніми версію в manifest.json.
- Ключі анімацій у .bbmodel уже в просторі Bedrock: конвертер їх не перевертає. Перевертаються лише повороти кісток і кубиків у спокої.
