CREATE TABLE IF NOT EXISTS user_account (
    id uuid PRIMARY KEY,
    email varchar(254) NOT NULL,
    display_name varchar(255) NOT NULL,
    password_hash varchar(255),
    role varchar(32) NOT NULL,
    status varchar(32) NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS user_account_email_idx ON user_account (lower(email));

CREATE TABLE IF NOT EXISTS intake_request (
    id uuid PRIMARY KEY,
    client_id uuid NOT NULL REFERENCES user_account(id),
    reviewer_id uuid NOT NULL REFERENCES user_account(id),
    subject varchar(120),
    summary varchar(500),
    details varchar(5000),
    submission_status varchar(32) NOT NULL,
    review_status varchar(32) NOT NULL,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    submitted_at timestamptz
);

CREATE TABLE IF NOT EXISTS access_grant (
    id uuid PRIMARY KEY,
    request_id uuid NOT NULL REFERENCES intake_request(id),
    token_hash varchar(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS attachment (
    id uuid PRIMARY KEY,
    request_id uuid NOT NULL REFERENCES intake_request(id),
    original_filename varchar(255) NOT NULL,
    storage_key varchar(255) NOT NULL UNIQUE,
    file_type varchar(32) NOT NULL,
    size_bytes bigint NOT NULL,
    sha256 varchar(64) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS review_comment (
    id uuid PRIMARY KEY,
    request_id uuid NOT NULL REFERENCES intake_request(id),
    author_id uuid NOT NULL REFERENCES user_account(id),
    body varchar(2000) NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE IF NOT EXISTS audit_event (
    id uuid PRIMARY KEY,
    occurred_at timestamptz NOT NULL,
    actor_user_id uuid,
    actor_role varchar(32),
    event_type varchar(64) NOT NULL,
    target_type varchar(32) NOT NULL,
    target_id uuid,
    details varchar(255)
);

CREATE TABLE IF NOT EXISTS attachment_deletion (
    storage_key varchar(255) PRIMARY KEY,
    queued_at timestamptz NOT NULL DEFAULT current_timestamp
);

-- Добавляем CHECK отдельно от CREATE TABLE, чтобы усилить и существующую схему.
DO '
DECLARE
    rule record;
BEGIN
    FOR rule IN
        SELECT * FROM (VALUES
            (''user_account'', ''user_account_role_check'',
                $$role IN (''CLIENT'', ''REVIEWER'', ''ADMIN'')$$),
            (''user_account'', ''user_account_status_check'',
                $$status IN (''ACTIVE'', ''DISABLED'')$$),
            (''user_account'', ''user_account_password_check'',
                $$(role = ''CLIENT'') = (password_hash IS NULL)$$),
            (''intake_request'', ''intake_request_submission_status_check'',
                $$submission_status IN (''DRAFT'', ''SUBMITTED'')$$),
            (''intake_request'', ''intake_request_review_status_check'',
                $$review_status IN (''NOT_STARTED'', ''IN_REVIEW'', ''COMPLETED'')$$),
            (''intake_request'', ''intake_request_submitted_at_check'',
                $$(submission_status = ''SUBMITTED'') = (submitted_at IS NOT NULL)$$),
            (''intake_request'', ''intake_request_draft_review_check'',
                $$submission_status <> ''DRAFT'' OR review_status = ''NOT_STARTED''$$),
            (''access_grant'', ''access_grant_token_hash_check'',
                $$token_hash ~ ''^[0-9a-f]{64}$''$$),
            (''access_grant'', ''access_grant_expiration_check'',
                $$expires_at > created_at$$),
            (''attachment'', ''attachment_type_check'',
                $$file_type IN (''PDF'', ''JPEG'', ''PNG'')$$),
            (''attachment'', ''attachment_size_check'',
                $$size_bytes BETWEEN 1 AND 5242880$$),
            (''attachment'', ''attachment_sha256_check'',
                $$sha256 ~ ''^[0-9a-f]{64}$''$$),
            (''audit_event'', ''audit_event_actor_role_check'',
                $$actor_role IN (''CLIENT'', ''REVIEWER'', ''ADMIN'')$$),
            (''audit_event'', ''audit_event_target_type_check'',
                $$target_type IN (''SECURITY'', ''USER'', ''REQUEST'', ''ACCESS_GRANT'', ''ATTACHMENT'', ''COMMENT'')$$),
            (''audit_event'', ''audit_event_type_check'',
                $$event_type IN (
                    ''LOGIN_SUCCESS'', ''AUTHENTICATION_FAILED'', ''ACCESS_DENIED'',
                    ''USER_CREATED'', ''USER_STATUS_CHANGED'',
                    ''REQUEST_CREATED'', ''REQUEST_VIEWED'', ''REQUEST_UPDATED'', ''REQUEST_SUBMITTED'', ''REQUEST_DELETED'',
                    ''REVIEWER_ASSIGNED'', ''ACCESS_LINK_ISSUED'', ''ACCESS_LINK_CONSUMED'', ''ACCESS_LINK_REVOKED'',
                    ''ACCESS_LINK_REJECTED'', ''ATTACHMENT_UPLOADED'', ''ATTACHMENT_DOWNLOADED'', ''ATTACHMENT_DELETED'',
                    ''REVIEW_STATUS_CHANGED'', ''REVIEW_COMMENT_ADDED''
                )$$)
        ) AS checks(table_name, constraint_name, predicate)
    LOOP
        IF NOT EXISTS (
            SELECT FROM pg_constraint
            WHERE conrelid = rule.table_name::regclass
              AND conname = rule.constraint_name
        ) THEN
            EXECUTE format(''ALTER TABLE %I ADD CONSTRAINT %I CHECK (%s)'',
                rule.table_name, rule.constraint_name, rule.predicate);
        END IF;
    END LOOP;
END
';
