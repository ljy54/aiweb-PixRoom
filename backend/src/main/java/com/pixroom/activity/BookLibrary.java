package com.pixroom.activity;

import com.pixroom.common.exception.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class BookLibrary {
    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final Pattern CHINESE_HEADING = Pattern.compile(
            "^第[\\s　]*[0-9０-９零〇一二两三四五六七八九十百千万壹贰叁肆伍陆柒捌玖拾佰仟]+[\\s　]*[章回节].*$");
    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^#{1,6}[ \\t]+(.+?)\\s*#*\\s*$");
    private static final Set<String> TYPES = Set.of("text/plain", "text/markdown", "text/x-markdown", "application/octet-stream");

    public record ChapterMeta(int index, String title, int charCount) {}
    public record Chapter(int index, String title, int charCount, List<String> paragraphs) {}
    public record Book(long bookId, String title, List<ChapterMeta> chapters) {}
    private record Parsed(String title, String content, int charCount) {}

    private final JdbcTemplate jdbc;

    public BookLibrary(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Book> list(long userId) {
        var books = new LinkedHashMap<Long, Book>();
        jdbc.query("""
                SELECT b.id,m.title,c.chapter_index,c.title AS chapter_title,c.char_count
                FROM book b JOIN user_media m ON m.id=b.id JOIN book_chapter c ON c.book_id=b.id
                WHERE b.user_id=? AND b.deleted_at IS NULL AND c.deleted_at IS NULL
                ORDER BY b.id DESC,c.chapter_index
                """, rs -> {
            long id = rs.getLong("id");
            var book = books.get(id);
            if (book == null) {
                book = new Book(id, rs.getString("title"), new ArrayList<>());
                books.put(id, book);
            }
            book.chapters.add(new ChapterMeta(rs.getInt("chapter_index"), rs.getString("chapter_title"), rs.getInt("char_count")));
        }, userId);
        return List.copyOf(books.values());
    }

    Book require(long userId, long id) {
        return jdbc.query("""
                SELECT m.title FROM book b JOIN user_media m ON m.id=b.id
                WHERE b.user_id=? AND b.id=? AND b.deleted_at IS NULL
                """, (rs, i) -> rs.getString(1), userId, id).stream().findFirst()
                .map(title -> new Book(id, title, chapters(id))).orElseThrow(ActivitySql::missing);
    }

    private List<ChapterMeta> chapters(long id) {
        return jdbc.query("""
                SELECT chapter_index,title,char_count FROM book_chapter
                WHERE book_id=? AND deleted_at IS NULL ORDER BY chapter_index
                """, (rs, i) -> new ChapterMeta(rs.getInt(1), rs.getString(2), rs.getInt(3)), id);
    }

    Chapter chapter(long userId, long id, int index, boolean includeDeleted) {
        return jdbc.query("""
                SELECT c.title,c.content,c.char_count FROM book_chapter c JOIN book b ON b.id=c.book_id
                WHERE b.user_id=? AND b.id=? AND c.chapter_index=?
                """ + (includeDeleted ? "" : " AND b.deleted_at IS NULL AND c.deleted_at IS NULL"),
                (rs, i) -> new Chapter(index, rs.getString(1), rs.getInt(3), paragraphs(rs.getString(2))),
                userId, id, index).stream().findFirst().orElseThrow(ActivitySql::missing);
    }

    @Transactional
    public Book upload(long userId, MultipartFile file) {
        if (file.isEmpty()) throw invalid("这本书是空的，请选择有正文的 TXT 或 Markdown");
        if (file.getSize() > MAX_BYTES) throw ApiException.fileTooLarge("书籍大小不能超过 2MB");
        String filename = file.getOriginalFilename();
        String name = filename == null ? "" : filename.replace('\\', '/').replaceAll("^.*/", "");
        int dot = name.lastIndexOf('.');
        String format = dot < 1 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        String type = file.getContentType();
        if (!Set.of("txt", "md").contains(format) || type != null
                && !TYPES.contains(type.split(";", 2)[0].strip().toLowerCase(Locale.ROOT))) {
            throw invalid("请选择 TXT 或 Markdown（.md）文件");
        }
        String title = ActivityModels.clip(name.substring(0, dot).replaceAll("[\\p{Cntrl}]", "").strip(), 80);
        if (title.isBlank()) throw invalid("请为书籍填写文件名");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(50001, 500, "无法读取这本书，请重新上传");
        }
        var parsed = split(decode(bytes));
        if (parsed.isEmpty()) throw invalid("没有找到可阅读的正文");
        ActivitySql.lockUser(jdbc, userId);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM book WHERE user_id=? AND deleted_at IS NULL", Integer.class, userId) >= 20) {
            throw invalid("最多保存 20 本书，请先删除一本");
        }
        long id = ActivitySql.insert(jdbc, """
                INSERT INTO user_media(user_id,kind,title,mime,storage_path,bytes,duration_ms)
                VALUES (?,'BOOK',?,?,'',?,0)
                """, userId, title, "md".equals(format) ? "text/markdown" : "text/plain", bytes.length);
        jdbc.update("INSERT INTO book(id,user_id,format) VALUES (?,?,?)", id, userId, format);
        var rows = new ArrayList<Object[]>();
        var metadata = new ArrayList<ChapterMeta>();
        for (var chapter : parsed) {
            int index = rows.size();
            rows.add(new Object[] {id, index, chapter.title, chapter.content, chapter.charCount});
            metadata.add(new ChapterMeta(index, chapter.title, chapter.charCount));
        }
        jdbc.batchUpdate("INSERT INTO book_chapter(book_id,chapter_index,title,content,char_count) VALUES (?,?,?,?,?)", rows);
        return new Book(id, title, metadata);
    }

    private static String decode(byte[] bytes) {
        for (var charset : List.of(StandardCharsets.UTF_8, Charset.forName("GBK"))) {
            try {
                String value = charset.newDecoder().decode(ByteBuffer.wrap(bytes)).toString().replaceFirst("^\\uFEFF", "");
                if (value.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\t' && c != '\r' && c != '\n')) {
                    break;
                }
                return value.replace("\r\n", "\n").replace('\r', '\n');
            } catch (CharacterCodingException ignored) {
                // Try GBK for older Chinese TXT files.
            }
        }
        throw invalid("无法识别书籍编码，请另存为 UTF-8 后上传");
    }

    private static List<Parsed> split(String text) {
        var chapters = new ArrayList<Parsed>();
        String title = "序章";
        var body = new StringBuilder();
        boolean headed = false;
        for (String line : text.split("\n", -1)) {
            String trimmed = line.strip();
            var markdown = MARKDOWN_HEADING.matcher(trimmed);
            String heading = markdown.matches() ? markdown.group(1)
                    : CHINESE_HEADING.matcher(trimmed).matches() ? trimmed : null;
            if (heading != null) {
                addChapter(chapters, title, body.toString());
                body.setLength(0);
                title = heading;
                headed = true;
            } else {
                body.append(line).append('\n');
            }
        }
        if (headed) {
            addChapter(chapters, title, body.toString());
        } else {
            String value = text.strip();
            for (int offset = 0, left = value.codePointCount(0, value.length()); left > 0; ) {
                int count = Math.min(2000, left);
                int end = value.offsetByCodePoints(offset, count);
                addChapter(chapters, "第 " + (chapters.size() + 1) + " 节", value.substring(offset, end));
                offset = end;
                left -= count;
            }
        }
        return chapters;
    }

    private static void addChapter(List<Parsed> chapters, String title, String body) {
        String content = body.strip();
        if (!content.isEmpty()) {
            chapters.add(new Parsed(ActivityModels.clip(title.strip(), 80), content,
                    (int) content.codePoints().filter(c -> !Character.isWhitespace(c)).count()));
        }
    }

    private static List<String> paragraphs(String content) {
        var result = new ArrayList<String>();
        Arrays.stream(content.split("\\n")).map(String::strip).filter(line -> !line.isEmpty()).forEach(line -> {
            int count = line.codePointCount(0, line.length());
            for (int offset = 0; count > 0; ) {
                int length = Math.min(800, count);
                int end = line.offsetByCodePoints(offset, length);
                result.add(line.substring(offset, end));
                offset = end;
                count -= length;
            }
        });
        return result;
    }

    private static ApiException invalid(String message) {
        return new ApiException(42202, 422, message);
    }
}
