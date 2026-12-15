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

Требуются Git, Docker Engine, Docker Compose v2 и `curl`.

Выполните на VPS.

```sh
git clone https://github.com/maksik1935/urfu-intake.git
cd urfu-intake
sh scripts/demo.sh
```

При первом запуске скрипт создаст `.env` с двумя случайными паролями. Затем он соберёт и запустит контейнеры, проверит готовность приложения через порт 80 и выведет данные для входа.

```text
Demo is ready
Open: http://<SERVER_IP>/
Email: admin@test.local
Password: <generated password>
```

`.env` не добавляется в Git и создаётся с правами `0600`. При повторном запуске существующие пароли сохраняются.

Откройте в браузере `http://<SERVER_IP>/`, подставив публичный IP-адрес VPS.

Если используется UFW, разрешите входящие подключения на TCP/80.

```sh
sudo ufw allow 80/tcp
```

HTTP передаёт пароль и cookie сессии без шифрования, поэтому используйте только синтетические данные и пароль, сгенерированный специально для демо. Для продакшена используйте TLS.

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

## Управление

Проверьте, что `app` публикует `0.0.0.0:80->8080/tcp`, а `db` имеет статус `healthy`.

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

При первом запуске скрипт записывает эти параметры в `.env`.

```text
POSTGRES_DB=smi_intake
POSTGRES_USER=smi
POSTGRES_PASSWORD=...

DEV_ADMIN_PASSWORD=...
```

Retention policy задаётся в `src/main/resources/application.yml`.

По умолчанию:

```text
draft:     7 days
submitted: 30 days
```

Загруженные файлы и PostgreSQL хранятся в Docker named volumes.
