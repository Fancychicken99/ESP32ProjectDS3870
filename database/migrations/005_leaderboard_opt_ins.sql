CREATE TABLE leaderboard_opt_ins (
    reader_id BIGINT UNSIGNED NOT NULL,
    opted_in_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (reader_id),
    CONSTRAINT fk_leaderboard_opt_ins_reader
        FOREIGN KEY (reader_id) REFERENCES readers (reader_id)
) ENGINE=InnoDB;
