#!/bin/bash
# 운영 서버(EC2)에서 실행하는 배포 스크립트. GitHub Actions가 SSM으로 보내 root로 실행한다(.github/workflows/deploy.yml)
#   사용법: deploy.sh <이미지> [실행 번호]   예: deploy.sh ghcr.io/i-knew-it/backend@sha256:… 12345
#   이미지는 태그가 아니라 지문(digest)으로 받는다. 같은 커밋을 다시 빌드해 같은 태그로 올려도 확인한 바로 그 이미지로 되돌리기 위해서다
# 워크플로는 배포마다 /opt/iknewit/runs/<실행 번호>/에 이 스크립트와 Caddyfile을 따로 내려놓고 실행한다. 공용 파일을 바로 덮어쓰면
# 앞선 배포가 실행 중인 스크립트나 읽을 설정이 바뀐다(PR #95 2차 리뷰). 공용 Caddyfile은 잠금을 얻은 뒤에만 바꾼다
# 1) 다른 배포와 겹치지 않게 잠근다 2) 새 이미지를 받는다 3) Caddy(HTTPS)를 켜 두고 이 배포의 설정을 적용한다
# 4) 앱을 새 이미지로 바꾸고 /health가 200이 될 때까지 기다린다 5) 실패하면 이전 이미지로 되돌리고 실패로 끝낸다
# 서버 한 대라 교체하는 동안(기동 약 15초) 요청이 실패할 수 있다
set -euo pipefail

IMAGE="${1:?사용법: deploy.sh <이미지> [실행 번호]}"
RUN_NO="${2:-0}"                   # GitHub 실행 번호(늘어나기만 한다). 늦게 도착한 오래된 배포를 건너뛰는 데 쓴다
REPO="${IMAGE%%@*}"; REPO="${REPO%:*}" # 이미지 저장소 이름(정리 대상)
BASE=/opt/iknewit                 # .env.prod, secrets/, caddy/Caddyfile이 있는 곳
RUN_DIR="$(cd "$(dirname "$0")" && pwd)" # 이 배포의 전용 폴더(이 스크립트와 Caddyfile이 있다)
APP=iknewit
PROXY=iknewit-caddy
NET=iknewit
LAST_RUN="$BASE/last-run"          # 잠금을 얻어 시작한 마지막 실행 번호
LAST_GOOD="$BASE/last-good-image" # 마지막으로 정상 확인된 이미지. 컨테이너가 없어져도 되돌릴 대상을 알 수 있게 파일로 남긴다
HEALTH_URL=http://127.0.0.1:8080/health
HEALTH_WAIT_SECONDS=${HEALTH_WAIT_SECONDS:-180}
# 컨테이너 로그가 디스크를 채우지 않게 크기를 제한한다(기본값은 무제한)
LOG_OPTS=(--log-driver json-file --log-opt max-size=10m --log-opt max-file=5)

log() { echo "[deploy] $*"; }

# 컨테이너가 있는지. docker inspect의 종료 코드는 버전에 따라 없는 컨테이너에도 0일 수 있어 이름 목록으로 확인한다
exists() { [ -n "$(docker ps -aq --filter "name=^/$1\$")" ]; }
running() { exists "$1" && [ "$(docker inspect --format '{{.State.Running}}' "$1")" = "true" ]; }

if [ ! -f "$BASE/.env.prod" ]; then
	log "$BASE/.env.prod가 없습니다. 서버에 먼저 만들어야 합니다(.env.prod.example 참고)"
	exit 1
fi

# 배포 두 개가 같은 컨테이너를 동시에 바꾸지 않게 한다(GitHub 실행이 끊긴 뒤 다시 실행한 경우 등). 앞의 배포가 끝날 때까지 기다린다
exec 9>"$BASE/deploy.lock"
if ! flock -w 300 9; then
	log "다른 배포가 5분 넘게 진행 중이라 중단합니다"
	exit 1
fi
# 이 실행이 끝나면(성공·실패 모두) 완료 표시를 남긴다. 정리는 완료된 폴더만 지운다(잠금을 기다리는 배포의 폴더를 지우지 않게)
trap 'touch "$RUN_DIR/.done"' EXIT
# 더 나중에 시작된 배포가 이미 지나갔으면 이 배포는 오래된 것이다(앞선 GitHub 실행이 끊긴 뒤 늦게 도착한 명령 등). 덮어쓰지 않는다
if [ "$RUN_NO" != 0 ] && [ -s "$LAST_RUN" ] && [ "$RUN_NO" -lt "$(cat "$LAST_RUN")" ]; then
	log "더 최신 배포(실행 $(cat "$LAST_RUN"))가 이미 적용돼 이 배포(실행 $RUN_NO)는 건너뜁니다"
	exit 0
