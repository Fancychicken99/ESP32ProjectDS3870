CREATE TABLE phone_finished_books (
    reader_id BIGINT UNSIGNED NOT NULL,
    book_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(255) NOT NULL,
    active_reading_seconds INT UNSIGNED NOT NULL,
    received_at DATETIME(3) NOT NULL,
    PRIMARY KEY (reader_id, book_id),
    CONSTRAINT fk_phone_finished_books_reader
        FOREIGN KEY (reader_id) REFERENCES readers (reader_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
