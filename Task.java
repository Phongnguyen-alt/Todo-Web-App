package sanpham;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class Task {
    public String title;
    public String createdAt;
    public String deadline;
    public boolean isCompleted;
    public boolean isNotified;

    // Lưu danh sách công việc riêng biệt theo từng địa chỉ Gmail (an toàn đa luồng)
    public static Map<String, List<Task>> userTasksMap = new ConcurrentHashMap<>();

    public Task(String title, String deadline) {
        this.title = title;
        this.createdAt = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"))
                .format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
        this.deadline = deadline;
        this.isCompleted = false;
        this.isNotified = false;
    }
}

