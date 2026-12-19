package com.korur.oba.support;

// 2. Third-party
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

// 3. Java SDK
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stands in for the Euro Office editor server's file cache inside the cluster during integration tests:
 * it answers the edited files a test registered by path, and 404 for anything else. Started once per JVM
 * on a free loopback port; the integration properties point the editor's internal address at it.
 */
public final class EuroOfficeFileServerStub {

    private static final Map<String, byte[]> FILES = new ConcurrentHashMap<>();
    private static final HttpServer SERVER = start();

    private EuroOfficeFileServerStub() {
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", EuroOfficeFileServerStub::answer);
            server.setExecutor(null);
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void answer(HttpExchange exchange) throws IOException {
        byte[] file = FILES.get(exchange.getRequestURI().getPath());
        if (file == null) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, file.length);
        try (OutputStream body = exchange.getResponseBody()) {
            body.write(file);
        }
    }

    /**
     * The internal address of the stub, as the editor's internal-url.
     *
     * @return the base URL, without a trailing slash
     */
    public static String url() {
        return "http://127.0.0.1:" + SERVER.getAddress().getPort();
    }

    /**
     * Serves an edited file under a path of the editor's file cache.
     *
     * @param path the path inside the cluster, such as /cache/files/k/output.docx
     * @param file the bytes to answer
     */
    public static void serve(String path, byte[] file) {
        FILES.put(path, file);
    }
}
