#!/bin/sh
set -eu

cd "$(dirname "$0")/.."
docker compose version >/dev/null
umask 077

random_password() {
    od -An -v -N24 -tx1 /dev/urandom | tr -d '[:space:]'
}

if [ ! -e .env ] && [ ! -L .env ]; then
    db_password=$(random_password)
    admin_password=$(random_password)
    if [ "${#db_password}" -ne 48 ] || [ "${#admin_password}" -ne 48 ]; then
        printf '%s\n' 'Не удалось сгенерировать пароли.' >&2
        exit 1
    fi

    temp_env=$(mktemp ./.env.XXXXXX)
    trap 'rm -f "$temp_env"' EXIT
    cat > "$temp_env" <<ENV
POSTGRES_DB=smi_intake
POSTGRES_USER=smi
POSTGRES_PASSWORD=$db_password

DEV_ADMIN_PASSWORD=$admin_password
ENV
    # Публикуем готовый файл без перезаписи, даже если скрипт запустили дважды.
    if ! ln "$temp_env" .env 2>/dev/null && [ ! -f .env ]; then
        printf '%s\n' 'Не удалось создать .env.' >&2
        exit 1
    fi
    rm -f "$temp_env"
    trap - EXIT
fi

if [ -L .env ] || [ ! -f .env ]; then
    printf '%s\n' '.env должен быть обычным файлом.' >&2
    exit 1
fi
chmod 600 .env

# Compose берёт значения из окружения раньше .env.
unset POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD DB_PASSWORD DEV_ADMIN_PASSWORD
compose() {
    docker compose --env-file .env "$@"
}
printf '%s\n' 'Building and waiting for application...'
compose up --build --wait --wait-timeout 120
curl -fsS --noproxy '*' --max-time 5 http://127.0.0.1/ready >/dev/null
admin_password=$(compose exec -T app printenv DEV_ADMIN_PASSWORD)
printf '\nDemo is ready\nOpen: http://<SERVER_IP>/\nEmail: admin@test.local\nPassword: %s\n\n' "$admin_password"
