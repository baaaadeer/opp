package ru.bugtracker.service;

import java.io.IOException;
import java.net.URI;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TicketAttachmentService {
    private final JdbcTemplate db;

    TicketAttachmentService(JdbcTemplate db) {
        this.db = db;
    }

    private int nextNumber(UUID projectId, int ticketNumber) {
        return db.queryForObject("""
                SELECT coalesce(max(number),0)+1 FROM attachments WHERE project_id=? AND ticket_number=?
                """, Integer.class, projectId, ticketNumber);
    }

    public void addFiles(UUID projectId, int ticketNumber, Integer fixNumber, UUID actor,
                         MultipartFile[] files) throws IOException {
        if (files == null || files.length == 0) return;
        int number = nextNumber(projectId, ticketNumber);
        for (MultipartFile file : files) {
            String name = file.getOriginalFilename();
            if (name == null || name.isBlank() || name.length() > 300 || file.isEmpty()
                    || name.codePoints().anyMatch(Character::isISOControl)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный файл");
            }
            String extension = name.toLowerCase(Locale.ROOT);
            String type = extension.endsWith(".log") ? "LOG"
                    : extension.matches(".*\\.(png|jpe?g|gif|webp)$") ? "SCREENSHOT" : "FILE";
            db.update("""
                    INSERT INTO attachments (project_id,ticket_number,number,name,type,file_key,file_content,
                        fix_number,added_by)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    """, projectId, ticketNumber, number++, name, type, UUID.randomUUID().toString(),
                    file.getBytes(), fixNumber, actor);
        }
    }

    public void addLinks(UUID projectId, int ticketNumber, Integer fixNumber, UUID actor,
                         Collection<String> links) {
        if (links == null || links.isEmpty()) return;
        if (links.size() > 100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        int number = nextNumber(projectId, ticketNumber);
        var unique = new LinkedHashSet<String>();
        for (String rawUrl : links) unique.add(validateUrl(rawUrl));
        for (String url : unique) {
            db.update("""
                    INSERT INTO attachments (project_id,ticket_number,number,name,type,url,fix_number,added_by)
                    VALUES (?,?,?,?,'COMMIT_LINK',?,?,?)
                    """, projectId, ticketNumber, number++, "Коммит / MR", url, fixNumber, actor);
        }
    }

    private static String validateUrl(String value) {
        String url = value == null ? "" : value.strip();
        try {
            URI uri = URI.create(url);
            if (url.length() > 2000 || uri.getHost() == null
                    || !("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректная ссылка");
        }
        return url;
    }
}
