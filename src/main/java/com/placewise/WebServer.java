package com.placewise;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The browser version: a small web server from the JDK, on this computer only (localhost).
 * Addresses under /api/ are answered by WebRoutes with JSON; every other address is a file of the page.
 * No executor is set, so requests are handled one at a time: two clicks can never change data at once.
 */
public class WebServer {

    /** html, css, js or woff2 files, in the web folder or one sub-folder; lower-case letters, digits, dashes. */
    private static final String SAFE_PATH = "/([a-z0-9-]+/)?[a-z0-9-]+\\.(html|css|js|woff2)";

    private final HttpServer server;
    private final WebRoutes routes;
    private final PrintStream log;

    public WebServer(PlacementManager manager, int port, PrintStream log) {
        try {
            this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot start the web server on port " + port + " (" + e.getMessage()
                    + "). Another program may be using it: try --port 8081", e);
        }
        this.routes = new WebRoutes(manager);
        this.log = log;
        server.createContext("/api/", new ApiHandler());   // everything under /api/ is data
        server.createContext("/", new FileHandler());      // everything else is a file of the page
        server.setExecutor(null);                          // null = one request at a time
    }

    /** Starts the server and stops it when Enter is pressed in the terminal. */
    public static void runUntilEnter(PlacementManager manager, int port, InputStream in, PrintStream out) {
        WebServer web = new WebServer(manager, port, out);
        web.start();
        out.println("PlaceWise web version: open http://localhost:" + web.port() + "/ in a browser.");
        out.println("Press Enter here to stop it (the terminal version still works without --web).");
        try {
            int c = in.read();
            while (c != -1 && c != '\n') {
                c = in.read();
            }
        } catch (IOException e) {
            // the terminal is gone: stop the server
        } finally {
            web.stop();
        }
        out.println("Web server stopped.");
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    /** Answers every request under /api/. */
    private class ApiHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String method = exchange.getRequestMethod();
            String route = method + " " + exchange.getRequestURI().getPath();
            // a POST changes data, so it must carry the page's own header: another web site cannot add it
            if (method.equals("POST") && !"1".equals(exchange.getRequestHeaders().getFirst("X-PlaceWise"))) {
                sendJson(exchange, 403, error("This request did not come from the PlaceWise page", new ArrayList<>()));
                return;
            }
            try {
                String input = exchange.getRequestURI().getRawQuery();
                if (method.equals("POST")) {
                    input = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                }
                Object answer = routes.handle(route, Form.parse(input));
                if (answer == null) {
                    sendJson(exchange, 404, error("No such API call: " + route, new ArrayList<>()));
                } else {
                    sendJson(exchange, 200, answer);
                }
            } catch (PlaceWiseException e) {
                sendJson(exchange, 400, error(e.getMessage(), e.getProblems())); // a problem the user can fix
            } catch (IllegalArgumentException e) {
                sendJson(exchange, 400, error(e.getMessage(), new ArrayList<>()));
            } catch (RuntimeException e) {
                log.println("Unexpected problem in " + route + ": " + e);
                sendJson(exchange, 500, error("Unexpected problem (" + e.getClass().getSimpleName() + "): "
                        + e.getMessage(), new ArrayList<>()));
            }
        }
    }

    /** Sends the page's own files from inside the jar; any other path gets "Not found". */
    private static class FileHandler implements HttpHandler {

        @Override
        public void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) {
                path = "/index.html";
            }
            if (!exchange.getRequestMethod().equals("GET") || !path.matches(SAFE_PATH)) {
                notFound(exchange);
                return;
            }
            try (InputStream file = WebServer.class.getResourceAsStream("/web" + path)) {
                if (file == null) {
                    notFound(exchange);
                    return;
                }
                send(exchange, 200, contentType(path), file.readAllBytes());
            }
        }

        private static String contentType(String path) {
            if (path.endsWith(".html")) {
                return "text/html; charset=utf-8";
            }
            if (path.endsWith(".css")) {
                return "text/css; charset=utf-8";
            }
            if (path.endsWith(".js")) {
                return "text/javascript; charset=utf-8";
            }
            return "font/woff2";
        }

        private static void notFound(HttpExchange exchange) throws IOException {
            send(exchange, 404, "text/plain; charset=utf-8", "Not found".getBytes(StandardCharsets.UTF_8));
        }
    }

    private static Map<String, Object> error(String message, List<String> problems) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("error", message);
        json.put("problems", problems);
        return json;
    }

    private static void sendJson(HttpExchange exchange, int status, Object answer) throws IOException {
        send(exchange, status, "application/json; charset=utf-8", Json.write(answer).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange exchange, int status, String contentType, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store"); // always show the latest data and files
        int length = body.length;
        if (length == 0) {
            length = -1; // -1 means "no body"
        }
        exchange.sendResponseHeaders(status, length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
