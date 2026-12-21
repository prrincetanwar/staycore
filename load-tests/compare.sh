#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
# Never point a benchmark at the regular database. Fail on an occupied local port.
export LIMITS=false
dir="load-tests/results-$(date +%s)"
mkdir "$dir"
docker info --format '{{.NCPU}} CPUs, {{.MemTotal}} bytes' > "$dir/host.txt"
for n in 1 3; do
  run="bench${n}-$(date +%s)-$$"
  dc=(docker compose -p "$run" --profile three --profile load)
  apps=(app1)
  export UPSTREAMS='server app1:8080;'
  if [ "$n" = 3 ]; then
    apps+=(app2 app3)
    export UPSTREAMS='server app1:8080; server app2:8080; server app3:8080;'
  fi
  cleanup(){ "${dc[@]}" down -v >/dev/null; }
  trap cleanup EXIT
  "${dc[@]}" up --build -d --wait "${apps[@]}" mailpit
  "${dc[@]}" up -d --build --no-deps --wait nginx
  "${dc[@]}" run --rm -T k6 run --quiet /scripts/stay.js > "$dir/$n.json" || echo 'Review thresholds or startup errors'
  cat "$dir/$n.json"
  "${dc[@]}" exec -T postgres psql -U hotel -d hotel -Atc "select count(*) from room_allocations a join room_allocations b on a.id<b.id and a.room_id=b.room_id and a.stay_range && b.stay_range where a.active and b.active" > "$dir/$n-overlaps.txt"
  cleanup
  trap - EXIT
done
python3 - "$dir" <<'PY'
import json,sys,pathlib
p=pathlib.Path(sys.argv[1])
with (p/'report.md').open('w') as out:
 print('# StayCore local comparison\n', (p/'host.txt').read_text(),file=out)
 print('|Instances|Requests/s|p95 ms|Unexpected %|Accepted holds|Conflicts|Active overlaps|\n|---|---|---|---|---|---|---|',file=out)
 for i in (1,3):
  d=json.loads((p/f'{i}.json').read_text())
  print('|%d|%.2f|%.2f|%.2f|%d|%d|%d|'%(i,d['requests_per_second'],d['p95_ms'],100*d['unexpected_rate'],d['accepted'],d['conflicts'],int((p/f'{i}-overlaps.txt').read_text())),file=out)
PY
