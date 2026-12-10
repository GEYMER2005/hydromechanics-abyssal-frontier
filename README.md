# Hydromechanics — Abyssal Frontier

Сборка Minecraft Java про реки, подлодки и машины Create на базе The Modern Colony 3.0.1.

## Оригинальная сборка

- [The Modern Colony на CurseForge](https://www.curseforge.com/minecraft/modpacks/the-modern-colony) — страница авторов с описанием и всеми версиями оригинальной сборки.
- [Скачать оригинальную The Modern Colony 3.0.1](https://www.curseforge.com/minecraft/modpacks/the-modern-colony/files/9656920) — версия, на которой основана Hydromechanics.

| Компонент | Версия |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.264 |
| Java | 21 |
| Клиент | 1.1.1, 141 мод |
| Выделенный сервер | 1.1.1, 131 мод |

## Установка клиента

1. Установите **The Modern Colony 3.0.1** через CurseForge и найдите папку профиля с каталогами `mods`, `config`, `defaultconfigs` и `kubejs`.
2. Скачайте исходники этого проекта. В PowerShell перейдите в распакованную папку и выполните команду, подставив свои пути. Папка назначения должна быть новой.

   ```powershell
   .\Build-Pack.ps1 -BaseDirectory "C:\Games\The Modern Colony" -Destination "C:\Games\Hydromechanics" -Side client -Preset standard
   ```

3. В лаунчере создайте профиль Minecraft 1.21.1 с NeoForge 21.1.264 и укажите папку `Hydromechanics` как игровой каталог. Для подключения к серверу нужен клиент Hydromechanics той же версии.

Сценарий берёт моды из базового профиля, загружает доступные дополнения по закреплённым ссылкам и сверяет SHA-1 каждого файла. Если какой-либо файл не скачивается, положите оригинальный JAR в отдельную папку и повторите с `-CacheDirectory "C:\Games\ModCache"`. Список базовых файлов хранится в [манифесте CurseForge](upstream-manifest.json), точный состав дополнений и модов — в [клиентском](client.mods.json) и [серверном](server.mods.json) списках.

## Документация

- [Настройка выделенного сервера](docs/SERVER.md)
- [Графика для обычного и слабого ПК](docs/PERFORMANCE.md)
- [История решений и ветки](docs/HISTORY.md)
- [Изменения по версиям](CHANGELOG.md)

The Modern Colony и отдельные моды распространяются на условиях их авторов. Этот проект содержит манифесты, настройки и исправления. [Лицензия базовой сборки](https://www.curseforge.com/minecraft/modpacks/the-modern-colony/license)
