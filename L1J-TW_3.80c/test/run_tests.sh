#!/bin/bash
# 安全性迴歸測試。
# 會啟動一個暫時的 MariaDB(只監聽 127.0.0.1), 匯入 db/Taiwan 後執行測試, 結束時全部刪除,
# 不會使用 config/server.properties 內設定的資料庫。
#
# 需要: JDK 8 (JAVA_HOME)、mariadbd、mariadb-install-db、mysqldump、unzip
# 用法: test/run_tests.sh [測試類別 ...]
#   SRC_DIR=其他原始碼目錄  可用同一組測試檢查其他版本的 src
set -eu
ROOT=$(cd "$(dirname "$0")/.." && pwd)
SRC_DIR=${SRC_DIR:-$ROOT/src}
JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-8-openjdk-amd64}
PORT=${TEST_DB_PORT:-33199}
"$JAVA_HOME/bin/javac" -version 2>&1 | grep -q 'javac 1\.[78]' || { echo "需要 JDK 7 或 8, 請設定 JAVA_HOME"; exit 2; }

WORK=$(mktemp -d)
DB_PID=
cleanup() {
	if [ -n "$DB_PID" ]; then kill "$DB_PID" 2>/dev/null || true; wait "$DB_PID" 2>/dev/null || true; fi
	rm -rf "$WORK"
}
trap cleanup EXIT

# ---- 編譯
CP="$ROOT/lib/*:$ROOT/test/lib/*"
mkdir -p "$WORK/classes" "$WORK/run/maps" "$WORK/run/data" "$WORK/db"
if [ $# -eq 0 ]; then set -- $(cd "$ROOT/test/src/l1j/server/test" && ls *Test.java | sed 's/\.java//'); fi
SOURCES=("$ROOT/test/src/l1j/server/test/TestBase.java")
CLASSES=()
for t in "$@"; do SOURCES+=("$ROOT/test/src/l1j/server/test/$t.java"); CLASSES+=("l1j.server.test.$t"); done
"$JAVA_HOME/bin/javac" -nowarn -XDignore.symbol.file -encoding UTF-8 -cp "$CP" -d "$WORK/classes" \
	$(find "$SRC_DIR" -name '*.java') "${SOURCES[@]}" 2>"$WORK/javac.log" || { grep -A3 'error:' "$WORK/javac.log"; exit 1; }

# ---- 執行目錄(不使用 repo 內的 config, 避免誤連正式資料庫)
cp -r "$ROOT/config" "$WORK/run/"
cp -r "$ROOT/data/xml" "$WORK/run/data/"
sed -i 's/^CacheMapFiles.*/CacheMapFiles = false\r/' "$WORK/run/config/server.properties"
unzip -q "$ROOT/../L1J-TW_3.50c/maps/360_maps.zip" 4.txt 350.txt -d "$WORK/run/maps"

# ---- 暫時的資料庫
OWNER=()
if [ "$(id -u)" = 0 ]; then chmod 755 "$WORK"; chown mysql "$WORK/db"; OWNER=(--user=mysql); fi
mariadb-install-db "${OWNER[@]}" --datadir="$WORK/db" --auth-root-authentication-method=normal >/dev/null 2>&1
mariadbd --no-defaults "${OWNER[@]}" --datadir="$WORK/db" --socket="$WORK/db/s.sock" --port="$PORT" \
	--bind-address=127.0.0.1 --sql-mode= >"$WORK/db.log" 2>&1 &
DB_PID=$!
for i in $(seq 60); do mariadb-admin -S "$WORK/db/s.sock" ping >/dev/null 2>&1 && break; sleep 0.5; done
SQL=(mariadb --default-character-set=utf8 -uroot -S "$WORK/db/s.sock")
"${SQL[@]}" -e "CREATE DATABASE l1jtw_test DEFAULT CHARACTER SET utf8;
	CREATE USER l1jtest@'%' IDENTIFIED BY 'l1jtest'; GRANT ALL ON l1jtw_test.* TO l1jtest@'%';
	DROP USER IF EXISTS ''@'localhost'; DROP USER IF EXISTS ''@'$(hostname)'; FLUSH PRIVILEGES"
cat "$ROOT"/db/Taiwan/*.sql | "${SQL[@]}" l1jtw_test

# ---- 測試
cd "$WORK/run"
"$JAVA_HOME/bin/java" -Dfile.encoding=UTF-8 -Dtest.db.port="$PORT" -cp "$WORK/classes:$CP" org.junit.runner.JUnitCore "${CLASSES[@]}" 2>&1 \
	| grep -v '^Picked up\|^	at \(org.junit\|sun\.\|java\.\)'
exit "${PIPESTATUS[0]}"
