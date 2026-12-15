# Secure Intake

Демонстрационное приложение для безопасного приёма заявок.

Приложение поддерживает:

- одноразовые ссылки для клиентов;
- роли `CLIENT`, `REVIEWER` и `ADMIN`;
- черновики и неизменяемые отправленные заявки;
- загрузку PDF, JPEG и PNG;
- проверку доступа к отдельным заявкам и вложениям;
- журнал security-sensitive действий;
- автоматическое удаление данных по retention policy.

Backend и web-интерфейс запускаются одним Spring Boot приложением. PostgreSQL запускается отдельным контейнером.

## Запуск

Требуются Git, Docker Engine и Docker Compose v2.

На сервере:

```sh
git clone https://github.com/maksik1935/urfu-intake.git
cd urfu-intake
sh scripts/demo.sh
```

При первом запуске скрипт:

1. создаст локальный `.env`;
2. сгенерирует случайный пароль PostgreSQL;
3. сгенерирует пароль demo-администратора;
4. соберёт и запустит контейнеры;
5. дождётся готовности приложения;
6. выведет данные для входа.

Пример результата:

```text
Demo: http://127.0.0.1:8080/
Email: admin@test.local
Password: <generated password>
```

`.env` не добавляется в Git и создаётся с правами `0600`. При повторном запуске существующие пароли сохраняются.

## Доступ к демо на VPS

По умолчанию приложение слушает только `127.0.0.1:8080`.

На локальной машине откройте SSH tunnel:

```sh
ssh -N -L 8080:127.0.0.1:8080 user@your-vps
```

После этого откройте:

```text
http://127.0.0.1:8080
```

Если приложение публикуется через HTTPS reverse proxy, задайте в `.env`:

```text
SESSION_COOKIE_SECURE=true
```

## Демонстрационный сценарий

Войдите как `admin@test.local`, используя пароль, который вывел `scripts/demo.sh`.

Далее:

1. создайте пользователя с ролью `REVIEWER`;
2. создайте пользователя с ролью `CLIENT`;
3. создайте заявку и назначьте reviewer;
4. выпустите одноразовую ссылку;
5. откройте ссылку в отдельном приватном окне браузера;
6. заполните заявку, при необходимости добавьте вложения и отправьте её;
7. войдите как reviewer и откройте назначенную заявку;
8. измените статус review и добавьте комментарий;
9. вернитесь под администратором и откройте audit log.

Для демонстрации следует использовать только синтетические данные.

## Управление

Состояние контейнеров:

```sh
docker compose ps
```

Логи приложения:

```sh
docker compose logs -f app
```

Перезапуск:

```sh
docker compose restart
```

Остановка:

```sh
docker compose down
```

Запуск после остановки:

```sh
sh scripts/demo.sh
```

Обновление после `git pull`:

```sh
git pull
sh scripts/demo.sh
```

## Полный сброс

Следующая команда удаляет базу данных и загруженные вложения:

```sh
docker compose down -v
rm -f .env
```

Следующий запуск:

```sh
sh scripts/demo.sh
```

создаст чистое окружение и новые пароли.

## Тесты

Unit/API tests:

```sh
mvn test
```

PostgreSQL integration tests запускаются при наличии отдельной тестовой БД:

```sh
INTAKE_TEST_DB_URL=jdbc:postgresql://localhost:5432/intake_test \
INTAKE_TEST_DB_USER=intake_test \
INTAKE_TEST_DB_PASSWORD=<password> \
mvn test
```

Интеграционный набор создаёт временную PostgreSQL schema, применяет `schema.sql` и удаляет schema после выполнения.

Подробное соответствие security-сценариев тестам находится в [`src/test/README.md`](src/test/README.md).

## Конфигурация

Основные параметры deployment находятся в `.env`:

```text
DB_PASSWORD=...
DEV_ADMIN_PASSWORD=...
APP_BIND_ADDRESS=127.0.0.1
APP_PORT=8080
SESSION_COOKIE_SECURE=false
```

Retention policy задаётся в `src/main/resources/application.yml`.

По умолчанию:

```text
draft:     7 days
submitted: 30 days
```

Загруженные файлы и PostgreSQL хранятся в Docker named volumes.