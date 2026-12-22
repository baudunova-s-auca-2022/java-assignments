
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Scanner;
import java.util.UUID;

public class Main {

    static String db = "payments.db";

    public static void main(String[] args) throws Exception {
        createDb();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 8080), 0);
        server.createContext("/login", new LoginHandler());
        server.createContext("/logout", new LogoutHandler());
        server.createContext("/payment", new PaymentHandler());
        server.start();
        System.out.println("Server started: http://127.0.0.1:8080");
        System.out.println("test user: user / 1234");
    }

    static void createDb() throws Exception {
        sql("CREATE TABLE IF NOT EXISTS users ("
                + "id INTEGER PRIMARY KEY, "
                + "login TEXT UNIQUE, "
                + "password_hash TEXT, "
                + "balance_cents INTEGER);");

        sql("CREATE TABLE IF NOT EXISTS sessions ("
                + "token TEXT PRIMARY KEY, "
                + "user_id INTEGER);");

        sql("CREATE TABLE IF NOT EXISTS payments ("
                + "id INTEGER PRIMARY KEY, "
                + "user_id INTEGER, "
                + "amount_cents INTEGER, "
                + "created_at TEXT);");

        sql("CREATE TABLE IF NOT EXISTS login_attempts ("
                + "login TEXT PRIMARY KEY, "
                + "fails INTEGER, "
                + "locked_until INTEGER);");

        String count = sql("SELECT COUNT(*) FROM users WHERE login='user';").trim();
        if (count.equals("0")) {
            String hash = hashPassword("1234");
            sql("INSERT INTO users(login, password_hash, balance_cents) VALUES('user', '" + hash + "', 800);");
        }
    }

    static class LoginHandler implements HttpHandler {

        public void handle(HttpExchange exchange) {
            try {
                String body = readBody(exchange);
                String login = getValue(body, "login");
                String password = getValue(body, "password");

                if (login.equals("") || password.equals("")) {
                    send(exchange, 400, "error: login or password is empty");
                    return;
                }

                login = escape(login);

                String locked = sql("SELECT locked_until FROM login_attempts WHERE login='" + login + "';").trim();
                if (!locked.equals("")) {
                    long until = Long.parseLong(locked);
                    if (until > System.currentTimeMillis()) {
                        send(exchange, 429, "error: too many attempts");
                        return;
                    }
                }

                String hash = hashPassword(password);
                String userId = sql("SELECT id FROM users WHERE login='" + login + "' AND password_hash='" + hash + "';").trim();

                if (userId.equals("")) {
                    addFail(login);
                    send(exchange, 401, "error: wrong login or password");
                    return;
                }

                sql("DELETE FROM login_attempts WHERE login='" + login + "';");

                String token = UUID.randomUUID().toString();
                sql("INSERT INTO sessions(token, user_id) VALUES('" + token + "', " + userId + ");");
                send(exchange, 200, token);
            } catch (Exception e) {
                e.printStackTrace();
                sendSafe(exchange, 500, "error");
            }
        }
    }

    static class LogoutHandler implements HttpHandler {

        public void handle(HttpExchange exchange) {
            try {
                String token = getToken(exchange);
                if (token.equals("")) {
                    send(exchange, 401, "error: no token");
                    return;
                }

                token = escape(token);
                String userId = sql("SELECT user_id FROM sessions WHERE token='" + token + "';").trim();
                if (userId.equals("")) {
                    send(exchange, 401, "error: invalid token");
                    return;
                }

                sql("DELETE FROM sessions WHERE token='" + token + "';");
                send(exchange, 200, "ok");
            } catch (Exception e) {
                e.printStackTrace();
                sendSafe(exchange, 500, "error");
            }
        }
    }

    static class PaymentHandler implements HttpHandler {

        public void handle(HttpExchange exchange) {
            try {
                String token = getToken(exchange);
                if (token.equals("")) {
                    send(exchange, 401, "error: no token");
                    return;
                }

                token = escape(token);
                String userId = sql("SELECT user_id FROM sessions WHERE token='" + token + "';").trim();
                if (userId.equals("")) {
                    send(exchange, 401, "error: need login");
                    return;
                }

                String result = makePayment(Integer.parseInt(userId));
                if (result.startsWith("error")) {
                    send(exchange, 400, result);
                } else {
                    send(exchange, 200, result);
                }
            } catch (Exception e) {
                e.printStackTrace();
                sendSafe(exchange, 500, "error");
            }
        }
    }

    static synchronized String makePayment(int userId) throws Exception {
        String balanceText = sql("SELECT balance_cents FROM users WHERE id=" + userId + ";").trim();
        int balance = Integer.parseInt(balanceText);
        if (balance < 110) {
            return "error: not enough money";
        }

        sql("BEGIN IMMEDIATE;"
                + "UPDATE users SET balance_cents = balance_cents - 110 WHERE id=" + userId + " AND balance_cents >= 110;"
                + "INSERT INTO payments(user_id, amount_cents, created_at) VALUES(" + userId + ", 110, datetime('now'));"
                + "COMMIT;");
        String newBalance = sql("SELECT balance_cents FROM users WHERE id=" + userId + ";").trim();
        return "ok, balance: " + centsToUsd(Integer.parseInt(newBalance));
    }

    static void addFail(String login) throws Exception {
        String failsText = sql("SELECT fails FROM login_attempts WHERE login='" + login + "';").trim();
        int fails = 1;
        if (!failsText.equals("")) {
            fails = Integer.parseInt(failsText) + 1;
        }

        long lockedUntil = 0;
        if (fails >= 5) {
            lockedUntil = System.currentTimeMillis() + 60000;
        }

        sql("INSERT OR REPLACE INTO login_attempts(login, fails, locked_until) VALUES('"
                + login + "', " + fails + ", " + lockedUntil + ");");
    }

    static String getToken(HttpExchange exchange) {
        String token = exchange.getRequestHeaders().getFirst("Token");
        if (token == null) {
            return "";
        }
        return token;
    }

    static String hashPassword(String password) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] bytes = md.digest(password.getBytes("UTF-8"));
        String result = "";
        for (int i = 0; i < bytes.length; i++) {
            String hex = Integer.toHexString(bytes[i] & 0xff);
            if (hex.length() == 1) {
                result = result + "0";
            }
            result = result + hex;
        }
        return result;
    }

    static String centsToUsd(int cents) {
        int dollars = cents / 100;
        int rest = cents % 100;
        if (rest < 10) {
            return dollars + ".0" + rest;
        }
        return dollars + "." + rest;
    }

    static String readBody(HttpExchange exchange) throws Exception {
        InputStream inputStream = exchange.getRequestBody();
        Scanner scanner = new Scanner(inputStream, "UTF-8");
        String body = "";
        while (scanner.hasNextLine()) {
            body = body + scanner.nextLine();
        }
        scanner.close();
        return body;
    }

    static String getValue(String body, String key) {
        String[] parts = body.split("&");
        for (int i = 0; i < parts.length; i++) {
            String[] pair = parts[i].split("=");
            if (pair.length == 2 && pair[0].equals(key)) {
                return pair[1];
            }
        }
        return "";
    }

    static String escape(String text) {
        return text.replace("'", "''");
    }

    static String sql(String query) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("sqlite3", db, query);
        pb.directory(new File("."));
        Process p = pb.start();

        BufferedReader reader = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        String result = "";
        String line;
        while ((line = reader.readLine()) != null) {
            if (!result.equals("")) {
                result = result + "\n";
            }
            result = result + line;
        }
        reader.close();

        BufferedReader err = new BufferedReader(new InputStreamReader(p.getErrorStream(), "UTF-8"));
        String error = "";
        while ((line = err.readLine()) != null) {
            error = error + line;
        }
        err.close();
        p.waitFor();

        if (!error.equals("")) {
            throw new Exception(error);
        }
        return result;
    }

    static void send(HttpExchange exchange, int code, String text) throws Exception {
        byte[] answer = text.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(code, answer.length);
        OutputStream outputStream = exchange.getResponseBody();
        outputStream.write(answer);
        outputStream.close();
    }

    static void sendSafe(HttpExchange exchange, int code, String text) {
        try {
            send(exchange, code, text);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
