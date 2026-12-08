ALTER TABLE users DROP CONSTRAINT users_role_check;

ALTER TABLE users ADD CONSTRAINT users_role_check
    CHECK (role IN ('TEAM_LEAD', 'DEVELOPER', 'TESTER', 'SUPERUSER'));

CREATE TABLE user_registration_roles (
    role varchar(20) NOT NULL PRIMARY KEY
);

INSERT INTO user_registration_roles (role) VALUES ('TESTER'), ('DEVELOPER');
