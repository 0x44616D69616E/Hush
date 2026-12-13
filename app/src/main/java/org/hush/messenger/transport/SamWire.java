package org.hush.messenger.transport;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.TimeUnit;

public final class SamWire {
    static final int LIMIT = 8192;
    private SamWire() {}
    public static void send(OutputStream out, String command) throws IOException {
        if (command.length() > LIMIT || !command.matches("[ -~]+")) throw new IOException("Invalid command");
        out.write((command + "\n").getBytes(StandardCharsets.US_ASCII)); out.flush();
    }
    public static String line(Socket socket, int timeoutMs) throws IOException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        InputStream in = socket.getInputStream();
        while (true) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new java.net.SocketTimeoutException("Reply deadline exceeded");
            socket.setSoTimeout((int)Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
            int c = in.read();
            if (c < 0) throw new EOFException("Connection closed");
            if (c == '\n') return new String(b.toByteArray(), StandardCharsets.US_ASCII);
            if (c < 32 || c > 126 || b.size() >= LIMIT) throw new IOException("Invalid SAM line");
            b.write(c);
        }
    }
    public static Map<String,String> parse(String line, String prefix) throws IOException {
        if (!line.startsWith(prefix + " ")) throw new IOException("Unexpected SAM response");
        Map<String,String> values = new HashMap<>();
        int i = prefix.length()+1;
        while (i < line.length()) {
            while (i < line.length() && line.charAt(i) == ' ') i++;
            if (i == line.length()) break;
            int start = i;
            while (i < line.length() && line.charAt(i) != '=' && line.charAt(i) != ' ') i++;
            if (i == line.length() || line.charAt(i) != '=' || i == start) throw new IOException("Malformed SAM field");
            String key = line.substring(start,i++);
            StringBuilder v = new StringBuilder();
            if (i < line.length() && line.charAt(i) == '"') {
                i++; boolean ended = false;
                while (i < line.length()) {
                    char c = line.charAt(i++);
                    if (c == '"') { ended = true; break; }
                    if (c == '\\') { if (i == line.length()) throw new IOException("Invalid escape"); c = line.charAt(i++); }
                    v.append(c);
                }
                if (!ended || (i < line.length() && line.charAt(i) != ' ')) throw new IOException("Malformed quoted field");
            } else {
                while (i < line.length() && line.charAt(i) != ' ') v.append(line.charAt(i++));
            }
            if (values.put(key,v.toString()) != null) throw new IOException("Duplicate SAM field");
        }
        return values;
    }
    static Map<String,String> ok(String line, String prefix) throws IOException {
        Map<String,String> fields = parse(line,prefix);
        if (!"OK".equals(fields.get("RESULT"))) throw new IOException("SAM request rejected");
        return fields;
    }
    public static boolean publicDestination(String s) {
        if (s == null || s.length() < 516 || s.length() > 2048 || !s.matches("[A-Za-z0-9~\\-]+={0,2}")) return false;
        try {
            byte[] data=Base64.getDecoder().decode(s.replace('-','+').replace('~','/'));
            return data.length >= 387 && data.length == 387 + ((data[385]&255)<<8) + (data[386]&255);
        } catch (IllegalArgumentException e) { return false; }
    }
    public static boolean target(String s) {
        return s != null && (s.matches("[a-z2-7]{52}\\.b32\\.i2p") || publicDestination(s));
    }
}
