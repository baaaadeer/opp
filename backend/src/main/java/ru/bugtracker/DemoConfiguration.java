package ru.bugtracker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.List;

@Configuration
class DemoAccountConfiguration {

    private static final List<DemoAccount> ACCOUNTS = List.of(
            new DemoAccount("Lead", "lead@gmail.com", "TEAM_LEAD"),
            new DemoAccount("QA", "qa@gmail.com", "TESTER"),
            new DemoAccount("Dev", "dev@gmail.com", "DEVELOPER")
    );

    @Bean
    ApplicationRunner createDemoAccount(
            JdbcTemplate jdbc,
            @Value("${demo.password:}") String password) {
        return args -> {
            if (password.isBlank()) {
                return;
            }

            var encoder = new BCryptPasswordEncoder();
            for (var account : ACCOUNTS) {
                var existing = jdbc.queryForList("SELECT password_hash FROM users WHERE email=? AND role=?",
                        String.class, account.email(), account.role());
                if (!existing.isEmpty() && encoder.matches(password, existing.getFirst())) {
                    continue;
                }
                jdbc.update("""
                        INSERT INTO users (name, role, email, password_hash) VALUES (?, ?, ?, ?)
                        ON CONFLICT (email) DO UPDATE SET password_hash=EXCLUDED.password_hash
                        WHERE users.role=EXCLUDED.role
                        """, account.name(), account.role(), account.email(), encoder.encode(password));
            }
            jdbc.update("""
                    INSERT INTO project_members (project_id,user_id)
                    SELECT p.id,u.id FROM projects p CROSS JOIN users u
                    WHERE u.email IN ('lead@gmail.com','qa@gmail.com','dev@gmail.com')
                    ON CONFLICT DO NOTHING
                    """);
        };
    }

    private record DemoAccount(String name, String email, String role) {
    }
}
