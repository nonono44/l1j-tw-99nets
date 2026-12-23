# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository layout

This is the L1J-TW (Taiwan) Lineage 1 game server emulator (Java, MySQL), kept as two sibling snapshots of the same project:

- `L1J-TW_3.80c/` — the current/active version (client protocol 3.80c). Work here by default.
- `L1J-TW_3.50c/` — the older 3.50c version. It is the only one that ships `maps/` (map zips such as `351_maps.zip`) and `data/language`. Per the commit history, the 3.80c server is meant to use the 3.50c maps; use `360_maps.zip`.

The two trees are separate, not shared: a change to one does not apply to the other. They differ mostly in the packet layer (e.g. 3.80c adds `C_PledgeRecommendation`, `C_EmblemUpload`, and the clan-recommend/clan-warehouse SQL tables). Everything below is relative to a version directory (e.g. `L1J-TW_3.80c/`).

There is no linter or CI. `L1J-TW_3.80c/test/` holds the security regression tests (see below); 3.50c has none.

## Build and run

Build uses Ant (`build.xml`; an Ant distribution is also vendored under `build/ant/`). Source/target is Java 1.7, UTF-8 source encoding, CRLF line endings. Use JDK 8 (or 7): `sun.misc.BASE64*` and `javax.xml.bind` are gone from newer JDKs.

```bash
ant            # default "all": builds l1jloader.jar and l1jserver.jar
ant mini       # same, but compiled without debug info
```

- `src/` → `l1jserver.jar` (main class `l1j.server.Server`; manifest Class-Path points at `lib/*.jar`).
- `src_loader/` → `l1jloader.jar` (main class `l1j.loader.StartLoader`). The loader is a tiny launcher that reads JVM flags (lines starting with `-`) from `config/java.properties` and spawns/restarts `l1jserver.jar`.
- Run via `ServerStart.sh`/`.bat` (runs the server jar directly) or `Loader.sh`/`.bat` (runs the loader). Run from the version directory; paths such as `./config/`, `./data/`, `./maps/` are relative to the working directory.
- `jar_server` copies `config/c3p0-config.xml` into the jar root (connection pool config), so edit it before building or it will not take effect.

## Tests (3.80c)

```bash
test/run_tests.sh              # everything
test/run_tests.sh ShopTest     # one class
SRC_DIR=/other/src test/run_tests.sh ShopTest   # same tests against another source tree
```

Needs JDK 8 (`JAVA_HOME`), MariaDB server/client binaries and `unzip`. The script starts a throwaway MariaDB on `127.0.0.1` (`TEST_DB_PORT`, default 33199; use different ports to run in parallel), imports `db/Taiwan`, and runs JUnit from a temp directory, so it never touches the database in `config/server.properties`. Tests feed raw packets to the real `C_*` classes via `TestBase`; when fixing a packet handler, add both the exploit case and the legitimate flow. `ServerToolsTest` uses APIs that only exist after the security fixes.

## Database

MySQL via c3p0 pool (`L1DatabaseFactory`). Connection settings (`Driver`, `URL`, `Login`, `Password`) are in `config/server.properties`. Schema/data are plain SQL in `db/Taiwan/*.sql` (one file per table; this is the Taiwan data set that is actually used) and `db/Japan/` (original Japanese set). The 3.80c set is complete (75 tables), but `db/Taiwan/npc.sql` creates `npc380_131029` while the code reads `npc`: rename the table after importing or the server starts with no NPC data. `etc/batch/makedb.bat` is broken (it points at files that live in `db/Japan/`). `db/Pack_DB.bat` concatenates `Taiwan/*.sql` into one `l1jdb_Taiwan.sql`. Many game rules (npc, items, drops, spawns, shops, skills) are DB-driven rather than hard-coded, so gameplay fixes are often SQL edits (recent history is largely `npc.sql`/`droplist.sql` fixes). Keep SQL column order consistent with the table definition when editing; past commits fixed misaligned columns.

