import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;

public class RideStore {
    private static final int MAX_RIDES = 5000;
    private final File file;
    private final RidePost[] records = new RidePost[MAX_RIDES];
    private int count;
    private long nextId = 1;

    public RideStore(File file) throws IOException {
        this.file = file;
        load();
    }

    public synchronized RidePost[] getAll() {
        RidePost[] copy = new RidePost[count];
        for (int index = 0; index < count; index++) copy[index] = records[index];
        return copy;
    }

    // Locates a posted ride by id so seat requests can reference it; null when absent.
    public synchronized RidePost findById(long id) {
        for (int index = 0; index < count; index++) {
            if (records[index].getId() == id) return records[index];
        }
        return null;
    }

    public synchronized RidePost add(String vehicle, String pickup, String destination, String date, String time,
            String seatValue, String driver, String driverFaculty, String driverMatric,
            boolean luggage, String note)
            throws IOException, InvalidRequestException {
        String cleanPickup = required(pickup, "Pickup point", 100);
        String cleanDestination = required(destination, "Destination", 100);
        String cleanDate = required(date, "Date", 10);
        String cleanTime = required(time, "Pickup time", 5);
        String cleanDriver = required(driver, "Driver name", 32);
        String cleanFaculty = optional(driverFaculty, 60);
        String cleanMatric = optional(driverMatric, 20);
        String cleanNote = optional(note, 220);

        try {
            LocalDate.parse(cleanDate);
            LocalTime.parse(cleanTime);
        } catch (DateTimeParseException exception) {
            throw new InvalidRequestException("Enter a valid ride date and pickup time.");
        }

        if (count == MAX_RIDES) throw new InvalidRequestException("Ride storage is full.");
        int seats = parseSeats(seatValue);
        RidePost ride;
        if ("car".equals(vehicle)) {
            if (seats < 1 || seats > 4) {
                throw new InvalidRequestException("A car ride must have between 1 and 4 seats.");
            }
            ride = new CarRide(nextId, cleanPickup, cleanDestination, cleanDate, cleanTime,
                    cleanDriver, cleanFaculty, cleanMatric, cleanNote, seats, luggage);
        } else if ("motorcycle".equals(vehicle)) {
            ride = new MotorcycleRide(nextId, cleanPickup, cleanDestination, cleanDate, cleanTime,
                    cleanDriver, cleanFaculty, cleanMatric, cleanNote);
        } else {
            throw new InvalidRequestException("Choose a supported vehicle type.");
        }

        append(ride);
        records[count++] = ride;
        nextId++;
        return ride;
    }

    // Marks a ride closed (no more seat requests) and rewrites the file so the
    // flag survives a restart. Only the ride's own driver may close it.
    public synchronized void close(long id, String requester) throws IOException, InvalidRequestException {
        RidePost ride = findById(id);
        if (ride == null) throw new InvalidRequestException("That ride no longer exists.");
        if (!ride.getDriver().equals(requester)) {
            throw new InvalidRequestException("Only the rider who posted this ride can close it.");
        }
        if (!ride.isClosed()) {
            ride.markClosed();
            rewrite();
        }
    }

