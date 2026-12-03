ALTER TABLE tickets ADD COLUMN expected_result text;
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CHECK (role IN ('TEAM_LEAD', 'DEVELOPER', 'TESTER', 'SUPERUSER'));
CREATE OR REPLACE FUNCTION check_role(p_user uuid, p_role text) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
    IF (SELECT role FROM users WHERE id = p_user) NOT IN (p_role, 'SUPERUSER') THEN
        RAISE EXCEPTION 'Пользователь % должен иметь роль %', p_user, p_role;
    END IF;
END $$;
ALTER TABLE users DISABLE TRIGGER users_role_change;
UPDATE users SET role = 'SUPERUSER'
WHERE id = '10000000-0000-0000-0000-000000000001' AND email = 'egor@gmail.com';
ALTER TABLE users ENABLE TRIGGER users_role_change;
