-- Una publicación sin cuotas mantiene el recorrido original de una práctica.
ALTER TABLE lesson_release ADD practice_sections_json CLOB;
ALTER TABLE learning_attempt ADD practice_step NUMBER(2) DEFAULT 1 NOT NULL CHECK (practice_step BETWEEN 1 AND 50);
ALTER TABLE learning_attempt ADD practice_total NUMBER(2) DEFAULT 1 NOT NULL CHECK (practice_total BETWEEN 1 AND 50);
ALTER TABLE learning_attempt ADD CONSTRAINT ck_attempt_step CHECK (practice_step <= practice_total);
