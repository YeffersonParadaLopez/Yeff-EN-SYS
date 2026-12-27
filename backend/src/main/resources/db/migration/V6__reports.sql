CREATE TABLE review_plan (
    group_id NUMBER(19) NOT NULL,
    block_no NUMBER(6) NOT NULL,
    error_weight NUMBER(3) NOT NULL CHECK (error_weight BETWEEN 0 AND 100),
    request_weight NUMBER(3) NOT NULL CHECK (request_weight BETWEEN 0 AND 100),
    lesson_plan CLOB,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (group_id,block_no),
    FOREIGN KEY (group_id,block_no) REFERENCES class_block(group_id,block_no)
);
CREATE TABLE written_exam (
    id NUMBER(19) PRIMARY KEY,
    group_id NUMBER(19) NOT NULL,
    block_no NUMBER(6) NOT NULL,
    student_id NUMBER(19) NOT NULL,
    title VARCHAR2(100 CHAR) NOT NULL,
    grade NUMBER(5,2) NOT NULL CHECK (grade BETWEEN 0 AND 100),
    recorded_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    FOREIGN KEY (group_id,block_no) REFERENCES class_block(group_id,block_no),
    FOREIGN KEY (group_id,student_id) REFERENCES enrollment(group_id,student_id)
);
CREATE INDEX written_by_group ON written_exam(group_id,block_no);
ALTER TABLE learning_attempt ADD active_seconds NUMBER(10) DEFAULT 0 NOT NULL;
ALTER TABLE learning_attempt ADD last_ping NUMBER(19) DEFAULT 0 NOT NULL;
