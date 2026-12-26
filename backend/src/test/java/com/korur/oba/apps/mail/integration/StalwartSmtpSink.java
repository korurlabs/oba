package com.korur.oba.apps.mail.integration;

// 3. Java SDK
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The world outside: takes the mail the server under test relays and keeps it. An address that starts with
 * "nobody" is refused, as a server does for a mailbox it does not have.
 */
final class StalwartSmtpSink implements AutoCloseable {

    /** One mail that left, with the recipients of its envelope and its whole source. */
    record Delivered(List<String> recipients, String source) {
    }

    private final ServerSocket server;
    private final List<Delivered> delivered = new CopyOnWriteArrayList<>();

    StalwartSmtpSink() throws IOException {
        server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        Thread.ofVirtual().start(this::accept);
    }

    int port() {
        return server.getLocalPort();
    }

    List<Delivered> delivered() {
        return delivered;
    }

    @Override
    public void close() throws IOException {
        server.close();
    }

    private void accept() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept();
                 BufferedReader input = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                         StandardCharsets.UTF_8))) {
                talk(input, socket.getOutputStream());
            } catch (IOException exception) {
                if (!server.isClosed()) {
                    throw new IllegalStateException("The receiving side of the test failed", exception);
                }
            }
        }
    }

    private void talk(BufferedReader input, OutputStream output) throws IOException {
        List<String> recipients = new ArrayList<>();
        reply(output, "220 sink.example ESMTP");
        String line = input.readLine();
        while (line != null) {
            String command = line.toUpperCase();
            if (command.startsWith("DATA")) {
                reply(output, "354 go on");
                delivered.add(new Delivered(List.copyOf(recipients), readData(input)));
                recipients.clear();
                reply(output, "250 2.0.0 taken");
            } else if (command.startsWith("RCPT TO:<NOBODY")) {
                reply(output, "550 5.1.1 no such mailbox here");
            } else if (command.startsWith("RCPT")) {
                recipients.add(line.substring(line.indexOf('<') + 1, line.indexOf('>')));
                reply(output, "250 2.1.5 ok");
            } else if (command.startsWith("QUIT")) {
                reply(output, "221 bye");
                return;
            } else {
                reply(output, "250 ok");
            }
            line = input.readLine();
        }
    }

    private String readData(BufferedReader input) throws IOException {
        StringBuilder source = new StringBuilder();
        String line = input.readLine();
        while (line != null && !line.equals(".")) {
            source.append(line).append('\n');
            line = input.readLine();
        }
        return source.toString();
    }

    private void reply(OutputStream output, String line) throws IOException {
        output.write((line + "\r\n").getBytes(StandardCharsets.UTF_8));
        output.flush();
    }
}
