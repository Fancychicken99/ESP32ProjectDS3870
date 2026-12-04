CREATE TABLE reader_identities (
    issuer VARBINARY(512) NOT NULL,
    subject VARBINARY(255) NOT NULL,
    reader_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (issuer, subject),
    CONSTRAINT fk_reader_identities_reader
        FOREIGN KEY (reader_id) REFERENCES readers (reader_id)
) ENGINE=InnoDB;
