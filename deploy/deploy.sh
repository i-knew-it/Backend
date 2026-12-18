#!/bin/bash
# 운영 서버(EC2)에서 실행하는 배포 스크립트. GitHub Actions가 SSM으로 보내 root로 실행한다(.github/workflows/deploy.yml)
#   사용법: deploy.sh <이미지>   예: deploy.sh ghcr.io/i-knew-it/backend:<커밋 SHA>
# 1) 새 이미지를 받는다 2) Caddy(HTTPS)가 없으면 띄우고 설정이 바뀌었으면 다시 읽힌다
# 3) 앱을 새 이미지로 바꾸고 /health가 200이 될 때까지 기다린다 4) 실패하면 이전 이미지로 되돌리고 실패로 끝낸다
# 서버 한 대라 교체하는 동안(기동 약 15초) 요청이 실패할 수 있다
set -euo pipefail

IMAGE="${1:?사용법: deploy.sh <이미지>}"
BASE=/opt/iknewit                 # .env.prod, secrets/, Caddyfile이 있는 곳
APP=iknewit
PROXY=iknewit-caddy
NET=iknewit
HEALTH_URL=http://127.0.0.1:8080/health
HEALTH_WAIT_SECONDS=180
# 컨테이너 로그가 디스크를 채우지 않게 크기를 제한한다(기본값은 무제한)
LOG_OPTS=(--log-driver json-file --log-opt max-size=10m --log-opt max-file=5)

log() { echo "[deploy] $*"; }

# 컨테이너가 있는지. docker inspect의 종료 코드는 버전에 따라 없는 컨테이너에도 0일 수 있어 이름 목록으로 확인한다
exists() { [ -n "$(docker ps -aq --filter "name=^/$1\$")" ]; }

if [ ! -f "$BASE/.env.prod" ]; then
	log "$BASE/.env.prod가 없습니다. 서버에 먼저 만들어야 합니다(.env.prod.example 참고)"
	exit 1
fi
mkdir -p "$BASE/secrets"
docker network inspect "$NET" >/dev/null 2>&1 || docker network create "$NET" >/dev/null

log "이미지 받기: $IMAGE"
docker pull --quiet "$IMAGE" >/dev/null

# --- HTTPS 프록시 ---
if ! exists "$PROXY"; then
	log "Caddy 시작"
	docker run -d --name "$PROXY" --network "$NET" --restart unless-stopped "${LOG_OPTS[@]}" \
		-p 80:80 -p 443:443 \
		-v "$BASE/Caddyfile:/etc/caddy/Caddyfile:ro" -v caddy_data:/data -v caddy_config:/config \
		caddy:2.11 >/dev/null
elif [ "${CADDYFILE_CHANGED:-0}" = 1 ]; then
	log "Caddy 설정 다시 읽기"
	docker exec "$PROXY" caddy reload --config /etc/caddy/Caddyfile
fi

# --- 앱 교체 ---
PREVIOUS=""
if exists "$APP"; then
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
		docker rm "$APP" >/dev/null
	fi
}

healthy() {
	local waited=0
	while [ "$waited" -lt "$HEALTH_WAIT_SECONDS" ]; do
		# 기동 중에 꺼졌으면(설정 누락 등) 더 기다리지 않는다. --restart 때문에 다시 켜져 실행 중으로 보일 수 있어 재시작 횟수도 본다
		if ! exists "$APP" || [ "$(docker inspect --format '{{.State.Running}} {{.RestartCount}}' "$APP")" != "true 0" ]; then
			return 1
		fi
		if curl -fs -o /dev/null "$HEALTH_URL"; then
			return 0
		fi
		sleep 3
		waited=$((waited + 3))
	done
	return 1
}

log "이전 이미지: ${PREVIOUS:-없음}"
stop_app
start_app "$IMAGE"
if healthy; then
	log "배포 성공: $IMAGE"
	# 지금과 직전 것만 남기고 쓰지 않는 이미지를 지워 디스크를 아낀다(직전 것은 다음 배포의 되돌리기용)
	docker image prune -af --filter "until=72h" >/dev/null || true
	exit 0
fi

log "새 이미지가 정상 응답하지 않았습니다. 마지막 로그:"
docker logs --tail 60 "$APP" 2>&1 || true
stop_app
if [ -n "$PREVIOUS" ] && [ "$PREVIOUS" != "$IMAGE" ]; then
	log "이전 이미지로 되돌림: $PREVIOUS"
	start_app "$PREVIOUS"
	if healthy; then
		log "되돌리기 성공"
	else
		log "되돌린 이미지도 정상 응답하지 않습니다. 직접 확인이 필요합니다"
	fi
fi
exit 1
