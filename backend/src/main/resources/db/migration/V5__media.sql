CREATE TABLE lesson_video (
    id VARCHAR2(36 CHAR) PRIMARY KEY,
    lesson_id NUMBER(19) NOT NULL REFERENCES lesson(id),
    provider VARCHAR2(10 CHAR) NOT NULL CHECK (provider IN ('LOCAL','BUNNY')),
    remote_id VARCHAR2(80 CHAR),
    file_label VARCHAR2(200 CHAR) NOT NULL,
    fingerprint VARCHAR2(64 CHAR) NOT NULL,
    byte_count NUMBER(15) NOT NULL,
    uploaded NUMBER(15) DEFAULT 0 NOT NULL,
    state VARCHAR2(14 CHAR) NOT NULL CHECK (state IN ('UPLOADING','PROCESSING','READY','FAILED','SUPERSEDED')),
    is_live NUMBER(1) DEFAULT 0 NOT NULL CHECK (is_live IN (0,1)),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);
CREATE INDEX video_by_lesson ON lesson_video(lesson_id, is_live);
CREATE TABLE video_viewing (
    video_id VARCHAR2(36 CHAR) NOT NULL REFERENCES lesson_video(id),
    student_id NUMBER(19) NOT NULL REFERENCES app_user(id),
    marked_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (video_id, student_id)
);
