# Vitrum — карта репозитория

Основной Android VPN-клиент, облегчённый клиент и нативный модуль. Карта охватывает основные точки входа ветки `main`.

## Где искать по задаче

| Задача | С чего начать |
|---|---|
| VPN и диагностика щита | [RayVpnService.kt](app/src/main/java/app/rayclient/RayVpnService.kt) → [Shield.kt](app/src/main/java/app/rayclient/Shield.kt) → [ShieldTest.kt](app/src/test/java/app/rayclient/ShieldTest.kt) |
| Отправка команд VPN | [VpnCommandDispatch.kt](app/src/main/java/app/rayclient/VpnCommandDispatch.kt) → [VpnCommandDispatchTest.kt](app/src/test/java/app/rayclient/VpnCommandDispatchTest.kt) |
| Выбор игрового сервера | [SmartGamingPolicy.kt](app/src/main/java/app/rayclient/SmartGamingPolicy.kt) → [SmartGamingPolicyTest.kt](app/src/test/java/app/rayclient/SmartGamingPolicyTest.kt) |
| Нативный процесс и Lite | [vitrum-process/](native/vitrum-process) → [LiteVpnService.java](lite/src/main/java/app/rayclient/lite/LiteVpnService.java) |
| Performance QA (startup/PSS) | [main-app-startup-smoke.sh](tools/main-app-startup-smoke.sh) → [startup-performance-qa.py](tools/startup-performance-qa.py) → [TESTING.md](docs/TESTING.md) |
| Performance QA (UI frames/CPU) | [capture-emulator-showcase.sh](tools/capture-emulator-showcase.sh) → [showcase-performance-qa.py](tools/showcase-performance-qa.py) |
| QA history / cumulative changes | [qa-history.py](tools/qa-history.py) → [TESTING.md](docs/TESTING.md) |
| Reliability QA (normal app lifecycle) | [main-app-reliability-qa.py](tools/main-app-reliability-qa.py) → [main-app-startup-smoke.sh](tools/main-app-startup-smoke.sh) |
| Bounded server diagnostic logs | [DiagnosticLogTail.kt](app/src/main/java/app/rayclient/DiagnosticLogTail.kt) → [DiagnosticLogTailTest.kt](app/src/test/java/app/rayclient/DiagnosticLogTailTest.kt) |
| Reliability QA (backup) | [BackupReliabilityDeviceTest.kt](app/src/androidTest/java/app/rayclient/BackupReliabilityDeviceTest.kt) → [backup-reliability-emulator.sh](tools/backup-reliability-emulator.sh) |
| Текущее состояние и релизы | [HANDOFF.md](docs/HANDOFF.md) → [RELEASING.md](docs/RELEASING.md) → [TESTING.md](docs/TESTING.md) |

## Дерево ключевых файлов

- [.github/workflows/](.github/workflows)
- [app/src/](app/src)
  - [main/java/app/rayclient/](app/src/main/java/app/rayclient)
    - [RayVpnService.kt](app/src/main/java/app/rayclient/RayVpnService.kt)
    - [Shield.kt](app/src/main/java/app/rayclient/Shield.kt)
    - [SmartGamingPolicy.kt](app/src/main/java/app/rayclient/SmartGamingPolicy.kt)
  - [test/java/app/rayclient/](app/src/test/java/app/rayclient)
    - [ShieldTest.kt](app/src/test/java/app/rayclient/ShieldTest.kt)
    - [SmartGamingPolicyTest.kt](app/src/test/java/app/rayclient/SmartGamingPolicyTest.kt)
- [CLAUDE.md](CLAUDE.md)
- [docs/](docs)
  - [HANDOFF.md](docs/HANDOFF.md)
  - [README.md](docs/README.md)
  - [RELEASING.md](docs/RELEASING.md)
  - [TESTING.md](docs/TESTING.md)
- [lite/src/main/java/app/rayclient/lite/LiteVpnService.java](lite/src/main/java/app/rayclient/lite/LiteVpnService.java)
- [native/vitrum-process/](native/vitrum-process)
- [README.md](README.md)

## Как продолжить работу

Чтобы посмотреть остальные отслеживаемые файлы выбранной части проекта, выполните из корня:

```sh
git ls-files -- app/src/main/java/app/rayclient
```

Структура сверена с коммитом `fc88acc70c5c`. При продолжении в другой ревизии проверьте, какие пути добавились, исчезли или переехали:

```sh
git diff --name-status --diff-filter=ADR -M fc88acc70c5c HEAD
```

При переносе указанного файла или появлении нового основного модуля обновите его маршрут в этой карте вместе с изменением.
