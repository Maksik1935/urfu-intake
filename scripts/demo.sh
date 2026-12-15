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
DB_PASSWORD=$db_password
DEV_ADMIN_PASSWORD=$admin_password
APP_BIND_ADDRESS=127.0.0.1
APP_PORT=8080
SESSION_COOKIE_SECURE=false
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
unset DB_PASSWORD DEV_ADMIN_PASSWORD
compose() {
    docker compose --env-file .env "$@"
}
compose up --build --wait --wait-timeout 120
address=$(compose port app 8080)
admin_password=$(compose exec -T app printenv DEV_ADMIN_PASSWORD)
printf '\nДемо: http://%s/\nEmail: admin@test.local\nПароль: %s\n' "$address" "$admin_password"
