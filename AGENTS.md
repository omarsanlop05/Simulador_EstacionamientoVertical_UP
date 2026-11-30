# Simulador Estacionamiento Vertical UP

## Build
- Java 25, no build tool: `rm -rf /tmp/simout && javac -d /tmp/simout $(fd -e java . src)`
- If running from Eclipse, refresh the project (F5) after adding files: a stale `bin/` produces
  "Unresolved compilation problems" errors at runtime.

## Run
- All params live in `simulador.conf` (`clave=valor`, `#` comments). Invalid values exit with one clean error line.
1. Master (supervisor, table + floor canvas): `java -cp /tmp/simout servidor.MainServidor simulador.conf`
2. One process per active floor (no windows): `java -cp /tmp/simout cliente.MainPiso simulador.conf`
   - Registration order = floor ID; floor 1 is the entrance and starts agents without waiting for the configured maximum. `pisos` limits IDs the master can assign.
- Master keys: Left/Right (Up/Down) switch floor, +/- speed 0.1, Tab toggles x4.
- Headless master (`-Djava.awt.headless=true`) prints per-floor summaries every 2s (useful for tests).

## Notes
- Agents only `dormir(ms)` (ms / factor); UI is a pure observer of state + buffer slots (`FotoPiso` -> `Escena` -> `VisorEdificio`).
- Vehicles migrate between floors via master `MIGRAR`/`RECIBIR`; floors publish snapshots with `SINCRONIZAR` (reply = speed factor).
- Lock order: AP/Cb before Q; Q before Mz (entering and leaving). Walkers hold an aforo slot (Xp + Ew).
