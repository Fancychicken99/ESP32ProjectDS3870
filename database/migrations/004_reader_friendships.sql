CREATE TABLE reader_friendships (
    reader_low_id BIGINT UNSIGNED NOT NULL,
    reader_high_id BIGINT UNSIGNED NOT NULL,
    requested_by_reader_id BIGINT UNSIGNED NOT NULL,
    requested_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    accepted_at TIMESTAMP(6) NULL DEFAULT NULL,
    PRIMARY KEY (reader_low_id, reader_high_id),
    KEY ix_reader_friendships_high (reader_high_id, reader_low_id),
    CONSTRAINT fk_reader_friendships_low
        FOREIGN KEY (reader_low_id) REFERENCES readers (reader_id),
    CONSTRAINT fk_reader_friendships_high
        FOREIGN KEY (reader_high_id) REFERENCES readers (reader_id),
    CONSTRAINT chk_reader_friendships_pair
        CHECK (reader_low_id < reader_high_id),
    CONSTRAINT chk_reader_friendships_requester
        CHECK (requested_by_reader_id IN (reader_low_id, reader_high_id)),
    CONSTRAINT chk_reader_friendships_acceptance
        CHECK (accepted_at IS NULL OR accepted_at >= requested_at)
) ENGINE=InnoDB;
