CREATE TABLE book (
    id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    format VARCHAR(3) NOT NULL,
    deleted_at DATETIME(3),
    KEY idx_book_owner (user_id, deleted_at, id),
    FOREIGN KEY (id) REFERENCES user_media(id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES app_user(id) ON DELETE CASCADE
);

CREATE TABLE book_chapter (
    book_id BIGINT NOT NULL,
    chapter_index INT NOT NULL,
    title VARCHAR(80) NOT NULL,
    content MEDIUMTEXT NOT NULL,
    char_count INT NOT NULL,
    deleted_at DATETIME(3),
    PRIMARY KEY (book_id, chapter_index),
    FOREIGN KEY (book_id) REFERENCES book(id) ON DELETE CASCADE
);

ALTER TABLE shared_activity ADD COLUMN chapter_index INT,
    ADD KEY idx_shared_activity_bookmark (user_id, kind, ref_id, id);
ALTER TABLE activity_event MODIFY COLUMN cue VARCHAR(36) NOT NULL;
