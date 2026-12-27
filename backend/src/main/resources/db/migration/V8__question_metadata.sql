-- Las versiones anteriores usan el tema como único criterio para el refuerzo.
ALTER TABLE bank_question ADD skill VARCHAR2(100 CHAR);
ALTER TABLE bank_question ADD objective VARCHAR2(100 CHAR);
ALTER TABLE bank_question ADD error_type VARCHAR2(100 CHAR);
ALTER TABLE bank_question ADD reinforcement_section VARCHAR2(100 CHAR);