    private void load() throws IOException {
        if (!file.isFile()) return;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (count == MAX_RIDES) {
                    throw new IOException("Ride file exceeds the supported number of records.");
                }
                try {
                    RidePost ride = fromRecord(line);
                    records[count++] = ride;
                    nextId = Math.max(nextId, ride.getId() + 1);
                } catch (IllegalArgumentException exception) {
                    throw new IOException("Invalid ride data on line " + lineNumber + ".", exception);
                }
            }
        }
    }

    private RidePost fromRecord(String line) {
        String[] fields = line.split("\t", -1);
        // 10 fields = legacy records before rider faculty/matric; 12 = before
        // the closed flag; 13 = current format.
        if (fields.length != 10 && fields.length != 12 && fields.length != 13) {
            throw new IllegalArgumentException("Invalid field count.");
        }
        long id = Long.parseLong(fields[0]);
        String vehicle = decode(fields[1]);
        String pickup = decode(fields[2]);
        String destination = decode(fields[3]);
        String date = decode(fields[4]);
        String time = decode(fields[5]);
        int seats = Integer.parseInt(fields[6]);
        String driver = decode(fields[7]);
        if (!"true".equals(fields[8]) && !"false".equals(fields[8])) {
            throw new IllegalArgumentException("Invalid luggage flag.");
        }
        boolean luggage = Boolean.parseBoolean(fields[8]);
        String note = decode(fields[9]);
        // Older records carry empty rider identity / closed fields.
        String faculty = fields.length >= 12 ? decode(fields[10]) : "";
        String matric = fields.length >= 12 ? decode(fields[11]) : "";
        boolean closed = fields.length == 13 && "true".equals(fields[12]);

        RidePost ride;
        if ("car".equals(vehicle) && seats >= 1 && seats <= 4) {
            ride = new CarRide(id, pickup, destination, date, time, driver, faculty, matric,
                    note, seats, luggage);
        } else if ("motorcycle".equals(vehicle) && seats == 1 && !luggage) {
            ride = new MotorcycleRide(id, pickup, destination, date, time, driver, faculty, matric, note);
        } else {
            throw new IllegalArgumentException("Invalid vehicle or seat count.");
        }
        if (closed) ride.markClosed();
        return ride;
    }

    private void append(RidePost ride) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the rides folder.");
        }
        String[] fields = {
            Long.toString(ride.getId()),
            ride.getVehicleType(),
            ride.getPickup(),
            ride.getDestination(),
            ride.getDate(),
            ride.getTime(),
            Integer.toString(ride.getAvailableSeats()),
            ride.getDriver(),
            Boolean.toString(ride.hasLuggage()),
            ride.getNote(),
            ride.getDriverFaculty(),
            ride.getDriverMatric(),
            Boolean.toString(ride.isClosed())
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

    // Rewrites the whole ride file so updated records (e.g. the closed flag)
    // are persisted, instead of only appending.
    private void rewrite() throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the rides folder.");
        }
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8))) {
            for (int index = 0; index < count; index++) {
                String[] fields = {
                    Long.toString(records[index].getId()),
                    records[index].getVehicleType(),
                    records[index].getPickup(),
                    records[index].getDestination(),
                    records[index].getDate(),
                    records[index].getTime(),
                    Integer.toString(records[index].getAvailableSeats()),
                    records[index].getDriver(),
                    Boolean.toString(records[index].hasLuggage()),
                    records[index].getNote(),
                    records[index].getDriverFaculty(),
                    records[index].getDriverMatric(),
                    Boolean.toString(records[index].isClosed())
                };
                for (int fieldIndex = 0; fieldIndex < fields.length; fieldIndex++) {
                    if (fieldIndex > 0) writer.write('\t');
                    writer.write(URLEncoder.encode(fields[fieldIndex], StandardCharsets.UTF_8));
                }
                writer.newLine();
            }
        }
    }

    private static int parseSeats(String value) throws InvalidRequestException {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new InvalidRequestException("Choose a valid number of seats.");
        }
    }

    private static String required(String value, String label, int maxLength) throws InvalidRequestException {
        String cleanValue = value == null ? "" : value.trim();
        if (cleanValue.isEmpty()) throw new InvalidRequestException(label + " is required.");
        if (cleanValue.length() > maxLength) throw new InvalidRequestException(label + " is too long.");
        for (int index = 0; index < cleanValue.length(); index++) {
            if (Character.isISOControl(cleanValue.charAt(index))) {
                throw new InvalidRequestException(label + " contains unsupported characters.");
            }
        }
        return cleanValue;
    }

    private static String optional(String value, int maxLength) throws InvalidRequestException {
        String cleanValue = value == null ? "" : value.trim();
        if (cleanValue.length() > maxLength) throw new InvalidRequestException("Ride note is too long.");
        for (int index = 0; index < cleanValue.length(); index++) {
            if (Character.isISOControl(cleanValue.charAt(index))) {
                throw new InvalidRequestException("Ride note contains unsupported characters.");
            }
        }
        return cleanValue;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
