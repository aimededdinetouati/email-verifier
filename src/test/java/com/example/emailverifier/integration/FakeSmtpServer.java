package com.example.emailverifier.integration;

import com.example.emailverifier.*;
import com.example.emailverifier.model.*;
import com.example.emailverifier.dns.*;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A hand-rolled fake SMTP server for integration tests.
 *
 * Accepts a single connection, plays a scripted SMTP conversation,
 * and records all commands received from the client.
 *
 * Usage:
 * <pre>
 *   var server = new FakeSmtpServer(Map.of(
 *       "RCPT TO:<user@test.com>", "250 OK",
 *       "RCPT TO:DEFAULT",        "550 No such user"
 *   ));
 *   server.start();
 *   // ... run verifier against localhost:server.getPort() ...
 *   server.stop();
 *   List<String> commands = server.getReceivedCommands();
 * </pre>
 *
 * The server responds to commands as follows:
 * - Greeting: always "220 fake.smtp ESMTP"
 * - EHLO: "250 fake.smtp"
 * - MAIL FROM: "250 OK"
 * - RCPT TO: looks up the exact command in rcptResponses, falls back to
 *            a default response keyed as "RCPT TO:DEFAULT"
 * - QUIT: "221 Bye"
 */
class FakeSmtpServer {

    private final Map<String, String> rcptResponses;
    private final CopyOnWriteArrayList<String> receivedCommands = new CopyOnWriteArrayList<>();
    private ServerSocket serverSocket;
    private Thread serverThread;
    private volatile boolean running;

    /**
     * @param rcptResponses mapping from exact "RCPT TO:<addr>" command to
     *                      the response line. Use key "RCPT TO:DEFAULT" for
     *                      a fallback response to any unmatched RCPT TO.
     */
    FakeSmtpServer(Map<String, String> rcptResponses) {
        this.rcptResponses = rcptResponses;
    }

    void start() throws IOException {
        serverSocket = new ServerSocket(0); // random free port
        running = true;
        serverThread = new Thread(this::acceptLoop, "FakeSmtpServer");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    void stop() {
        running = false;
        try {
            if (serverSocket != null) serverSocket.close();
        } catch (IOException ignored) {}
        if (serverThread != null) {
            try { serverThread.join(2000); } catch (InterruptedException ignored) {}
        }
    }

    int getPort() {
        return serverSocket.getLocalPort();
    }

    List<String> getReceivedCommands() {
        return Collections.unmodifiableList(new ArrayList<>(receivedCommands));
    }

    private void acceptLoop() {
        while (running) {
            try (Socket client = serverSocket.accept()) {
                handleClient(client);
            } catch (IOException e) {
                if (running) {
                    // unexpected error
                    e.printStackTrace();
                }
                // else server was stopped — normal
            }
        }
    }

    private void handleClient(Socket client) throws IOException {
        client.setSoTimeout(5000);
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(client.getOutputStream(), StandardCharsets.UTF_8));

        // Send greeting
        writeLine(writer, "220 fake.smtp ESMTP");

        String line;
        while ((line = reader.readLine()) != null) {
            receivedCommands.add(line);

            String upper = line.toUpperCase();
            if (upper.startsWith("EHLO") || upper.startsWith("HELO")) {
                writeLine(writer, "250 fake.smtp");
            } else if (upper.startsWith("MAIL FROM:")) {
                writeLine(writer, "250 OK");
            } else if (upper.startsWith("RCPT TO:")) {
                String response = rcptResponses.get(line);
                if (response == null) {
                    // Try default
                    response = rcptResponses.getOrDefault("RCPT TO:DEFAULT", "550 No such user");
                }
                writeLine(writer, response);
            } else if (upper.startsWith("QUIT")) {
                writeLine(writer, "221 Bye");
                break;
            } else {
                writeLine(writer, "500 Unrecognized command");
            }
        }
    }

    private void writeLine(BufferedWriter writer, String line) throws IOException {
        writer.write(line + "\r\n");
        writer.flush();
    }
}
