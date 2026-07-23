# ZevyxManagement

Minecraft plugin pro Paper/Purpur 1.21.11, který spouští KeyAll v pevném intervalu.

Výchozí nastavení:

- KeyAll časy: `00:00`, `03:00`, `06:00`, `09:00`, `12:00`, `15:00`, `18:00`, `21:00`
- PlaceholderAPI placeholder: `%zevyxmanagement_keyall%`
- Výchozí formát placeholderu: `03:00:00`

## Příkazy

- `/keyall next` zobrazí čas do dalšího KeyAllu
- `/keyall now` spustí KeyAll hned
- `/keyall reload` znovu načte konfiguraci

## Permission

- `zevyxmanagement.keyall.admin`

## Build

```bash
mvn clean package
```

Hotový `.jar` bude v:

```text
target/ZevyxManagement-1.0.0.jar
```