fi
[ "$RUN_NO" != 0 ] && echo "$RUN_NO" > "$LAST_RUN"

mkdir -p "$BASE/secrets" "$BASE/caddy"
# 완료된 실행 폴더는 최근 5개만 남긴다
if [ -d "$BASE/runs" ]; then
	# 조건이 거짓인 마지막 줄은 실패(1)로 끝나 pipefail 때문에 스크립트가 멈추므로 if로 쓴다
	for d in $(ls -1dt "$BASE"/runs/*/ 2>/dev/null); do
		if [ -f "$d/.done" ]; then echo "$d"; fi
	done | tail -n +6 | xargs -r rm -rf
fi
docker network inspect "$NET" >/dev/null 2>&1 || docker network create "$NET" >/dev/null

log "이미지 받기: $IMAGE"
docker pull --quiet "$IMAGE" >/dev/null
docker pull --quiet caddy:2.11 >/dev/null

# --- Caddy 설정 준비 ---
# 잠금 안에서만 공용 설정을 바꾼다. 바꾸기 전에 검사해서, 잘못된 설정이 공용 파일에 남아 다음 Caddy 재시작 때 HTTPS가 멈추는 일을 막는다
NEW_CADDYFILE=0
if [ -f "$RUN_DIR/Caddyfile" ] && ! cmp -s "$RUN_DIR/Caddyfile" "$BASE/caddy/Caddyfile"; then
	if ! out=$(docker run --rm -v "$RUN_DIR/Caddyfile:/check/Caddyfile:ro" caddy:2.11 \
		caddy validate --config /check/Caddyfile --adapter caddyfile 2>&1); then
		log "새 Caddy 설정이 잘못되어 배포를 멈춥니다(앱과 지금 설정은 그대로입니다):"
		echo "$out" | grep -v '"level":"info"' || true
		exit 1
	fi
	[ -f "$BASE/caddy/Caddyfile" ] && cp "$BASE/caddy/Caddyfile" "$BASE/caddy/Caddyfile.prev"
	cp "$RUN_DIR/Caddyfile" "$BASE/caddy/Caddyfile"
	NEW_CADDYFILE=1
fi

# --- HTTPS 프록시 ---
# 설정 파일 하나가 아니라 설정만 든 폴더를 마운트한다. 파일 하나를 마운트하면 호스트에서 파일을 바꿔도(새 파일로 교체)
# 컨테이너는 예전 파일을 계속 본다(PR #95 리뷰). /opt/iknewit 전체는 .env.prod가 있어 마운트하지 않는다
if ! exists "$PROXY"; then
	log "Caddy 만들기"
	docker run -d --name "$PROXY" --network "$NET" --restart unless-stopped "${LOG_OPTS[@]}" \
		-p 80:80 -p 443:443 \
		-v "$BASE/caddy:/etc/caddy:ro" -v caddy_data:/data -v caddy_config:/config \
		caddy:2.11 >/dev/null
elif ! running "$PROXY"; then
	log "멈춰 있던 Caddy 시작"
	docker start "$PROXY" >/dev/null
fi
# 바뀌었는지 기억하지 않고 매번 다시 읽힌다. 기억에 기대면 앞선 실패 뒤 재시도에서 바뀐 설정을 건너뛸 수 있다.
# 읽기에 실패하면(설정 오류 등) Caddy는 예전 설정으로 계속 돌기 때문에, 앱을 건드리기 전에 배포를 실패로 끝낸다
# Caddy를 막 만들었거나 켰다면 관리 API가 준비되기 전이라 거절될 수 있어 20초 동안 다시 시도한다(설정 오류도 20초 뒤에 알게 된다)
reload_caddy() {
	local out=""
	for _ in $(seq 1 10); do
		if out=$(docker exec "$PROXY" caddy reload --config /etc/caddy/Caddyfile 2>&1); then
			return 0
		fi
		sleep 2
	done
	printf '%s\n' "$out"
	return 1
}
if ! out=$(reload_caddy); then
	log "Caddy 설정을 적용하지 못했습니다(앱은 바꾸지 않았습니다):"
	echo "$out" | grep -v '"level":"info"' || true
	# 적용하지 못한 설정을 공용 파일에 남기지 않는다(다음 재시작 때 예전처럼 뜨도록)
	if [ "$NEW_CADDYFILE" = 1 ] && [ -f "$BASE/caddy/Caddyfile.prev" ]; then
		cp "$BASE/caddy/Caddyfile.prev" "$BASE/caddy/Caddyfile"
	fi
	exit 1
fi

# --- 앱 교체 ---
# 되돌릴 대상은 마지막으로 정상 확인된 이미지다. 지금 떠 있는 컨테이너는 앞선 배포가 확인 전에 끊긴 검증 안 된 이미지일 수 있다(PR #95 2차 리뷰).
# 기록이 없을 때(이 방식 이전에 띄운 서버)만 지금 컨테이너의 이미지를 쓴다
PREVIOUS=""
if [ -s "$LAST_GOOD" ]; then
	PREVIOUS=$(cat "$LAST_GOOD")
elif exists "$APP"; then
	PREVIOUS=$(docker inspect --format '{{.Config.Image}}' "$APP")
fi

start_app() {
	docker run -d --name "$APP" --network "$NET" --restart unless-stopped "${LOG_OPTS[@]}" \
		--env-file "$BASE/.env.prod" -v "$BASE/secrets:/secrets:ro" \
		-p 127.0.0.1:8080:8080 "$1" >/dev/null
}

stop_app() {
	if exists "$APP"; then
		# 처리 중인 요청을 마치도록 앱의 종료 대기(30초)보다 길게 기다린다
		docker stop -t 40 "$APP" >/dev/null || true
		docker rm -f "$APP" >/dev/null
	fi
}

healthy() {
	# 실제 경과 시간으로 마감을 잡고, 요청마다 시간 제한을 둔다(응답 없는 요청 하나가 마감을 넘기지 않게)
	local deadline=$(( $(date +%s) + HEALTH_WAIT_SECONDS ))
	while [ "$(date +%s)" -lt "$deadline" ]; do
		# 기동 중에 꺼졌으면(설정 누락 등) 더 기다리지 않는다. --restart 때문에 다시 켜져 실행 중으로 보일 수 있어 재시작 횟수도 본다
		if ! exists "$APP" || [ "$(docker inspect --format '{{.State.Running}} {{.RestartCount}}' "$APP")" != "true 0" ]; then
			return 1
		fi
		if curl -fs -o /dev/null --connect-timeout 3 --max-time 5 "$HEALTH_URL"; then
			return 0
		fi
		sleep 3
	done
	return 1
}

# 지금 것과 직전 것만 남기고 이 앱의 이미지를 지운다(직전 것은 다음 배포의 되돌리기용). Caddy 이미지는 건드리지 않는다
clean_images() {
	local keep=" $(docker image inspect --format '{{.Id}}' "$IMAGE" ${PREVIOUS:+"$PREVIOUS"} 2>/dev/null | tr '\n' ' ') "
	docker images --no-trunc --format '{{.ID}}' "$REPO" | sort -u | while read -r id; do
		case "$keep" in *" $id "*) ;; *) docker rmi -f "$id" >/dev/null 2>&1 || true ;; esac
	done
}

log "이전 이미지: ${PREVIOUS:-없음}"
stop_app
if start_app "$IMAGE" && healthy; then
	echo "$IMAGE" > "$LAST_GOOD"
	log "배포 성공: $IMAGE"
	clean_images
	exit 0
fi

log "새 이미지가 정상 응답하지 않았습니다. 마지막 로그:"
docker logs --tail 60 "$APP" 2>&1 || true
stop_app
if [ -n "$PREVIOUS" ]; then
	# 같은 버전을 다시 배포하다 일시적으로 실패했어도 앱이 꺼진 채 남지 않게 한 번 더 켠다(PR #95 2차 리뷰)
	if [ "$PREVIOUS" = "$IMAGE" ]; then
		log "같은 이미지로 다시 시작: $PREVIOUS"
	else
		log "이전 이미지로 되돌림: $PREVIOUS"
	fi
	if start_app "$PREVIOUS" && healthy; then
		log "되돌리기 성공"
	else
		log "되돌린 이미지도 정상 응답하지 않습니다. 직접 확인이 필요합니다"
	fi
fi
exit 1
