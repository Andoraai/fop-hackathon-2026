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

    public synchronized RidePost add(String vehicle, String pickup, String destination, String date, String time,
            String seatValue, String driver, boolean luggage, String note)
            throws IOException, InvalidRequestException {
        String cleanPickup = required(pickup, "Pickup point", 100);
        String cleanDestination = required(destination, "Destination", 100);
        String cleanDate = required(date, "Date", 10);
        String cleanTime = required(time, "Pickup time", 5);
        String cleanDriver = required(driver, "Driver name", 32);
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
                    cleanDriver, cleanNote, seats, luggage);
        } else if ("motorcycle".equals(vehicle)) {
            ride = new MotorcycleRide(nextId, cleanPickup, cleanDestination, cleanDate, cleanTime,
                    cleanDriver, cleanNote);
        } else {
            throw new InvalidRequestException("Choose a supported vehicle type.");
        }

        append(ride);
        records[count++] = ride;
        nextId++;
        return ride;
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
        if (fields.length != 10) throw new IllegalArgumentException("Invalid field count.");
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

        if ("car".equals(vehicle) && seats >= 1 && seats <= 4) {
            return new CarRide(id, pickup, destination, date, time, driver, note, seats, luggage);
        }
        if ("motorcycle".equals(vehicle) && seats == 1 && !luggage) {
            return new MotorcycleRide(id, pickup, destination, date, time, driver, note);
        }
        throw new IllegalArgumentException("Invalid vehicle or seat count.");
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
            ride.getNote()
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
