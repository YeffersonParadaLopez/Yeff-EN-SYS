-- El identificador de lesson es estable. La edición crea versiones y nunca sustituye el banco anterior.
ALTER TABLE academy_group ADD enforce_exit NUMBER(1) DEFAULT 0 NOT NULL CHECK (enforce_exit IN (0,1));
ALTER TABLE class_block ADD archived NUMBER(1) DEFAULT 0 NOT NULL CHECK (archived IN (0,1));
ALTER TABLE lesson ADD archived NUMBER(1) DEFAULT 0 NOT NULL CHECK (archived IN (0,1));
ALTER TABLE lesson ADD current_version NUMBER(6) DEFAULT 1 NOT NULL CHECK (current_version >= 0);
ALTER TABLE lesson ADD display_order NUMBER(2) DEFAULT 1 NOT NULL CHECK (display_order BETWEEN 1 AND 30);
UPDATE lesson SET display_order = lesson_no;

CREATE TABLE lesson_draft (
    lesson_id NUMBER(19) PRIMARY KEY REFERENCES lesson(id),
    content_json CLOB NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL
);
CREATE TABLE lesson_release (
    lesson_id NUMBER(19) NOT NULL REFERENCES lesson(id),
    version_no NUMBER(6) NOT NULL CHECK (version_no > 0),
    title VARCHAR2(100 CHAR) NOT NULL,
    practice_size NUMBER(2) NOT NULL CHECK (practice_size BETWEEN 1 AND 50),
    exam_size NUMBER(2) NOT NULL CHECK (exam_size BETWEEN 1 AND 50),
    separate_exam NUMBER(1) NOT NULL CHECK (separate_exam IN (0,1)),
    instructions VARCHAR2(1000 CHAR),
    minutes_json VARCHAR2(250 CHAR) NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (lesson_id, version_no)
);
INSERT INTO lesson_release(lesson_id, version_no, title, practice_size, exam_size, separate_exam, minutes_json)
SELECT id, 1, title, batch_size, batch_size, 0,
       '{"video":10,"guided":20,"intensive":35,"integration":10,"exam":15}' FROM lesson;

ALTER TABLE bank_question ADD version_no NUMBER(6) DEFAULT 1 NOT NULL;
ALTER TABLE bank_question ADD CONSTRAINT fk_question_release FOREIGN KEY (lesson_id, version_no)
    REFERENCES lesson_release(lesson_id, version_no);
ALTER TABLE bank_question ADD purpose VARCHAR2(8 CHAR) DEFAULT 'PRACTICE' NOT NULL CHECK (purpose IN ('PRACTICE','EXAM'));
ALTER TABLE bank_question ADD question_type VARCHAR2(40 CHAR) DEFAULT 'TEXT' NOT NULL;
ALTER TABLE bank_question ADD section_title VARCHAR2(100 CHAR);
ALTER TABLE bank_question ADD options_json CLOB;
ALTER TABLE bank_question ADD case_sensitive NUMBER(1) DEFAULT 0 NOT NULL CHECK (case_sensitive IN (0,1));
ALTER TABLE bank_question ADD punctuation_sensitive NUMBER(1) DEFAULT 1 NOT NULL CHECK (punctuation_sensitive IN (0,1));
ALTER TABLE bank_question ADD space_sensitive NUMBER(1) DEFAULT 0 NOT NULL CHECK (space_sensitive IN (0,1));

CREATE TABLE common_error (
    question_id NUMBER(19) NOT NULL REFERENCES bank_question(id),
    error_no NUMBER(2) NOT NULL CHECK (error_no BETWEEN 1 AND 12),
    answer_text VARCHAR2(250 CHAR) NOT NULL,
    explanation VARCHAR2(500 CHAR) NOT NULL,
    PRIMARY KEY (question_id, error_no)
);
ALTER TABLE learning_attempt ADD lesson_version NUMBER(6) DEFAULT 1 NOT NULL;
ALTER TABLE learning_attempt ADD CONSTRAINT fk_attempt_release FOREIGN KEY (lesson_id, lesson_version)
    REFERENCES lesson_release(lesson_id, version_no);
ALTER TABLE learning_attempt ADD voided_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE attempt_item ADD pending_review NUMBER(1) DEFAULT 0 NOT NULL CHECK (pending_review IN (0,1));

CREATE TABLE answer_decision (
    attempt_id NUMBER(19) NOT NULL,
    question_id NUMBER(19) NOT NULL,
    teacher_id NUMBER(19) NOT NULL REFERENCES app_user(id),
    accepted NUMBER(1) NOT NULL CHECK (accepted IN (0,1)),
    promoted NUMBER(1) NOT NULL CHECK (promoted IN (0,1)),
    decided_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    PRIMARY KEY (attempt_id, question_id),
    FOREIGN KEY (attempt_id, question_id) REFERENCES attempt_item(attempt_id, question_id)
);
CREATE TABLE activity_incident (
    attempt_id NUMBER(19) PRIMARY KEY REFERENCES learning_attempt(id),
    reason VARCHAR2(100 CHAR) NOT NULL,
    occurred_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP NOT NULL,
    reviewed_at TIMESTAMP WITH TIME ZONE,
    reviewed_by NUMBER(19) REFERENCES app_user(id)
);
CREATE INDEX bank_version ON bank_question(lesson_id, version_no, purpose);
CREATE INDEX pending_answer ON attempt_item(pending_review, attempt_id);
