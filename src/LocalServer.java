import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public final class LocalServer {
    private static final int PORT = 8765;
    private static final int MAX_REQUEST_BYTES = 16 * 1024;
    private final File webRoot;
    private final App app;
    private HttpServer server;

    private static final class FormFields {
        // Parallel arrays with a counter, as required by the course rules.
        private final String[] keys;
        private final String[] values;
        private final int count;

        FormFields(String[] keys, String[] values, int count) {
            this.keys = keys;
            this.values = values;
            this.count = count;
        }

        String get(String key) {
            for (int index = 0; index < count; index++) {
                if (keys[index].equals(key)) return values[index];
            }
            return "";
        }
    }

    private LocalServer(File webRoot, App app) throws IOException {
        this.webRoot = webRoot.getCanonicalFile();
        this.app = app;
    }

    public static void main(String[] args) throws IOException {
        File sourceDirectory = new File("src");
        if (!sourceDirectory.isDirectory()) {
            throw new IOException("Run this command from the HopIn project folder.");
        }
        LocalServer server = new LocalServer(sourceDirectory, new App(new File(sourceDirectory, "data")));
        BufferedReader console = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        System.out.println("Type 'start' to open HopIn or 'close' to exit.");
        String command;
        while ((command = console.readLine()) != null) {
            if ("start".equalsIgnoreCase(command.trim())) {
                server.start();
            } else if ("close".equalsIgnoreCase(command.trim())) {
                server.close();
                System.out.println("HopIn server closed.");
                return;
            } else {
                System.out.println("Type 'start' to open HopIn or 'close' to exit.");
            }
        }
        server.close();
    }

    private void start() throws IOException {
        if (server != null) {
            System.out.println("HopIn is already running.");
            return;
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/", this::handle);
        server.start();
        URI address = URI.create("http://127.0.0.1:" + PORT + "/");
        System.out.println("HopIn is available at " + address);
        if (Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().browse(address);
            } catch (IOException | UnsupportedOperationException exception) {
                System.err.println("Could not open a browser: " + exception.getMessage());
            }
        }
    }

    private void close() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            String origin = exchange.getRequestHeaders().getFirst("Origin");
            if (origin != null && !("http://127.0.0.1:" + PORT).equals(origin)) {
                sendJson(exchange, 403, App.errorJson("Cross-origin requests are not allowed."));
                return;
            }
            if (path.startsWith("/api/")) {
                handleApi(exchange, method, path);
            } else if ("GET".equals(method)) {
                serveFile(exchange, path);
            } else {
                sendJson(exchange, 405, App.errorJson("Method not allowed."));
            }
        } catch (IllegalArgumentException exception) {
            sendJson(exchange, 400, App.errorJson(exception.getMessage()));
        } catch (Exception exception) {
            System.err.println("Request failed: " + exception.getMessage());
            sendJson(exchange, 500, App.errorJson("The local server could not complete the request."));
        } finally {
            exchange.close();
        }
    }

    // Routes each /api/ path to its App method; every branch replies directly.
    private void handleApi(HttpExchange exchange, String method, String path) throws IOException {
        String result;
        if ("GET".equals(method) && "/api/profile".equals(path)) {
            result = app.getProfileJson();
        } else if ("POST".equals(method) && "/api/signup".equals(path)) {
            FormFields fields = readForm(exchange);
            result = app.registerAccount(fields.get("matric"), fields.get("name"), fields.get("faculty"),
                    fields.get("password"));
        } else if ("POST".equals(method) && "/api/login".equals(path)) {
            FormFields fields = readForm(exchange);
            result = app.loginAccount(fields.get("matric"), fields.get("password"));
        } else if ("POST".equals(method) && "/api/logout".equals(path)) {
            readForm(exchange);
            result = app.logout();
        } else if ("POST".equals(method) && "/api/profile".equals(path)) {
            FormFields fields = readForm(exchange);
            result = app.saveProfile(fields.get("matric"), fields.get("name"), fields.get("faculty"),
                    fields.get("bio"), parseBoolean(fields.get("notifications"), true));
        } else if ("GET".equals(method) && "/api/accounts".equals(path)) {
            result = app.getAccountsJson();
        } else if ("GET".equals(method) && "/api/unread".equals(path)) {
            result = app.getUnreadCountsJson();
        } else if ("GET".equals(method) && "/api/notifications".equals(path)) {
            result = app.getNotificationsJson();
        } else if ("POST".equals(method) && "/api/notifications/read".equals(path)) {
            readForm(exchange);
            result = app.markNotificationsReadJson();
        } else if (path.startsWith("/api/messages/")) {
            String matric = path.substring("/api/messages/".length());
            if ("GET".equals(method)) {
                result = app.getConversationJson(matric);
            } else if ("POST".equals(method)) {
                FormFields fields = readForm(exchange);
                result = app.sendMessageJson(matric, fields.get("message"));
            } else {
                sendJson(exchange, 405, App.errorJson("Method not allowed."));
                return;
            }
        } else if ("GET".equals(method) && "/api/rides".equals(path)) {
            result = app.getRidesJson();
        } else if ("GET".equals(method) && "/api/user-rides".equals(path)) {
            result = app.getUserRidesJson();
        } else if ("POST".equals(method) && "/api/rides".equals(path)) {
            FormFields fields = readForm(exchange);
            result = app.createRideJson(fields.get("vehicle"), fields.get("pickup"), fields.get("destination"),
                    fields.get("date"), fields.get("time"), fields.get("seats"),
                    parseBoolean(fields.get("luggage"), false), fields.get("note"), fields.get("numberplate"));
        } else if ("POST".equals(method) && "/api/assistant".equals(path)) {
            FormFields fields = readForm(exchange);
            result = askAssistant(exchange, fields.get("question"));
            if (result == null) return; // the assistant failure already replied with 502
        } else if (path.startsWith("/api/rides/")) {
            result = handleRideAction(exchange, method, path.substring("/api/rides/".length()));
            if (result == null) return; // the route already replied with an error status
        } else {
            sendJson(exchange, 404, App.errorJson("API endpoint not found."));
            return;
        }
        sendJson(exchange, result.startsWith("{\"error\":") ? 400 : 200, result);
    }

    // Ride sub-routes: /api/rides/{id}/request|leave|cancel|reply|passengers
    // and /api/rides/{id}/requests/{matric}/approve|decline.
    private String handleRideAction(HttpExchange exchange, String method, String tail) throws IOException {
        String[] parts = tail.split("/");
        long rideId = parseRideId(parts[0]);
        if (parts.length == 2 && "GET".equals(method) && "passengers".equals(parts[1])) {
            return app.getRidePassengersJson(rideId);
        }
        if (!"POST".equals(method)) {
            sendJson(exchange, 404, App.errorJson("API endpoint not found."));
            return null;
        }
        readForm(exchange);
        if (parts.length == 2 && ("request".equals(parts[1]) || "join".equals(parts[1]))) {
            return app.requestRide(rideId);
        }
        if (parts.length == 2 && "leave".equals(parts[1])) return app.leaveRide(rideId);
        if (parts.length == 2 && "cancel".equals(parts[1])) return app.cancelRide(rideId);
        if (parts.length == 2 && "reply".equals(parts[1])) return app.getRideReplyRecipientJson(rideId);
        if (parts.length == 4 && "requests".equals(parts[1])) {
            if ("approve".equals(parts[3])) return app.approveRideRequest(rideId, parts[2]);
            if ("decline".equals(parts[3])) return app.declineRideRequest(rideId, parts[2]);
        }
        sendJson(exchange, 404, App.errorJson("API endpoint not found."));
        return null;
    }

    // Returns the JSON result, or null after replying with a 502 error itself.
    private String askAssistant(HttpExchange exchange, String question) throws IOException {
        try {
            return app.askAssistantJson(question);
        } catch (IOException exception) {
            System.err.println("AI request failed: " + exception.getMessage());
            // Only configuration and provider errors reach the user verbatim.
            String message = exception.getMessage().startsWith("Set ILMU_")
                    || exception.getMessage().startsWith("ILMU returned HTTP ")
                    ? exception.getMessage()
                    : "The AI provider could not complete the request. Check the connection and try again.";
            sendJson(exchange, 502, App.errorJson(message));
            return null;
        }
    }

    private static long parseRideId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid ride ID.");
        }
    }

    private FormFields readForm(HttpExchange exchange) throws IOException {
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !contentType.startsWith("application/x-www-form-urlencoded")) {
            throw new IllegalArgumentException("Expected form-encoded request data.");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        int total = 0;
        int length;
        while ((length = exchange.getRequestBody().read(buffer)) != -1) {
            total += length;
            if (total > MAX_REQUEST_BYTES) throw new IllegalArgumentException("Request data is too large.");
            bytes.write(buffer, 0, length);
        }
        String body = bytes.toString(StandardCharsets.UTF_8);
        String[] keys = new String[16];
        String[] values = new String[16];
        int formCount = 0;
        if (!body.isEmpty()) {
            String[] parts = body.split("&", -1);
            for (String part : parts) {
                if (formCount == keys.length) throw new IllegalArgumentException("Too many form fields.");
                int equals = part.indexOf('=');
                String key = decodeForm(equals < 0 ? part : part.substring(0, equals));
                String value = decodeForm(equals < 0 ? "" : part.substring(equals + 1));
                for (int index = 0; index < formCount; index++) {
                    if (keys[index].equals(key)) throw new IllegalArgumentException("Duplicate form field.");
                }
                keys[formCount] = key;
                values[formCount] = value;
                formCount++;
            }
        }
        return new FormFields(keys, values, formCount);
    }

    private static String decodeForm(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid form encoding.");
        }
    }

    private static boolean parseBoolean(String value, boolean defaultValue) {
        if (value.isEmpty()) return defaultValue;
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        throw new IllegalArgumentException("Expected a true or false setting.");
    }

    private void serveFile(HttpExchange exchange, String path) throws IOException {
        String relative = "/".equals(path) ? "index.html" : path.substring(1);
        if (relative.contains("\\") || relative.contains("\0")
                || !(relative.equals("index.html") || relative.startsWith("assets/"))) {
            send(exchange, 404, "text/plain; charset=utf-8", "Not found.");
            return;
        }
        File file = new File(webRoot, relative).getCanonicalFile();
        File assetsRoot = new File(webRoot, "assets").getCanonicalFile();
        if (!file.toPath().startsWith(webRoot.toPath()) || !file.isFile()
                || (!"index.html".equals(relative) && !file.toPath().startsWith(assetsRoot.toPath()))) {
            send(exchange, 404, "text/plain; charset=utf-8", "Not found.");
            return;
        }
        String name = file.getName().toLowerCase();
        String type = name.endsWith(".html") ? "text/html; charset=utf-8"
                : name.endsWith(".webp") ? "image/webp"
                : name.endsWith(".svg") ? "image/svg+xml"
                : name.endsWith(".css") ? "text/css; charset=utf-8"
                : name.endsWith(".js") ? "text/javascript; charset=utf-8"
                : "application/octet-stream";
        send(exchange, 200, type, Files.readAllBytes(file.toPath()));
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", json);
    }

    private static void send(HttpExchange exchange, int status, String contentType, String text) throws IOException {
        send(exchange, status, contentType, text.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, body.length);
        exchange.getResponseBody().write(body);
    }
}
