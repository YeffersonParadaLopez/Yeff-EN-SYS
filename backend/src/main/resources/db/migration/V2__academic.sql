CREATE SEQUENCE academic_id START WITH 1 INCREMENT BY 1;

CREATE TABLE academy_group (
    id NUMBER(19) PRIMARY KEY,
    teacher_id NUMBER(19) NOT NULL REFERENCES app_user(id),
    group_name VARCHAR2(100 CHAR) NOT NULL,
    active_block NUMBER(6) DEFAULT 1 NOT NULL,
    UNIQUE (teacher_id, group_name)
);
CREATE TABLE class_block (
    group_id NUMBER(19) NOT NULL REFERENCES academy_group(id),
    block_no NUMBER(6) NOT NULL CHECK (block_no > 0),
    title VARCHAR2(100 CHAR) NOT NULL,
    PRIMARY KEY (group_id, block_no)
);
CREATE TABLE enrollment (
    group_id NUMBER(19) NOT NULL REFERENCES academy_group(id),
    student_id NUMBER(19) NOT NULL REFERENCES app_user(id),
    PRIMARY KEY (group_id, student_id)
);
CREATE INDEX enrolled_student ON enrollment(student_id);

-- Cada publicación inicial es inmutable. Los intentos conservan el banco original.
CREATE TABLE lesson (
    id NUMBER(19) PRIMARY KEY,
    group_id NUMBER(19) NOT NULL,
    block_no NUMBER(6) NOT NULL,
    lesson_no NUMBER(2) NOT NULL CHECK (lesson_no BETWEEN 1 AND 30),
    title VARCHAR2(100 CHAR) NOT NULL,
    batch_size NUMBER(2) NOT NULL CHECK (batch_size BETWEEN 1 AND 50),
    FOREIGN KEY (group_id, block_no) REFERENCES class_block(group_id, block_no),
    UNIQUE (group_id, block_no, lesson_no)
);
CREATE TABLE bank_question (
    id NUMBER(19) PRIMARY KEY,
    lesson_id NUMBER(19) NOT NULL REFERENCES lesson(id),
    prompt VARCHAR2(500 CHAR) NOT NULL,
    topic VARCHAR2(80 CHAR) NOT NULL,
    explanation VARCHAR2(500 CHAR) NOT NULL,
    difficulty NUMBER(1) NOT NULL CHECK (difficulty BETWEEN 1 AND 3)
);
CREATE INDEX lesson_bank ON bank_question(lesson_id);
CREATE TABLE accepted_answer (
    question_id NUMBER(19) NOT NULL REFERENCES bank_question(id),
    variant_no NUMBER(2) NOT NULL CHECK (variant_no BETWEEN 1 AND 12),
    answer_text VARCHAR2(250 CHAR) NOT NULL,
    PRIMARY KEY (question_id, variant_no)
);
CREATE TABLE learning_attempt (
    id NUMBER(19) PRIMARY KEY,
    student_id NUMBER(19) NOT NULL REFERENCES app_user(id),
    lesson_id NUMBER(19) NOT NULL REFERENCES lesson(id),
    activity VARCHAR2(15 CHAR) NOT NULL CHECK (activity IN ('PRACTICE','EXAM','REINFORCEMENT')),
    started_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    finished_at TIMESTAMP WITH TIME ZONE
);
CREATE INDEX attempt_history ON learning_attempt(student_id, lesson_id, id);
CREATE TABLE attempt_item (
    attempt_id NUMBER(19) NOT NULL REFERENCES learning_attempt(id),
    item_no NUMBER(2) NOT NULL,
    question_id NUMBER(19) NOT NULL REFERENCES bank_question(id),
    response_text VARCHAR2(250 CHAR),
    is_correct NUMBER(1) CHECK (is_correct IN (0,1)),
    PRIMARY KEY (attempt_id, question_id),
    UNIQUE (attempt_id, item_no),
    CHECK ((response_text IS NULL AND is_correct IS NULL)
        OR (response_text IS NOT NULL AND is_correct IS NOT NULL))
);
CREATE TABLE review_request (
    id NUMBER(19) PRIMARY KEY,
    attempt_id NUMBER(19) NOT NULL,
    question_id NUMBER(19) NOT NULL,
    requested_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP WITH TIME ZONE,
    FOREIGN KEY (attempt_id, question_id) REFERENCES attempt_item(attempt_id, question_id)
);
CREATE INDEX request_attempt ON review_request(attempt_id);
