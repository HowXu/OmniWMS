set -eu

./gradlew :bootRun --console=plain & # 启动放到后台
app_pid=$!

(
    until curl -fsS -o /dev/null http://127.0.0.1:8080/actuator/health 2>/dev/null; 
    do
        sleep 1
    done
    # 神秘热重载
    exec ./gradlew :classes --continuous --watch-fs --console=plain --project-cache-dir /tmp/gradle-watch
    
) &
watch_pid=$!
# 同时关闭
trap 'kill "$app_pid" "$watch_pid" 2>/dev/null || true' EXIT
trap 'exit 0' TERM INT
wait -n "$app_pid" "$watch_pid"
