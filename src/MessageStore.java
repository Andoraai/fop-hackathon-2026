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

// Chat messages between passengers and riders, persisted as tab-separated
// text records so conversations survive a restart.
public class MessageStore {
    private static final int MAX_MESSAGES = 20000;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // One immutable chat message.
    public static final class Message {
        private final long id;
        private final long rideId;
        private final String sender;
        private final String recipient;
        private final String text;
        private final String timestamp;

        Message(long id, long rideId, String sender, String recipient, String text, String timestamp) {
            this.id = id;
            this.rideId = rideId;
            this.sender = sender;
            this.recipient = recipient;
            this.text = text;
            this.timestamp = timestamp;
        }

        public long getId() { return id; }
        public long getRideId() { return rideId; }
        public String getSender() { return sender; }
        public String getRecipient() { return recipient; }
        public String getText() { return text; }
        public String getTimestamp() { return timestamp; }
    }

    private final File file;
    private final Message[] records = new Message[MAX_MESSAGES];
    private int count;
    private long nextId = 1;

    public MessageStore(File file) throws IOException {
        this.file = file;
        load();
    }

    public synchronized Message add(long rideId, String sender, String recipient, String text)
            throws IOException, InvalidRequestException {
        if (count == MAX_MESSAGES) throw new InvalidRequestException("Message storage is full.");
        Message message = new Message(nextId, rideId, sender, recipient, text,
                LocalDateTime.now().format(TIME_FORMAT));
        records[count++] = message;
        append(message);
        nextId++;
        return message;
    }

    // Messages exchanged in both directions between two users, in chronological order.
    public synchronized Message[] getBetween(String userA, String userB) {
        Message[] matches = new Message[count];
        int matchesCount = 0;
        for (int index = 0; index < count; index++) {
            Message message = records[index];
            boolean forward = message.getSender().equals(userA) && message.getRecipient().equals(userB);
            boolean backward = message.getSender().equals(userB) && message.getRecipient().equals(userA);
            if (forward || backward) matches[matchesCount++] = message;
        }
        return trimmed(matches, matchesCount);
    }

    public synchronized int countForRide(long rideId) {
        int total = 0;
        for (int index = 0; index < count; index++) {
            if (records[index].getRideId() == rideId) total++;
        }
        return total;
    }

    public synchronized Message[] getAll() {
        return trimmed(records, count);
    }

    private static Message[] trimmed(Message[] source, int size) {
        Message[] copy = new Message[size];
        for (int index = 0; index < size; index++) copy[index] = source[index];
        return copy;
    }

    private void load() throws IOException {
        if (!file.isFile()) return;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (count == MAX_MESSAGES) {
                    throw new IOException("Message file exceeds the supported number of records.");
                }
                try {
                    records[count++] = fromRecord(line);
                    nextId = Math.max(nextId, records[count - 1].getId() + 1);
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid message data on line " + lineNumber + ".", exception);
                }
            }
        }
    }

    private Message fromRecord(String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length != 6) throw new IllegalArgumentException("Invalid field count.");
        long id = Long.parseLong(fields[0]);
        long rideId = Long.parseLong(fields[1]);
        String sender = decode(fields[2]);
        String recipient = decode(fields[3]);
        String text = decode(fields[4]);
        String timestamp = decode(fields[5]);
        if (sender.isEmpty() || recipient.isEmpty()) throw new IllegalArgumentException("Missing user.");
        return new Message(id, rideId, sender, recipient, text, timestamp);
    }

    private void append(Message message) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the messages folder.");
        }
        String[] fields = {
            Long.toString(message.getId()),
            Long.toString(message.getRideId()),
            message.getSender(),
            message.getRecipient(),
            message.getText(),
            message.getTimestamp()
        };
        // Encode each field so separators or line breaks cannot corrupt the text-file records.
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8))) {
            for (int index = 0; index < fields.length; index++) {
                if (index > 0) writer.write('\t');
                writer.write(URLEncoder.encode(fields[index], StandardCharsets.UTF_8));
            }
            writer.newLine();
        }
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