## Architecture (`src/l1j/server/`)

- `Server.java` → `GameServer` (`server/GameServer.java`) is the bootstrap: it loads `Config` (all `config/*.properties`), initializes the DB, then loads every data table and starts the time controllers and the network listener. `telnet/` is the admin telnet server (loopback only unless `TelnetPassword` is set); `console/` handles stdin commands.
- **Networking/protocol** (the part that changes between client versions): `ClientThread` handles each connection; `PacketHandler` dispatches incoming packets by opcode (`Opcodes.java`) to classes in `server/clientpackets/` (`C_*`, client→server). Outgoing packets are built in `server/serverpackets/` (`S_*`). Supporting a new client version means updating `Opcodes` and the C_/S_ classes.
- **World model** (`server/model/`): `L1World` is the global registry of all `L1Object`s; `L1Character` is the base for players (`Instance/L1PcInstance`), NPCs, monsters, pets, summons, etc. under `model/Instance/`. Combat is in `L1Attack`/`L1Magic`; skills in `model/skill/`; maps in `model/map/` (`CachedMapReader`, `TextMapReader`, `V2MapReader` — controlled by `CacheMapFiles`/`LoadV2MapFiles` in `server.properties`, reading from `./maps/`).
- **Data layer** (`server/datatables/`): singleton `*Table` classes load DB tables into memory at startup (e.g. `MapsTable`, NPC/item/skill tables). `server/templates/` holds the immutable template objects (`L1Npc`, `L1Item`, …) these produce; `storage/` is the persistence abstraction for characters/accounts.
- **Timers/loops**: `*TimeController` classes (War, Light, Auction, HouseTax, Fishing, UB, …) and `taskmanager/` run recurring game logic on `GeneralThreadPool`.
- **GM commands**: `command/executor/L1*` classes implement individual commands (`L1CommandExecutor`); which commands exist and their access levels come from the DB table `commands` (`command/L1Commands.java`); `data/xml/GmCommands/GMCommands.xml` only holds item sets and rooms. Player access level is the `characters.AccessLevel` column (200 enables GM commands; see `etc/text/DB設定方法.txt`).
- **XML-driven content** in `data/xml/`: boss spawn cycles (`Cycle/BossCycle.xml`), treasure boxes, NPC dialog/crafting/teleporter actions (`NpcActions/`).
- **Config** (`config/*.properties`, parsed in `l1j/server/Config.java`): `server.properties` (network, DB, maps), `rates.properties` (exp/drop/weight rates), `altsettings.properties` (gameplay toggles such as NonPvP), `charsettings`, `fights`, etc. A new setting needs both a property and a field/parse in `Config.java`.
- **I18N**: user-visible server strings are compiled `ListResourceBundle` classes in `server/utils/Internationalization/`, loaded by `L1Message`. The `data/language` files in 3.50c are not read by 3.80c.

## Packet handling rules

Every value read from a packet is attacker-controlled; the client UI limits nothing. Handlers must check ownership/rank, NPC distance, `count > 0`, list index bounds, and compute totals in `long` against `L1Inventory.MAX_AMOUNT`. Packets of one player run on several threads (reader thread for drop/delete/restart, `HcPacket` for the rest), so item moves must go through `L1Inventory.tradeItem`/`removeItem`/`consumeItem` and check their result. `PacketHandler` drops everything except login packets until an account is set.

## Conventions

- Comments and docs in this codebase are mixed Japanese (upstream L1J) and Traditional Chinese (L1J-TW); commit messages are Traditional Chinese. Source files must stay UTF-8 (the build sets `encoding="UTF-8"`).
- Upstream license headers (GPL v2; see `license*.txt`) are present on source files and should be kept.
- `docs/` and `etc/text/` contain reference material (GM command lists, DB setup notes, NPC/item ID rules in `docs/npc_etcitem_idRules.txt`) — check these before inventing ID ranges for new NPCs/items.
