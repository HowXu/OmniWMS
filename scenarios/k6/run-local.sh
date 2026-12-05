#!/usr/bin/env bash
# 从当前代码打 bootJar，用本机已有的库存 JDK 镜像启动；临时容器不发布任何宿主端口。
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
(cd "$root/omniwms" && ./gradlew :bootJar --console=plain >&2)
jar=$(find "$root/omniwms/build/libs" -name '*.jar' ! -name '*-plain.jar' -print -quit)
prefix="wms-bench-$$"; db="$prefix-db"; cache="$prefix-cache"; app="$prefix-app"
docker network create --internal "$prefix" >/dev/null
cleanup() { docker rm -fv "$app" "$cache" "$db" >/dev/null 2>&1 || :; docker network rm "$prefix" >/dev/null || :; }
trap cleanup EXIT
run() { docker run -d --network "$prefix" "$@" >/dev/null; }
run --name "$db" --network-alias db -e MYSQL_ROOT_PASSWORD=bench -e MYSQL_DATABASE=inventory_bench -e MYSQL_USER=bench -e MYSQL_PASSWORD=bench mysql:8.4
run --name "$cache" --network-alias cache redis:7.4-alpine
sql() { docker exec -i -e MYSQL_PWD=bench "$db" mysql --protocol=TCP -uroot -N -B inventory_bench "$@"; }
for i in {1..90}; do sql -e 'SELECT 1' >/dev/null 2>&1 && break; sleep 1; done
updates() { sql -e "SELECT COALESCE(SUM(COUNT_STAR),0) FROM performance_schema.events_statements_summary_by_digest WHERE SCHEMA_NAME='inventory_bench' AND UPPER(REPLACE(DIGEST_TEXT,CHAR(96),'')) LIKE 'UPDATE STOCK_BALANCE SET RESERVED = RESERVED +%';"; }
reset() { sql < "$root/scenarios/reset-demo.sql"; docker exec "$cache" redis-cli FLUSHDB >/dev/null; }
burst() { docker run --rm --network "$prefix" -v "$root/scenarios/k6/reserve.js:/reserve.js:ro" -e BASE_URL=http://app:8080 grafana/k6:1.0.0 run --quiet /reserve.js; }
for enabled in false true true false false true; do
  run --name "$app" --network-alias app -v "$jar:/bench.jar:ro" \
    -e ADMISSION_ENABLED="$enabled" -e SPRING_DATA_REDIS_HOST=cache \
    -e SPRING_DATASOURCE_URL='jdbc:mysql://db:3306/inventory_bench?allowPublicKeyRetrieval=true&useSSL=false' \
    -e SPRING_DATASOURCE_USERNAME=bench -e SPRING_DATASOURCE_PASSWORD=bench \
    "${INVENTORY_JDK_IMAGE:-ominiwms-inventory}" java -Xmx384m -jar /bench.jar
  for i in {1..60}; do docker exec "$app" curl -fsS localhost:8080/actuator/health >/dev/null 2>&1 && break; sleep 1; done
  docker exec "$app" curl -fsS localhost:8080/actuator/health >/dev/null || { docker logs --tail 30 "$app" >&2; exit 1; }
  reset; burst >/dev/null  # 同模式预热，再重置库存和 Redis
  reset; before=$(updates); result=$(burst); after=$(updates); n=$((after-before))
  # 验证计数口径：关闭 Redis 时 100 笔都必须实际尝试预占 UPDATE。
  [[ $enabled == true || $n == 100 ]]; [[ $n -ge 10 && $n -le 100 ]]
  state=$(sql -e "SELECT (SELECT on_hand FROM stock_balance WHERE warehouse_id=1),(SELECT reserved FROM stock_balance WHERE warehouse_id=1),(SELECT on_hand-reserved FROM stock_balance WHERE warehouse_id=2),(SELECT COUNT(*) FROM reservation),(SELECT COUNT(*) FROM stock_movement WHERE source_type='RESERVATION' AND delta_reserved=1 AND delta_on_hand=0);")
  [[ "$state" == $'10\t10\t5\t100\t10' ]]
  printf 'admission=%s updates=%s %s\n' "$enabled" "$n" "$result"
  docker rm -f "$app" >/dev/null
done
