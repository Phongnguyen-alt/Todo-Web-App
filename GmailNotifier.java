package sanpham;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

public class GmailNotifier {

    // Lưu mật khẩu ứng dụng tương ứng với từng Gmail người dùng đã đăng nhập
    public static Map<String, String> userPasswordsMap = new HashMap<>();

    public static void startBackgroundChecker() {
        new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(5000); // Kiểm tra mỗi 5 giây
                    // Lấy giờ chuẩn Việt Nam (tránh lệch 7 tiếng trên Render)
                    LocalDateTime now = LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh"));

                    for (Map.Entry<String, List<Task>> entry : Task.userTasksMap.entrySet()) {
                        String userEmail = entry.getKey();
                        String userPass = userPasswordsMap.get(userEmail);

                        for (Task t : entry.getValue()) {
                            if (!t.isCompleted && !t.isNotified && t.deadline != null && !t.deadline.isEmpty()) {
                                try {
                                    LocalDateTime target = LocalDateTime.parse(t.deadline);
                                    if (!now.isBefore(target)) {
                                        t.isNotified = true;
                                        String subject = "⏰ Nhắc nhở công việc: " + t.title;
                                        String body = "Xin chào " + userEmail + ",\n\n"
                                                    + "Công việc \"" + t.title + "\" của bạn đã đến giờ hẹn (" + t.deadline.replace("T", " ") + ").\n"
                                                    + "Hãy hoàn thành công việc đúng hạn nhé!";
                                        sendGmail(userEmail, userPass, subject, body);
                                    }
                                } catch (Exception ignored) {}
                            }
                        }
                    }
                } catch (InterruptedException ignored) {}
            }
        }).start();
    }

    // Tạo SSLSocketFactory khắc phục lỗi chứng chỉ PKIX trên Eclipse/Windows
    private static SSLSocketFactory getTrustAllSocketFactory() throws Exception {
        TrustManager[] trustAllCerts = new TrustManager[]{
            new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return null; }
                public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                public void checkServerTrusted(X509Certificate[] certs, String authType) {}
            }
        };
        SSLContext sc = SSLContext.getInstance("TLS");
        sc.init(null, trustAllCerts, new SecureRandom());
        return sc.getSocketFactory();
    }

    // Dùng chính email và mật khẩu ứng dụng người dùng đăng nhập để tự gửi thư cho chính họ
    public static void sendGmail(String userEmail, String appPassword, String subject, String body) {
        if (userEmail == null || appPassword == null || appPassword.isEmpty()) return;

        try {
            SSLSocketFactory factory = getTrustAllSocketFactory();
            String smtpHost = "smtp." + "gmail.com";
            try (SSLSocket socket = (SSLSocket) factory.createSocket(smtpHost, 465);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                 PrintWriter writer = new PrintWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

                checkResponse(reader, "220");
                sendCommand(writer, reader, "EHLO localhost", "250");
                sendCommand(writer, reader, "AUTH LOGIN", "334");

                String userB64 = Base64.getEncoder().encodeToString(userEmail.getBytes(StandardCharsets.UTF_8));
                String passB64 = Base64.getEncoder().encodeToString(appPassword.replace(" ", "").getBytes(StandardCharsets.UTF_8));
                sendCommand(writer, reader, userB64, "334");
                sendCommand(writer, reader, passB64, "235");

                sendCommand(writer, reader, "MAIL FROM:<" + userEmail + ">", "250");
                sendCommand(writer, reader, "RCPT TO:<" + userEmail + ">", "250");
                sendCommand(writer, reader, "DATA", "354");

                String subjectB64 = Base64.getEncoder().encodeToString(subject.getBytes(StandardCharsets.UTF_8));
                String bodyB64 = Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8));

                writer.print("From: Nhắc Nhở Công Việc <" + userEmail + ">\r\n");
                writer.print("To: <" + userEmail + ">\r\n");
                writer.print("Subject: =?UTF-8?B?" + subjectB64 + "?=\r\n");
                writer.print("MIME-Version: 1.0\r\n");
                writer.print("Content-Type: text/plain; charset=UTF-8\r\n");
                writer.print("Content-Transfer-Encoding: base64\r\n\r\n");
                writer.print(bodyB64 + "\r\n.\r\n");
                writer.flush();
                checkResponse(reader, "250");

                writer.print("QUIT\r\n");
                writer.flush();
                System.out.println("📧 Đã tự động gửi thông báo về Gmail: " + userEmail);
            }
        } catch (Exception e) {
            System.out.println("❌ Không thể gửi Gmail tới " + userEmail + " (Lỗi: " + e.getMessage() + ")");
        }
    }

    private static void sendCommand(PrintWriter writer, BufferedReader reader, String cmd, String expectedCode) throws IOException {
        writer.print(cmd + "\r\n");
        writer.flush();
        checkResponse(reader, expectedCode);
    }

    private static void checkResponse(BufferedReader reader, String expectedCode) throws IOException {
        String line;
        StringBuilder fullResp = new StringBuilder();
        while ((line = reader.readLine()) != null) {
            fullResp.append(line).append(" ");
            if (line.length() >= 4 && line.charAt(3) == ' ') break;
        }
        String resp = fullResp.toString();
        if (!resp.startsWith(expectedCode)) {
            throw new IOException(resp.trim());
        }
    }
}