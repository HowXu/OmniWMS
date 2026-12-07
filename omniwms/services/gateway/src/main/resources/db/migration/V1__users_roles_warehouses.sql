CREATE TABLE app_user (
    id BIGINT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash CHAR(60) CHARACTER SET ascii NOT NULL,
    role_code VARCHAR(32) NOT NULL
);
CREATE TABLE user_warehouse (
    user_id BIGINT NOT NULL,
    warehouse_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, warehouse_id),
    FOREIGN KEY (user_id) REFERENCES app_user(id)
);
INSERT INTO app_user VALUES
    (1, 'worker-a', '${hashA}', 'WORKER'),
    (2, 'worker-b', '${hashB}', 'WORKER');
INSERT INTO user_warehouse VALUES (1, 3), (2, 2);
