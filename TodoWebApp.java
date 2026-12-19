package sanpham;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class TodoWebApp {
    public static void main(String[] args) throws Exception {
        // Lấy cổng từ Render (nếu chạy trên máy tính cá nhân thì mặc định là 8080)
        String portEnv = System.getenv("PORT");
        int port = (portEnv != null && !portEnv.isEmpty()) ? Integer.parseInt(portEnv) : 8080;

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", new HomeHandler());
        server.createContext("/login", new LoginHandler());
        server.createContext("/logout", new LogoutHandler());
        server.createContext("/add", new AddHandler());
        server.createContext("/toggle", new ToggleHandler());
        server.createContext("/delete", new DeleteHandler());
        server.setExecutor(null);
        server.start();

        // Kích hoạt bộ đếm kiểm tra gửi thông báo Gmail
        GmailNotifier.startBackgroundChecker();

        String url = "http://localhost:" + port;
        System.out.println("🚀 Ứng dụng đã chạy tại: " + url);

        // Chỉ tự mở trình duyệt khi chạy trên máy tính (không có biến PORT từ Render)
        if (portEnv == null && Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            Desktop.getDesktop().browse(new URI(url));
        }
    }

    // 1. Xử lý Đăng nhập Gmail
    static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String errorMsg = "";
            if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = readBody(exchange.getRequestBody());
                Map<String, String> params = parseForm(body);
                String email = params.getOrDefault("email", "").trim().toLowerCase();
                String password = params.getOrDefault("password", "").trim();

                if (email.endsWith("@gmail.com") && password.length() >= 4) {
                    // Lưu lại mật khẩu ứng dụng của tài khoản vừa đăng nhập để tự gửi mail
                    GmailNotifier.userPasswordsMap.put(email, password);

                    String encodedEmail = URLEncoder.encode(email, "UTF-8");
                    exchange.getResponseHeaders().add("Set-Cookie", "user_email=" + encodedEmail + "; Path=/");

                    Task.userTasksMap.computeIfAbsent(email, k -> {
                        List<Task> list = new ArrayList<>();
                        String sampleDeadline = LocalDateTime.now().plusHours(1).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"));
                        list.add(new Task("Hoàn thành bài tập Java Web", sampleDeadline));
                        return list;
                    });

                    redirect(exchange, "/");
                    return;
                } else {
                    errorMsg = "Vui lòng nhập đúng định dạng @gmail.com và mật khẩu từ 4 ký tự trở lên!";
                }
            }

            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html lang='vi'><head><meta charset='UTF-8'>")
                .append("<meta name='viewport' content='width=device-width, initial-scale=1.0'>")
                .append("<title>Đăng Nhập Gmail - Todo App</title>")
                .append("<style>")
                .append("body { font-family: 'Segoe UI', sans-serif; background: #f0f2f5; display: flex; justify-content: center; align-items: center; height: 100vh; margin: 0; }")
                .append(".login-box { background: white; padding: 35px; border-radius: 12px; box-shadow: 0 4px 20px rgba(0,0,0,0.1); width: 100%; max-width: 380px; text-align: center; }")
                .append(".google-logo { font-size: 26px; font-weight: bold; margin-bottom: 10px; letter-spacing: 1px; }")
                .append("h3 { margin: 0 0 8px 0; color: #202124; font-weight: 500; }")
                .append("p.sub { color: #5f6368; font-size: 14px; margin-bottom: 25px; }")
                .append(".error { background: #fce8e6; color: #c5221f; padding: 10px; border-radius: 6px; font-size: 13px; margin-bottom: 15px; }")
                .append("input { width: 100%; box-sizing: border-box; padding: 12px; margin-bottom: 15px; border: 1px solid #dadce0; border-radius: 6px; font-size: 15px; }")
                .append("input:focus { border-color: #1a73e8; outline: none; }")
                .append("button { width: 100%; padding: 12px; background: #1a73e8; color: white; border: none; border-radius: 6px; font-size: 15px; font-weight: bold; cursor: pointer; }")
                .append("button:hover { background: #1557b0; }")
                .append("</style></head><body>")
                .append("<div class='login-box'>")
                .append("<div class='google-logo'><span style='color:#4285F4'>G</span><span style='color:#EA4335'>m</span><span style='color:#FBBC05'>a</span><span style='color:#4285F4'>i</span><span style='color:#34A853'>l</span></div>")
                .append("<h3>Đăng nhập</h3>")
                .append("<p class='sub'>Sử dụng Tài khoản Google của bạn để quản lý công việc</p>");

            if (!errorMsg.isEmpty()) {
                html.append("<div class='error'>").append(errorMsg).append("</div>");
            }

            html.append("<form action='/login' method='POST'>")
                .append("<input type='email' name='email' placeholder='Email (ví dụ: tenban@gmail.com)' required>")
                .append("<input type='password' name='password' placeholder='Nhập mật khẩu của bạn' required>")
                .append("<button type='submit'>Tiếp theo</button>")
                .append("</form></div></body></html>");

            sendHtml(exchange, html.toString());
        }
    }

    // 2. Xử lý Đăng xuất
    static class LogoutHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Set-Cookie", "user_email=; Path=/; Max-Age=0");
            redirect(exchange, "/login");
        }
    }

    // 3. Hiển thị giao diện trang chủ
    static class HomeHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String userEmail = getLoggedInUser(exchange);
            if (userEmail == null) {
                redirect(exchange, "/login");
                return;
            }

            List<Task> tasks = Task.userTasksMap.computeIfAbsent(userEmail, k -> new ArrayList<>());

            StringBuilder html = new StringBuilder();
            html.append("<!DOCTYPE html><html lang='vi'><head><meta charset='UTF-8'>")
                .append("<meta name='viewport' content='width=device-width, initial-scale=1.0'>")
                .append("<title>Java Web Todo - Hẹn Giờ</title>")
                .append("<style>")
                .append("body { font-family: 'Segoe UI', sans-serif; background: #f0f2f5; display: flex; justify-content: center; padding-top: 30px; margin: 0; }")
                .append(".container { background: white; padding: 25px; border-radius: 12px; box-shadow: 0 4px 15px rgba(0,0,0,0.1); width: 100%; max-width: 580px; }")
                .append(".user-bar { display: flex; justify-content: space-between; align-items: center; background: #e8f0fe; padding: 10px 15px; border-radius: 8px; margin-bottom: 20px; font-size: 13px; color: #1967d2; }")
                .append(".btn-logout { background: white; color: #c5221f; text-decoration: none; padding: 5px 10px; border-radius: 5px; font-weight: bold; border: 1px solid #fad2cf; }")
                .append("h2 { text-align: center; color: #1a73e8; margin-top: 0; }")
                .append("form { display: flex; flex-direction: column; gap: 10px; margin-bottom: 20px; background: #f8f9fa; padding: 15px; border-radius: 8px; }")
                .append(".input-row { display: flex; gap: 10px; }")
                .append("input[type='text'] { flex: 2; padding: 10px; border: 1px solid #ddd; border-radius: 6px; font-size: 15px; }")
                .append("input[type='datetime-local'] { flex: 1.5; padding: 10px; border: 1px solid #ddd; border-radius: 6px; font-size: 14px; }")
                .append("button { padding: 10px 18px; background: #1a73e8; color: white; border: none; border-radius: 6px; cursor: pointer; font-size: 15px; font-weight: bold; }")
                .append("button:hover { background: #1557b0; }")
                .append("ul { list-style: none; padding: 0; margin: 0; }")
                .append("li { display: flex; justify-content: space-between; align-items: center; padding: 12px; border-bottom: 1px solid #eee; }")
                .append(".task-info { display: flex; flex-direction: column; gap: 4px; }")
                .append(".task-title { font-size: 16px; font-weight: 500; }")
                .append(".done { text-decoration: line-through; color: #888; }")
                .append(".meta { font-size: 12px; color: #666; }")
                .append(".badge { display: inline-block; padding: 2px 6px; border-radius: 4px; font-weight: bold; font-size: 11px; margin-left: 5px; }")
                .append(".badge-ok { background: #e8f0fe; color: #1967d2; }")
                .append(".badge-late { background: #fce8e6; color: #c5221f; }")
                .append(".actions a { text-decoration: none; margin-left: 8px; font-size: 13px; padding: 6px 10px; border-radius: 4px; }")
                .append(".btn-check { background: #e6f4ea; color: #137333; }")
                .append(".btn-del { background: #fce8e6; color: #c5221f; }")
                .append("#toast-box { position: fixed; top: 20px; right: 20px; z-index: 9999; display: flex; flex-direction: column; gap: 10px; }")
                .append(".toast { background: #d93025; color: white; padding: 15px 20px; border-radius: 8px; box-shadow: 0 4px 12px rgba(0,0,0,0.25); font-size: 14px; display: flex; align-items: center; gap: 12px; }")
                .append(".toast button { background: rgba(255,255,255,0.2); padding: 4px 8px; font-size: 12px; border-radius: 4px; }")
                .append("</style></head><body>")
                .append("<div id='toast-box'></div>")
                .append("<div class='container'>")
                .append("<div class='user-bar'>")
                .append("<span>👤 Xin chào, <b>").append(escapeHtml(userEmail)).append("</b></span>")
                .append("<a href='/logout' class='btn-logout'>Đăng xuất</a>")
                .append("</div>")
                .append("<h2>⏰ Quản Lý Công Việc & Hẹn Giờ</h2>")
                .append("<form action='/add' method='POST'>")
                .append("<div class='input-row'>")
                .append("<input type='text' name='title' placeholder='Nhập tên công việc...' required>")
                .append("<input type='datetime-local' name='deadline'>")
                .append("</div>")
                .append("<button type='submit'>+ Thêm Công Việc</button>")
                .append("</form>")
                .append("<ul>");

            for (int i = 0; i < tasks.size(); i++) {
                Task t = tasks.get(i);
                String textClass = t.isCompleted ? "done" : "";
                String checkText = t.isCompleted ? "Hoàn tác" : "Xong";
                String formattedDeadline = "Không hẹn giờ";
                if (t.deadline != null && !t.deadline.isEmpty()) {
                    try {
                        LocalDateTime dt = LocalDateTime.parse(t.deadline);
                        formattedDeadline = dt.format(DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy"));
                    } catch (Exception e) {
                        formattedDeadline = t.deadline;
                    }
                }
                html.append("<li>")
                    .append("<div class='task-info'>")
                    .append("<span class='task-title ").append(textClass).append("'>").append(escapeHtml(t.title)).append("</span>")
                    .append("<span class='meta'>Tạo lúc: ").append(t.createdAt)
                    .append(" | Hẹn: ").append(formattedDeadline)
                    .append("<span class='countdown' data-id='").append(i)
                    .append("' data-title='").append(escapeHtml(t.title))
                    .append("' data-deadline='").append(t.deadline != null ? t.deadline : "")
                    .append("' data-done='").append(t.isCompleted).append("'></span>")
                    .append("</span>")
                    .append("</div>")
                    .append("<div class='actions'>")
                    .append("<a href='/toggle?id=").append(i).append("' class='btn-check'>").append(checkText).append("</a>")
                    .append("<a href='/delete?id=").append(i).append("' class='btn-del'>Xóa</a>")
                    .append("</div>")
                    .append("</li>");
            }

            html.append("</ul>")
                .append("</div>")
                .append("<script>")
                .append("if ('Notification' in window && Notification.permission !== 'granted') { Notification.requestPermission(); }")
                .append("const notifiedTasks = new Set();")
                .append("function playAlarmSound() {")
                .append("  try {")
                .append("    const ctx = new (window.AudioContext || window.webkitAudioContext)();")
                .append("    [0, 0.25, 0.5].forEach(delay => {")
                .append("      const osc = ctx.createOscillator();")
                .append("      const gain = ctx.createGain();")
                .append("      osc.type = 'sine';")
                .append("      osc.frequency.setValueAtTime(880, ctx.currentTime + delay);")
                .append("      gain.gain.setValueAtTime(0.3, ctx.currentTime + delay);")
                .append("      osc.connect(gain);")
                .append("      gain.connect(ctx.destination);")
                .append("      osc.start(ctx.currentTime + delay);")
                .append("      osc.stop(ctx.currentTime + delay + 0.15);")
                .append("    });")
                .append("  } catch (e) {}")
                .append("}")
                .append("function triggerAlert(title) {")
                .append("  playAlarmSound();")
                .append("  const box = document.getElementById('toast-box');")
                .append("  const toast = document.createElement('div');")
                .append("  toast.className = 'toast';")
                .append("  toast.innerHTML = `<span>🔔 <b>Đến giờ hẹn:</b> ${title}</span><button onclick='this.parentElement.remove()'>Đóng</button>`;")
                .append("  box.appendChild(toast);")
                .append("  if ('Notification' in window && Notification.permission === 'granted') {")
                .append("    new Notification('⏰ Hết giờ công việc!', { body: title });")
                .append("  }")
                .append("}")
                .append("function updateCountdowns() {")
                .append("  const now = new Date().getTime();")
                .append("  document.querySelectorAll('.countdown').forEach(el => {")
                .append("    const id = el.getAttribute('data-id');")
                .append("    const title = el.getAttribute('data-title');")
                .append("    const deadlineStr = el.getAttribute('data-deadline');")
                .append("    const isDone = el.getAttribute('data-done') === 'true';")
                .append("    if (!deadlineStr || isDone) { el.style.display = 'none'; return; }")
                .append("    const target = new Date(deadlineStr).getTime();")
                .append("    const diff = target - now;")
                .append("    if (diff <= 0) {")
                .append("      el.textContent = '⚠️ Đã quá hạn!';")
                .append("      el.className = 'countdown badge badge-late';")
                .append("      const taskKey = id + '_' + deadlineStr;")
                .append("      if (!notifiedTasks.has(taskKey)) {")
                .append("        notifiedTasks.add(taskKey);")
                .append("        triggerAlert(title);")
                .append("      }")
                .append("    } else {")
                .append("      const hours = Math.floor(diff / (1000 * 60 * 60));")
                .append("      const mins = Math.floor((diff % (1000 * 60 * 60)) / (1000 * 60));")
                .append("      const secs = Math.floor((diff % (1000 * 60)) / 1000);")
                .append("      el.textContent = ⏳ Còn ${hours}g ${mins}p ${secs}s;")
                .append("      el.className = 'countdown badge badge-ok';")
                .append("    }")
                .append("  });")
                .append("}")
                .append("setInterval(updateCountdowns, 1000);")
                .append("updateCountdowns();")
                .append("");
                sendHtml(exchange, html.toString());
                }
                }
                // 4. Xử lý thêm công việc
                static class AddHandler implements HttpHandler {
                @Override
                public void handle(HttpExchange exchange) throws IOException {
                String userEmail = getLoggedInUser(exchange);
                if (userEmail == null) { redirect(exchange, "/login"); return; }
                if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                String body = readBody(exchange.getRequestBody());
                Map<String, String> params = parseForm(body);
                String title = params.getOrDefault("title", "").trim();
                String deadline = params.getOrDefault("deadline", "");
                if (!title.isEmpty()) {
                Task.userTasksMap.computeIfAbsent(userEmail, k -> new ArrayList<>()).add(new Task(title, deadline));
                }
                }
                redirect(exchange, "/");
                }
                }
                // 5. Xử lý đánh dấu hoàn thành / hoàn tác
                static class ToggleHandler implements HttpHandler {
                    @Override
                    public void handle(HttpExchange exchange) throws IOException {
                        String userEmail = getLoggedInUser(exchange);
                        if (userEmail == null) { redirect(exchange, "/login"); return; }

                        List<Task> tasks = Task.userTasksMap.get(userEmail);
                        int id = parseId(exchange.getRequestURI().getQuery());
                        if (tasks != null && id >= 0 && id < tasks.size()) {
                            tasks.get(id).isCompleted = !tasks.get(id).isCompleted;
                        }
                        redirect(exchange, "/");
                    }
                }
             // 6. Xử lý xóa công việc
                static class DeleteHandler implements HttpHandler {
                    @Override
                    public void handle(HttpExchange exchange) throws IOException {
                        String userEmail = getLoggedInUser(exchange);
                        if (userEmail == null) { redirect(exchange, "/login"); return; }

                        List<Task> tasks = Task.userTasksMap.get(userEmail);
                        int id = parseId(exchange.getRequestURI().getQuery());
                        if (tasks != null && id >= 0 && id < tasks.size()) {
                            tasks.remove(id);
                        }
                        redirect(exchange, "/");
                    }
                }

                // --- CÁC HÀM HỖ TRỢ DÙNG CHUNG ---
                private static String readBody(java.io.InputStream is) throws IOException {
                    java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
                    byte[] data = new byte[1024];
                    int nRead;
                    while ((nRead = is.read(data, 0, data.length)) != -1) {
                        buffer.write(data, 0, nRead);
                    }
                    return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
                }

                private static String getLoggedInUser(HttpExchange exchange) throws IOException {
                    String cookieHeader = exchange.getRequestHeaders().getFirst("Cookie");
                    if (cookieHeader != null) {
                        for (String cookie : cookieHeader.split(";")) {
                            String[] pair = cookie.trim().split("=", 2);
                            if (pair.length == 2 && "user_email".equals(pair[0]) && !pair[1].isEmpty()) {
                                return URLDecoder.decode(pair[1], "UTF-8");
                            }
                        }
                    }
                    return null;
                }

                private static Map<String, String> parseForm(String body) throws IOException {
                    Map<String, String> map = new HashMap<>();
                    for (String param : body.split("&")) {
                        String[] pair = param.split("=", 2);
                        if (pair.length == 2) {
                            map.put(URLDecoder.decode(pair[0], "UTF-8"),
                                    URLDecoder.decode(pair[1], "UTF-8"));
                        }
                    }
                    return map;
                }

                private static void sendHtml(HttpExchange exchange, String html) throws IOException {
                    byte[] response = html.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    exchange.sendResponseHeaders(200, response.length);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(response);
                    }
                }

                private static void redirect(HttpExchange exchange, String path) throws IOException {
                    exchange.getResponseHeaders().set("Location", path);
                    exchange.sendResponseHeaders(302, -1);
                }

                private static int parseId(String query) {
                    if (query != null && query.startsWith("id=")) {
                        try {
                            return Integer.parseInt(query.substring(3));
                        } catch (NumberFormatException ignored) {}
                    }
                    return -1;
                }

                private static String escapeHtml(String s) {
                    if (s == null) return "";
                    return s.replace("&", "&amp;")
                            .replace("<", "&lt;")
                            .replace(">", "&gt;")
                            .replace("\"", "&quot;");
                }
            }