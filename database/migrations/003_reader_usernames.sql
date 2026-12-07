CREATE TABLE reader_usernames (
    username VARCHAR(24) CHARACTER SET ascii COLLATE ascii_general_ci NOT NULL,
    reader_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (username),
    UNIQUE KEY uq_reader_usernames_reader (reader_id),
    CONSTRAINT fk_reader_usernames_reader
        FOREIGN KEY (reader_id) REFERENCES readers (reader_id),
    CONSTRAINT chk_reader_usernames_format
        CHECK (username REGEXP '^[A-Za-z0-9][A-Za-z0-9_]{2,23}$')
) ENGINE=InnoDB;
