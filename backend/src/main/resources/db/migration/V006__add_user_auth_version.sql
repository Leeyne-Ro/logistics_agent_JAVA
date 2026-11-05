ALTER TABLE users
    ADD COLUMN auth_version INT NOT NULL DEFAULT 1
    COMMENT '认证版本号'
        AFTER version,
    ADD CONSTRAINT chk_users_auth_version
        CHECK (auth_version >= 1);