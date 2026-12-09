import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

// Stores one append-only text file per pair of accounts.
public final class MessageStore {
    private static final int MAX_MESSAGES = 1000;
    private final File directory;

    public static final class Message {
        final String senderMatric;
        final String text;
        final long sentAt;
        final int index;

        Message(String senderMatric, String text, long sentAt, int index) {
            this.senderMatric = senderMatric;
            this.text = text;
            this.sentAt = sentAt;
            this.index = index;
        }
    }

    public MessageStore(File directory) throws IOException {
        if (directory == null) throw new IllegalArgumentException("The messages folder must not be null.");
        this.directory = directory;
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Could not create the messages folder.");
    }

    public synchronized Message[] read(String firstMatric, String secondMatric)
            throws IOException, InvalidRequestException {
        validatePair(firstMatric, secondMatric);
        File file = conversationFile(firstMatric, secondMatric);
        if (!file.isFile()) return new Message[0];

        Message[] messages = new Message[MAX_MESSAGES];
        int count = 0;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    String[] fields = line.split("\t", -1);
                    if (fields.length != 3 || (!fields[0].equals(firstMatric) && !fields[0].equals(secondMatric))) {
                        throw new IllegalArgumentException("Invalid message record.");
                    }
                    long sentAt = Long.parseLong(fields[1]);
                    String text = URLDecoder.decode(fields[2], StandardCharsets.UTF_8.name());
                    if (sentAt < 0 || text.isEmpty() || text.length() > 1000 || count == MAX_MESSAGES) {
                        throw new IllegalArgumentException("Invalid message record.");
                    }
                    messages[count] = new Message(fields[0], text, sentAt, count + 1);
                    count++;
                } catch (IllegalArgumentException | java.io.UnsupportedEncodingException exception) {
                    System.err.println("Skipping a damaged message in " + file.getName() + ".");
                }
            }
        }
        Message[] result = new Message[count];
        System.arraycopy(messages, 0, result, 0, count);
        return result;
    }

    public synchronized void markRead(String readerMatric, String otherMatric)
            throws IOException, InvalidRequestException {
        Message[] conversation = read(readerMatric, otherMatric);
        if (conversation.length > 0) writeLastReadIndex(readerMatric, otherMatric, conversation.length);
    }

    public synchronized int unreadCount(String readerMatric, String otherMatric)
            throws IOException, InvalidRequestException {
        Message[] conversation = read(readerMatric, otherMatric);
        int lastReadIndex = readLastReadIndex(readerMatric, otherMatric);
        int unread = 0;
        for (Message message : conversation) {
            if (message.index > lastReadIndex && !readerMatric.equals(message.senderMatric)) unread++;
        }
        return unread;
    }

    public synchronized Message send(String senderMatric, String recipientMatric, String rawText)
            throws IOException, InvalidRequestException {
        validatePair(senderMatric, recipientMatric);
        String text = rawText == null ? "" : rawText.trim();
        if (text.isEmpty()) throw new InvalidRequestException("Message cannot be empty.");
        if (text.length() > 1000) throw new InvalidRequestException("Message is too long.");
        for (int index = 0; index < text.length(); index++) {
            if (Character.isISOControl(text.charAt(index))) {
                throw new InvalidRequestException("Message contains unsupported characters.");
            }
        }
        Message[] existing = read(senderMatric, recipientMatric);
        if (existing.length >= MAX_MESSAGES) {
            throw new InvalidRequestException("This conversation has reached its message limit.");
        }

        long sentAt = System.currentTimeMillis();
        String line;
        try {
            line = senderMatric + "\t" + sentAt + "\t"
                    + URLEncoder.encode(text, StandardCharsets.UTF_8.name()) + System.lineSeparator();
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IOException("UTF-8 is not available.", exception);
        }
        try (FileOutputStream output = new FileOutputStream(conversationFile(senderMatric, recipientMatric), true)) {
            output.write(line.getBytes(StandardCharsets.UTF_8));
        }
        return new Message(senderMatric, text, sentAt, existing.length + 1);
    }

    private int readLastReadIndex(String readerMatric, String otherMatric)
            throws IOException, InvalidRequestException {
        validatePair(readerMatric, otherMatric);
        File marker = readMarkerFile(readerMatric, otherMatric);
        if (!marker.isFile()) return 0;
        try (BufferedReader input = new BufferedReader(
                new InputStreamReader(new FileInputStream(marker), StandardCharsets.UTF_8))) {
            String value = input.readLine();
            if (value == null || input.readLine() != null) throw new IOException("The message read marker is malformed.");
            try {
                int index = Integer.parseInt(value);
                if (index < 0) throw new NumberFormatException("Negative message index.");
                return index;
            } catch (NumberFormatException exception) {
                throw new IOException("The message read marker is malformed.", exception);
            }
        }
    }

    private void writeLastReadIndex(String readerMatric, String otherMatric, int index)
            throws IOException, InvalidRequestException {
        validatePair(readerMatric, otherMatric);
        try (FileOutputStream output = new FileOutputStream(readMarkerFile(readerMatric, otherMatric), false)) {
            output.write((index + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
        }
    }

    private File conversationFile(String firstMatric, String secondMatric) {
        String first = firstMatric.compareTo(secondMatric) < 0 ? firstMatric : secondMatric;
        String second = first.equals(firstMatric) ? secondMatric : firstMatric;
        return new File(directory, first + "-" + second + ".txt");
    }

    private File readMarkerFile(String readerMatric, String otherMatric) {
        String first = readerMatric.compareTo(otherMatric) < 0 ? readerMatric : otherMatric;
        String second = first.equals(readerMatric) ? otherMatric : readerMatric;
        return new File(directory, first + "-" + second + "-" + readerMatric + "-read.txt");
    }

    private static void validatePair(String firstMatric, String secondMatric) throws InvalidRequestException {
        if (!AccountStore.isValidMatric(firstMatric) || !AccountStore.isValidMatric(secondMatric)) {
            throw new InvalidRequestException("Matric number must be exactly 8 digits.");
        }
        if (firstMatric.equals(secondMatric)) throw new InvalidRequestException("You cannot message yourself.");
    }
}
