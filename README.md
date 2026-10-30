# Movic

Клиентский мод для Minecraft 1.21.11 на Fabric. В игре меню открывается клавишей `O`.

## Возможности

- ClickGUI с разделами Combat, Visuals, HUD и Cosmetics.
- ArrayList, Watermark и Target HUD с настройкой положения.
- TargetESP, AimAssist, TriggerBot и другие переключаемые функции.
- Косметика: крылья, плащи, головные уборы, питомцы, предметы на спину и эмоции. Предметы на игроке видны в режиме от третьего лица.

## Сборка

Нужна Java 21. В корне проекта выполните:

```powershell
.\gradlew.bat build --no-daemon
```

Готовый мод: `build/libs/Movic.jar`. Последняя собранная версия также лежит в корне репозитория как `Movic.jar`. Поместите его в папку `mods` экземпляра Minecraft 1.21.11 с Fabric.
