ALTER TABLE attachments ADD COLUMN file_content bytea;

CREATE OR REPLACE FUNCTION check_role(p_user uuid, p_role text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT role FROM users WHERE id = p_user) NOT IN (p_role, 'TESTER', 'SUPERUSER') THEN
        RAISE EXCEPTION 'Пользователь % должен иметь роль %', p_user, p_role;
    END IF;
END $$;
