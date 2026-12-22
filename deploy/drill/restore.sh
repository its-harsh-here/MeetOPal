#!/usr/bin/env bash
# Rehearses a restore on this machine: real application, real point-in-time recovery, synthetic data.
# Usage: deploy/drill/restore.sh IMAGE   (an application image built from deploy/Dockerfile)
set -Eeuo pipefail
trap 'echo "the drill failed at line $LINENO: $BASH_COMMAND"' ERR
image=$1
pg=public.ecr.aws/docker/library/postgres:18-alpine
origin=https://example.test
work=$(mktemp -d)
clean() {
  docker rm -f drill-old drill-new drill-app >/dev/null 2>&1 || true
  docker volume rm drill-wal drill-backup >/dev/null 2>&1 || true
  docker network rm drill >/dev/null 2>&1 || true
  rm -rf "$work"
}
trap clean EXIT
clean
work=$(mktemp -d)
docker network create drill >/dev/null
sql() { docker exec -u postgres "$1" psql -U app -qAtc "$2"; }
start_app() {
  docker rm -f drill-app >/dev/null 2>&1 || true
  docker run -d --name drill-app --network drill -p 127.0.0.1:18080:8080 -p 127.0.0.1:18081:8081 \
    -e ALLOWED_ORIGINS=$origin -e "DATABASE_URL=jdbc:postgresql://$1:5432/app?user=app&password=app" "$image" >/dev/null
  for _ in $(seq 80); do curl -sf --noproxy '*' localhost:18081/actuator/health/readiness >/dev/null && return; sleep .5; done
  docker logs drill-app; exit 1
}
api() { # person method path [json]
  curl -sS --fail-with-body --noproxy '*' -H "Cookie: $(cat "$work/$1")" -H "Origin: $origin" -H 'Content-Type: application/json' \
    -X "$2" "http://localhost:18080$3" ${4:+-d "$4"}
}

docker run -d --name drill-old --network drill -v drill-wal:/wal -v drill-backup:/backup \
  -e POSTGRES_USER=app -e POSTGRES_PASSWORD=app $pg \
  -c archive_mode=on -c 'archive_command=cp %p /wal/%f' >/dev/null
docker exec drill-old chown postgres:postgres /wal /backup
wait_for() { for _ in $(seq 60); do eval "$1" && return; sleep .5; done; echo "gave up waiting: $1"; docker logs --tail 5 "$2"; exit 1; }
wait_for 'docker exec drill-old pg_isready -q -h 127.0.0.1 -U app' drill-old
start_app drill-old

# Two connected people, a message, a report, and rows that have already expired.
for person in ann bob; do
  curl -si --noproxy '*' -H "Origin: $origin" -H 'Content-Type: application/json' \
    -d '{"name":"Amber Bat","avatar":"bat"}' localhost:18080/api/session | sed -n 's/^Set-Cookie: \([^;]*\).*/\1/Ip' > "$work/$person"
  test -s "$work/$person"
done
connection=$(sql drill-old "
  with p as (select min(id::text)::uuid low, max(id::text)::uuid high from principal)
  insert into connection select gen_random_uuid(), low, high, 'Amber Bat','bat','Amber Bat','bat', now() from p returning id")
api ann POST "/api/connections/$connection/messages" \
  '{"clientMessageId":"00000000-0000-4000-8000-000000000001","text":"MARKER-MESSAGE"}' >/dev/null
api ann POST /api/reports "{\"requestId\":\"00000000-0000-4000-8000-000000000002\",\"target\":{\"kind\":\"CONNECTION\",\"id\":\"$connection\"},\"category\":\"SPAM\",\"note\":\"\",\"block\":false}"
sql drill-old "update report_evidence set expires_at = now() - interval '1 minute'" >/dev/null
echo "before:  messages $(sql drill-old 'select count(*) from connection_message'), expired evidence rows $(sql drill-old 'select count(*) from report_evidence')"

docker exec -u postgres drill-old pg_basebackup -U app -D /backup/data -X stream -c fast
sql drill-old "update connection set low_name = 'After Backup'" >/dev/null
sleep 1; target=$(sql drill-old 'select now()'); sleep 1
api ann POST /api/blocks "{\"target\":{\"kind\":\"CONNECTION\",\"id\":\"$connection\"}}"
sql drill-old 'select pg_switch_wal()' >/dev/null; sleep 2
echo "a block was made after the restore point: $(sql drill-old 'select count(*) from block') row"

began=$(date +%s)
docker stop drill-app >/dev/null
docker run --rm -i -u postgres -v drill-backup:/backup $pg sh -c "touch /backup/data/recovery.signal && cat >> /backup/data/postgresql.auto.conf" <<C
restore_command = 'cp /wal/%f %p'
recovery_target_time = '$target'
recovery_target_action = 'promote'
archive_mode = off
C
docker run -d --name drill-new --network drill -v drill-wal:/wal:ro -v drill-backup:/backup \
  -e PGDATA=/backup/data -e POSTGRES_PASSWORD=app $pg >/dev/null
wait_for '[ "$(sql drill-new "select pg_is_in_recovery()" 2>/dev/null)" = f ]' drill-new
echo "restored, before the application starts: expired evidence rows $(sql drill-new 'select count(*) from report_evidence'), messages $(sql drill-new 'select count(*) from connection_message')"
start_app drill-new
echo "restored and serving after $(($(date +%s) - began)) s"
echo "after:   messages $(sql drill-new 'select count(*) from connection_message'), evidence rows $(sql drill-new 'select count(*) from report_evidence')"
echo "a change after the backup but before the restore point: $(sql drill-new 'select low_name from connection')"
echo "ann is still recognised: $(api ann GET /api/session)"
echo "ann reads the conversation: $(api ann GET "/api/connections/$connection/messages" | grep -c MARKER || true) messages"
echo "the later block is lost, as documented: $(sql drill-new 'select count(*) from block') rows"
