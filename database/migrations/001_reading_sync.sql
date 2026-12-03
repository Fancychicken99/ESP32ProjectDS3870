CREATE TABLE readers (
    reader_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    PRIMARY KEY (reader_id)
) ENGINE=InnoDB;

CREATE TABLE reading_books (
    reader_id BIGINT UNSIGNED NOT NULL,
    book_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    title VARCHAR(255) NOT NULL,
    word_count INT UNSIGNED NOT NULL,
    PRIMARY KEY (reader_id, book_id),
    CONSTRAINT fk_reading_books_reader
        FOREIGN KEY (reader_id) REFERENCES readers (reader_id),
    CONSTRAINT chk_reading_books_word_count CHECK (word_count > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE reading_sessions (
    reader_id BIGINT UNSIGNED NOT NULL,
    session_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    book_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    started_at DATETIME(3) NOT NULL,
    ended_at DATETIME(3) NOT NULL,
    active_reading_seconds INT UNSIGNED NOT NULL,
    words_read_through INT UNSIGNED NOT NULL,
    PRIMARY KEY (reader_id, session_id),
    UNIQUE KEY uq_reading_sessions_book (reader_id, session_id, book_id),
    CONSTRAINT fk_reading_sessions_book
        FOREIGN KEY (reader_id, book_id) REFERENCES reading_books (reader_id, book_id),
    CONSTRAINT chk_reading_sessions_duration
        CHECK (ended_at >= started_at AND active_reading_seconds <= TIMESTAMPDIFF(SECOND, started_at, ended_at))
) ENGINE=InnoDB;

CREATE TABLE reading_completions (
    reader_id BIGINT UNSIGNED NOT NULL,
    completion_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    session_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    book_id VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    completed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (reader_id, completion_id),
    CONSTRAINT fk_reading_completions_session_book
        FOREIGN KEY (reader_id, session_id, book_id)
        REFERENCES reading_sessions (reader_id, session_id, book_id)
) ENGINE=InnoDB;
