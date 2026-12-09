import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

// Stores local account notifications in one text file per recipient.
public final class NotificationStore {
    private static final int MAX_NOTIFICATIONS = 500;
    private final File directory;

    public static final class Notification {
        final String type;
        final String senderMatric;
        final String senderName;
        final String context;
        final long sentAt;
        boolean read;

        Notification(String type, String senderMatric, String senderName, String context, long sentAt,
                boolean read) {
            this.type = type;
            this.senderMatric = senderMatric;
            this.senderName = senderName;
            this.context = context;
            this.sentAt = sentAt;
            this.read = read;
        }
    }

    public NotificationStore(File directory) throws IOException {
        if (directory == null) throw new IllegalArgumentException("The notifications folder must not be null.");
        this.directory = directory;
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create the notifications folder.");
        }
        if (!directory.isDirectory()) throw new IOException("The notifications path is not a folder.");
    }

    public synchronized Notification[] getFor(String recipientMatric) throws IOException, InvalidRequestException {
        validateMatric(recipientMatric);
        File file = notificationFile(recipientMatric);
        if (!file.isFile()) return new Notification[0];

        Notification[] records = new Notification[MAX_NOTIFICATIONS];
        int count = 0;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (count == MAX_NOTIFICATIONS) {
                    System.err.println("Ignoring notifications beyond the supported limit for " + recipientMatric + ".");
                    break;
                }
                try {
                    records[count++] = parse(line);
                } catch (IllegalArgumentException exception) {
                    System.err.println("Skipping a damaged notification in " + file.getName() + ".");
                }
            }
        }
        Notification[] result = new Notification[count];
        System.arraycopy(records, 0, result, 0, count);
        return result;
    }

    public synchronized Notification add(String recipientMatric, String type, String senderMatric,
            String senderName, String context) throws IOException, InvalidRequestException {
        validateMatric(recipientMatric);
        validateMatric(senderMatric);
        if (!"message".equals(type) && !"request".equals(type) && !"approved".equals(type)
                && !"declined".equals(type) && !"seat".equals(type)) {
            throw new InvalidRequestException("Choose a supported notification type.");
        }
        Notification[] existing = getFor(recipientMatric);
        if (existing.length == MAX_NOTIFICATIONS) {
            throw new InvalidRequestException("Notification storage is full.");
        }
        Notification notification = new Notification(type, senderMatric, senderName,
                context == null ? "" : context, System.currentTimeMillis(), false);
        String record = serialize(notification) + System.lineSeparator();
        try (FileOutputStream output = new FileOutputStream(notificationFile(recipientMatric), true)) {
            output.write(record.getBytes(StandardCharsets.UTF_8));
        }
        return notification;
    }

    public synchronized int unreadCount(String recipientMatric) throws IOException, InvalidRequestException {
        Notification[] records = getFor(recipientMatric);
        int count = 0;
        for (Notification notification : records) {
            if (!notification.read) count++;
        }
        return count;
    }

    public synchronized void markAllRead(String recipientMatric) throws IOException, InvalidRequestException {
        Notification[] records = getFor(recipientMatric);
        boolean changed = false;
        for (Notification notification : records) {
            if (!notification.read) {
                notification.read = true;
                changed = true;
            }
        }
        if (!changed) return;

        File target = notificationFile(recipientMatric);
        File temporary = new File(directory, recipientMatric + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            for (Notification notification : records) {
                output.write((serialize(notification) + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
            }
        }
        try {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    private Notification parse(String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length != 6 || (!"true".equals(fields[5]) && !"false".equals(fields[5]))) {
            throw new IllegalArgumentException("Invalid notification record.");
        }
        String type = decode(fields[0]);
        String senderMatric = decode(fields[1]);
        String senderName = decode(fields[2]);
        String context = decode(fields[3]);
        long sentAt = Long.parseLong(fields[4]);
        if ((!type.equals("message") && !type.equals("request") && !type.equals("approved")
                && !type.equals("declined") && !type.equals("seat")) || !AccountStore.isValidMatric(senderMatric)
                || senderName.isEmpty() || sentAt < 0) {
            throw new IllegalArgumentException("Invalid notification record.");
        }
        return new Notification(type, senderMatric, senderName, context, sentAt,
                Boolean.parseBoolean(fields[5]));
    }

    private String serialize(Notification notification) throws IOException {
        return encode(notification.type) + "\t" + encode(notification.senderMatric) + "\t"
                + encode(notification.senderName) + "\t" + encode(notification.context) + "\t"
                + notification.sentAt + "\t" + notification.read;
    }

    private File notificationFile(String matric) {
        return new File(directory, matric + ".txt");
    }

    private static void validateMatric(String matric) throws InvalidRequestException {
        if (!AccountStore.isValidMatric(matric)) {
            throw new InvalidRequestException("Matric number must be exactly 8 digits.");
        }
    }

    private static String encode(String value) throws IOException {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IOException("UTF-8 is not available.", exception);
        }
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IllegalArgumentException("UTF-8 is not available.", exception);
        }
    }
}
