import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

// In-app notifications: when a passenger requests a seat the rider receives a
// "seat" notification; when a chat message arrives the recipient receives a
// "message" notification. Persisted as tab-separated text records.
public class NotificationStore {
    private static final int MAX_NOTIFICATIONS = 20000;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // One immutable notification. context1/context2 carry the type-specific data:
    // "seat"    -> context1 = passenger name, context2 = ride id
    // "message" -> context1 = sender name
    public static final class Notification {
        private final long id;
        private final String type;
        private final String recipient;
        private final String context1;
        private final String context2;
        private final String timestamp;
        private boolean read;

        Notification(long id, String type, String recipient, String context1, String context2,
                String timestamp, boolean read) {
            this.id = id;
            this.type = type;
            this.recipient = recipient;
            this.context1 = context1;
            this.context2 = context2;
            this.timestamp = timestamp;
            this.read = read;
        }

        public long getId() { return id; }
        public String getType() { return type; }
        public String getRecipient() { return recipient; }
        public String getContext1() { return context1; }
        public String getContext2() { return context2; }
        public String getTimestamp() { return timestamp; }
        public boolean isRead() { return read; }
        void markRead() { read = true; }
    }

    private final File file;
    private final Notification[] records = new Notification[MAX_NOTIFICATIONS];
    private int count;
    private long nextId = 1;

    public NotificationStore(File file) throws IOException {
        this.file = file;
        load();
    }

    public synchronized Notification add(String type, String recipient, String context1, String context2)
            throws IOException, InvalidRequestException {
        if (count == MAX_NOTIFICATIONS) throw new InvalidRequestException("Notification storage is full.");
        Notification notification = new Notification(nextId, type, recipient, context1, context2,
                LocalDateTime.now().format(TIME_FORMAT), false);
        records[count++] = notification;
        append(notification);
        nextId++;
        return notification;
    }

    public synchronized Notification[] getFor(String recipient) {
        Notification[] matches = new Notification[count];
        int matchesCount = 0;
        for (int index = 0; index < count; index++) {
            if (records[index].getRecipient().equals(recipient)) matches[matchesCount++] = records[index];
        }
        Notification[] copy = new Notification[matchesCount];
        for (int index = 0; index < matchesCount; index++) copy[index] = matches[index];
        return copy;
    }

    public synchronized int unreadCount(String recipient) {
        int total = 0;
        for (int index = 0; index < count; index++) {
            if (records[index].getRecipient().equals(recipient) && !records[index].isRead()) total++;
        }
        return total;
    }

    // Marks every notification for this user as read and rewrites the file.
    public synchronized void markAllRead(String recipient) throws IOException {
        boolean changed = false;
        for (int index = 0; index < count; index++) {
            if (records[index].getRecipient().equals(recipient) && !records[index].isRead()) {
                records[index].markRead();
                changed = true;
            }
        }
        if (changed) rewrite();
    }

    private void load() throws IOException {
        if (!file.isFile()) return;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (count == MAX_NOTIFICATIONS) {
                    throw new IOException("Notification file exceeds the supported number of records.");
                }
                try {
                    records[count++] = fromRecord(line);
                    nextId = Math.max(nextId, records[count - 1].getId() + 1);
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid notification data on line " + lineNumber + ".", exception);
                }
            }
        }
    }

    private Notification fromRecord(String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length != 7) throw new IllegalArgumentException("Invalid field count.");
        long id = Long.parseLong(fields[0]);
        String type = decode(fields[1]);
        String recipient = decode(fields[2]);
        String context1 = decode(fields[3]);
        String context2 = decode(fields[4]);
        String timestamp = decode(fields[5]);
        if (!"true".equals(fields[6]) && !"false".equals(fields[6])) {
            throw new IllegalArgumentException("Invalid read flag.");
        }
        boolean read = Boolean.parseBoolean(fields[6]);
        if (recipient.isEmpty()) throw new IllegalArgumentException("Missing recipient.");
        return new Notification(id, type, recipient, context1, context2, timestamp, read);
    }

    private void append(Notification notification) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the notifications folder.");
        }
        writeRecord(notification);
    }

    // Rewrites the whole file so the updated read flags are stored.
    private void rewrite() throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the notifications folder.");
        }
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8))) {
            for (int index = 0; index < count; index++) {
                writeRecord(records[index], writer);
                writer.newLine();
            }
        }
    }

    private void writeRecord(Notification notification) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8))) {
            writeRecord(notification, writer);
            writer.newLine();
        }
    }

    private void writeRecord(Notification notification, BufferedWriter writer) throws IOException {
        String[] fields = {
            Long.toString(notification.getId()),
            notification.getType(),
            notification.getRecipient(),
            notification.getContext1(),
            notification.getContext2(),
            notification.getTimestamp(),
            Boolean.toString(notification.isRead())
        };
        // Encode each field so separators or line breaks cannot corrupt the text-file records.
        for (int index = 0; index < fields.length; index++) {
            if (index > 0) writer.write('\t');
            writer.write(URLEncoder.encode(fields[index], StandardCharsets.UTF_8));
        }
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
