CREATE TABLE users (
                       id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',

                       username VARCHAR(64)
                           COLLATE utf8mb4_bin NOT NULL COMMENT '登录用户名',
                       name VARCHAR(100) NOT NULL COMMENT '姓名',
                       phone VARCHAR(32)
                           COLLATE utf8mb4_bin NOT NULL COMMENT '手机号',
                       password_hash VARCHAR(255) NOT NULL COMMENT '密码哈希',

                       role VARCHAR(32)
                           COLLATE utf8mb4_bin NOT NULL COMMENT '角色',
                       warehouse_id BIGINT DEFAULT NULL COMMENT '所属仓库ID',

                       enabled TINYINT NOT NULL DEFAULT 1 COMMENT '1启用，0停用',

                       active_phone VARCHAR(32)
                           COLLATE utf8mb4_bin
                           GENERATED ALWAYS AS (
                               CASE WHEN enabled = 1 THEN phone ELSE NULL END
                               ) STORED COMMENT '用于启用账号手机号唯一校验',

                       version INT NOT NULL DEFAULT 1 COMMENT '版本号',

                       created_at DATETIME(6) NOT NULL
                           DEFAULT CURRENT_TIMESTAMP(6),
                       updated_at DATETIME(6) NOT NULL
                           DEFAULT CURRENT_TIMESTAMP(6)
                           ON UPDATE CURRENT_TIMESTAMP(6),

                       PRIMARY KEY (id),

                       UNIQUE KEY uk_users_username (username),
                       UNIQUE KEY uk_users_active_phone (active_phone),

                       KEY idx_users_warehouse_role_enabled (warehouse_id, role, enabled),

                       CONSTRAINT chk_users_enabled
                           CHECK (enabled IN (0, 1)),

                       CONSTRAINT chk_users_version
                           CHECK (version >= 1),

                       CONSTRAINT chk_users_role
                           CHECK (
                               role IN (
                                        'system_admin',
                                        'warehouse_admin',
                                        'dispatcher',
                                        'driver'
                                   )
                               ),

                       CONSTRAINT chk_users_warehouse
                           CHECK (
                               (role = 'system_admin' AND warehouse_id IS NULL)
                                   OR
                               (role != 'system_admin' AND warehouse_id IS NOT NULL)
                               )
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci;
