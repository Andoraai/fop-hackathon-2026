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

// Seat requests made by passengers on posted rides, persisted as
// tab-separated text records so the rider can review them later.
public class SeatRequestStore {
    private static final int MAX_REQUESTS = 10000;
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    // One immutable seat request.
    public static final class SeatRequest {
        private final long id;
        private final long rideId;
        private final String passenger;
        private final String driver;
        private final String message;
        private final String timestamp;

        SeatRequest(long id, long rideId, String passenger, String driver, String message, String timestamp) {
            this.id = id;
            this.rideId = rideId;
            this.passenger = passenger;
            this.driver = driver;
            this.message = message;
            this.timestamp = timestamp;
        }

        public long getId() { return id; }
        public long getRideId() { return rideId; }
        public String getPassenger() { return passenger; }
        public String getDriver() { return driver; }
        public String getMessage() { return message; }
        public String getTimestamp() { return timestamp; }
    }

    private final File file;
    private final SeatRequest[] records = new SeatRequest[MAX_REQUESTS];
    private int count;
    private long nextId = 1;

    public SeatRequestStore(File file) throws IOException {
        this.file = file;
        load();
    }

    public synchronized SeatRequest add(long rideId, String passenger, String driver, String message)
            throws IOException, InvalidRequestException {
        if (count == MAX_REQUESTS) throw new InvalidRequestException("Seat request storage is full.");
        SeatRequest request = new SeatRequest(nextId, rideId, passenger, driver, message,
                LocalDateTime.now().format(TIME_FORMAT));
        records[count++] = request;
        append(request);
        nextId++;
        return request;
    }

    // Requests aimed at rides owned by this driver, newest last.
    public synchronized SeatRequest[] getForDriver(String driver) {
        SeatRequest[] matches = new SeatRequest[count];
        int matchesCount = 0;
        for (int index = 0; index < count; index++) {
            if (records[index].getDriver().equals(driver)) matches[matchesCount++] = records[index];
        }
        SeatRequest[] copy = new SeatRequest[matchesCount];
        for (int index = 0; index < matchesCount; index++) copy[index] = matches[index];
        return copy;
    }

    // Every stored request, used for profile statistics.
    public synchronized SeatRequest[] getAll() {
        SeatRequest[] copy = new SeatRequest[count];
        for (int index = 0; index < count; index++) copy[index] = records[index];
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
                if (count == MAX_REQUESTS) {
                    throw new IOException("Seat request file exceeds the supported number of records.");
                }
                try {
                    records[count++] = fromRecord(line);
                    nextId = Math.max(nextId, records[count - 1].getId() + 1);
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid seat request data on line " + lineNumber + ".", exception);
                }
            }
        }
    }

    private SeatRequest fromRecord(String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length != 6) throw new IllegalArgumentException("Invalid field count.");
        long id = Long.parseLong(fields[0]);
        long rideId = Long.parseLong(fields[1]);
        String passenger = decode(fields[2]);
        String driver = decode(fields[3]);
        String message = decode(fields[4]);
        String timestamp = decode(fields[5]);
        if (passenger.isEmpty() || driver.isEmpty()) throw new IllegalArgumentException("Missing user.");
        return new SeatRequest(id, rideId, passenger, driver, message, timestamp);
    }

    private void append(SeatRequest request) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the seat requests folder.");
        }
        String[] fields = {
            Long.toString(request.getId()),
            Long.toString(request.getRideId()),
            request.getPassenger(),
            request.getDriver(),
            request.getMessage(),
            request.getTimestamp()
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
