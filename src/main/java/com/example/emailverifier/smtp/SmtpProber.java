package com.example.emailverifier.smtp;

import com.example.emailverifier.model.VerifierConfig;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SmtpProber {
    private final VerifierConfig config;

    public SmtpProber(VerifierConfig config) {
        this.config = config;
    }

    /**
     * Probes the given mail servers in order for the target email address.
     * Also performs catch-all detection by probing a fake address in the same
     * session if detectCatchAll is true.
     * Returns null if no server could be reached.
     */
    public ProbeResult probe(List<String> mailServers, String email, String domain, boolean detectCatchAll) {
        for (String host : mailServers) {
            ProbeResult result = probeHost(host, email, domain, detectCatchAll);
            if (result != null) {
                return result;
            }
        }
        return null;
    }

    private ProbeResult probeHost(String host, String email, String domain, boolean detectCatchAll) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, config.getPort()), config.getConnectTimeoutMs());
            socket.setSoTimeout(config.getReadTimeoutMs());

            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

            // 1. Read greeting
            SmtpReply greeting = readReply(reader);
            if (greeting == null || !greeting.isPositive()) {
                return null;
            }

            // 2. Send EHLO, fall back to HELO if rejected
            String heloHost = config.getHeloHost() != null ? config.getHeloHost() : "localhost";
            SmtpReply ehloReply = sendCommand(reader, writer, "EHLO " + heloHost);
            if (ehloReply == null || !ehloReply.isPositive()) {
                ehloReply = sendCommand(reader, writer, "HELO " + heloHost);
                if (ehloReply == null || !ehloReply.isPositive()) {
                    sendQuit(writer);
                    return null;
                }
            }

            // 3. MAIL FROM
            String mailFrom = config.getMailFrom() != null ? config.getMailFrom() : "probe@localhost";
            SmtpReply mailFromReply = sendCommand(reader, writer, "MAIL FROM:<" + mailFrom + ">");
            if (mailFromReply == null || !mailFromReply.isPositive()) {
                sendQuit(writer);
                return null;
            }

            // 4. RCPT TO — this is the answer
            SmtpReply rcptReply = sendCommand(reader, writer, "RCPT TO:<" + email + ">");

            // 5. Catch-all detection: probe a fake address in the same session if requested
            boolean catchAll = false;
            if (detectCatchAll) {
                String fakeEmail = "no-such-" + UUID.randomUUID() + "@" + domain;
                SmtpReply fakeReply = sendCommand(reader, writer, "RCPT TO:<" + fakeEmail + ">");
                catchAll = fakeReply != null && fakeReply.isPositive();
            }

            // 6. QUIT — never send DATA
            sendQuit(writer);

            return new ProbeResult(rcptReply, catchAll);

        } catch (IOException e) {
            // Connection failed, try next MX
            return null;
        }
    }

    private SmtpReply sendCommand(BufferedReader reader, BufferedWriter writer, String command) throws IOException {
        writer.write(command + "\r\n");
        writer.flush();
        return readReply(reader);
    }

    private void sendQuit(BufferedWriter writer) {
        try {
            writer.write("QUIT\r\n");
            writer.flush();
        } catch (IOException ignored) {
            // Best-effort quit
        }
    }

    /**
     * Reads an SMTP reply (possibly multi-line).
     * Lines ending with "CODE-..." continue; a line with "CODE ..." is the final
     * line.
     */
    SmtpReply readReply(BufferedReader reader) throws IOException {
        List<String> lines = new ArrayList<>();
        int code = -1;

        while (true) {
            String line = reader.readLine();
            if (line == null) {
                return lines.isEmpty() ? null : new SmtpReply(code, lines);
            }
            lines.add(line);

            if (line.length() < 3) {
                return new SmtpReply(-1, lines);
            }

            try {
                code = Integer.parseInt(line.substring(0, 3));
            } catch (NumberFormatException e) {
                return new SmtpReply(-1, lines);
            }

            // If 4th char is a space (or line is exactly 3 chars), this is the last line
            if (line.length() == 3 || line.charAt(3) == ' ') {
                break;
            }
            // Otherwise line.charAt(3) == '-', more lines follow
        }

        return new SmtpReply(code, lines);
    }
}
