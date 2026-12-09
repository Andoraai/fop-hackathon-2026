import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.time.LocalDate;
import java.time.LocalTime;

// Keeps every ride post in its own text file and in one in-memory array
// (no Collections classes, per the course rules).
public class RideStore {
    private static final int MAX_RIDES = 5000;
    private final File directory;
    private final RidePost[] records = new RidePost[MAX_RIDES];
    private int count;
    private long nextId = 1;

    public RideStore(File directory) throws IOException {
        if (directory == null) throw new IllegalArgumentException("The ride posts folder must not be null.");
        this.directory = directory;
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create the ride posts folder.");
        }
        load();
    }

    public synchronized RidePost[] getAll() {
        RidePost[] copy = new RidePost[count];
        for (int index = 0; index < count; index++) copy[index] = records[index];
        return copy;
    }

    public synchronized RidePost find(long id) throws InvalidRequestException {
        for (int index = 0; index < count; index++) {
            if (records[index].getId() == id) return records[index];
        }
        throw new InvalidRequestException("Ride not found.");
    }

    public synchronized RidePost add(String vehicle, String pickup, String destination, String date, String time,
            String seatValue, String driver, String numberplate, String ownerMatric, boolean luggage, String note)
            throws IOException, InvalidRequestException {
        String cleanPickup = required(pickup, "Pickup point", 100);
        String cleanDestination = required(destination, "Destination", 100);
        String cleanDate = required(date, "Date", 10);
        String cleanTime = required(time, "Pickup time", 5);
        String cleanDriver = required(driver, "Driver name", 32);
        String cleanNumberplate = required(numberplate, "Numberplate", 15);
        String cleanOwnerMatric = ownerMatric == null ? "" : ownerMatric.trim();
        if (!cleanOwnerMatric.isEmpty() && !AccountStore.isValidMatric(cleanOwnerMatric)) {
            throw new InvalidRequestException("Matric number must be exactly 8 digits.");
        }
        String cleanNote = optional(note, 220);

        try {
            LocalDate.parse(cleanDate);
            LocalTime.parse(cleanTime);
        } catch (java.time.format.DateTimeParseException exception) {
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
                    cleanDriver, cleanNumberplate, cleanOwnerMatric, cleanNote, seats, luggage);
        } else if ("motorcycle".equals(vehicle)) {
            ride = new MotorcycleRide(nextId, cleanPickup, cleanDestination, cleanDate, cleanTime,
                    cleanDriver, cleanNumberplate, cleanOwnerMatric, cleanNote);
        } else {
            throw new InvalidRequestException("Choose a supported vehicle type.");
        }

        save(ride);
        records[count++] = ride;
        nextId++;
        return ride;
    }

    public synchronized RidePost bookSeat(long id) throws IOException, InvalidRequestException {
        RidePost ride = find(id);
        int previousSeats = ride.getAvailableSeats();
        String previousStatus = ride.getStatus();
        ride.bookSeat();
        try {
            save(ride);
        } catch (IOException exception) {
            ride.restoreState(previousSeats, previousStatus);
            throw exception;
        }
        return ride;
    }

    public synchronized void restoreBookedSeat(long id, boolean anotherPassengerJoined)
            throws IOException, InvalidRequestException {
        RidePost ride = find(id);
        int previousSeats = ride.getAvailableSeats();
        String previousStatus = ride.getStatus();
        ride.restoreSeat(anotherPassengerJoined);
        try {
            save(ride);
        } catch (IOException exception) {
            ride.restoreState(previousSeats, previousStatus);
            throw exception;
        }
    }

    public synchronized void remove(long id) throws IOException, InvalidRequestException {
        find(id);
        File file = rideFile(id);
        if (!file.isFile() || !file.delete()) throw new IOException("Could not remove the ride post.");
        for (int index = 0; index < count; index++) {
            if (records[index].getId() == id) {
                for (int shift = index; shift < count - 1; shift++) records[shift] = records[shift + 1];
                records[--count] = null;
                return;
            }
        }
    }

    private void load() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the ride posts folder.");

        for (File file : files) {
            if (!file.isFile() || !file.getName().endsWith(".txt")) continue;
            try {
                RidePost ride = read(file);
                nextId = Math.max(nextId, ride.getId() + 1);
                if (count == MAX_RIDES) {
                    System.err.println("Ride storage is full; keeping, but not loading, " + file.getName() + ".");
                    continue;
                }
                records[count++] = ride;
            } catch (IOException | IllegalArgumentException exception) {
                System.err.println("Removing damaged ride post " + file.getName() + ": " + exception.getMessage());
                if (!file.delete()) {
                    System.err.println("Could not remove damaged ride post " + file.getName() + ".");
                }
            }
        }
    }

    private RidePost read(File file) throws IOException {
        long fileId;
        try {
            fileId = Long.parseLong(file.getName().substring(0, file.getName().length() - 4));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid ride ID filename.", exception);
        }
        if (fileId < 1) throw new IllegalArgumentException("Invalid ride ID.");

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            if (line == null || reader.readLine() != null) {
                throw new IllegalArgumentException("Ride file must contain one record.");
            }
            return parseRecord(fileId, line);
        }
    }

    // Line layout: id, vehicle, pickup, destination, date, time, seats, driver,
    // then 5..8: numberplate and owner matric in either order (older files
    // have only luggage + note + status), then luggage, note, status.
    // Field-position scheme: the trailing luggage, note, and status fields are
    // fixed, so the optional numberplate/owner fields sit just before them.
    private static RidePost parseRecord(long fileId, String line) {
        String[] fields = line.split("\t", -1);
        if (fields.length < 11 || fields.length > 13) {
            throw new IllegalArgumentException("Invalid ride record.");
        }
        int extras = fields.length - 11; // 0, 1, or 2 optional fields
        int luggageIndex = 8 + extras;
        int noteIndex = luggageIndex + 1;
        String numberplate = "";
        String ownerMatric = "";
        if (extras == 2) {
            numberplate = decode(fields[8]);
            ownerMatric = decode(fields[9]);
        } else if (extras == 1) {
            // A 12-field line is either a numberplate or an owner matric;
            // an owner is exactly 8 digits, a numberplate is anything else.
            if (AccountStore.isValidMatric(decode(fields[8]))) ownerMatric = decode(fields[8]);
            else numberplate = decode(fields[8]);
        }
        try {
            long recordId = Long.parseLong(fields[0]);
            // Cross-check the file name against the record before trusting it.
            if (recordId != fileId) throw new IllegalArgumentException("Invalid ride record.");
            if (!ownerMatric.isEmpty() && !AccountStore.isValidMatric(ownerMatric)) {
                throw new IllegalArgumentException("Invalid ride owner.");
            }
            if (extras == 2 && numberplate.isEmpty()) {
                throw new IllegalArgumentException("Invalid numberplate.");
            }
            if (!"true".equals(fields[luggageIndex]) && !"false".equals(fields[luggageIndex])) {
                throw new IllegalArgumentException("Invalid luggage setting.");
            }
            boolean luggage = Boolean.parseBoolean(fields[luggageIndex]);
            String vehicle = decode(fields[1]);
            String pickup = decode(fields[2]);
            String destination = decode(fields[3]);
            String date = decode(fields[4]);
            String time = decode(fields[5]);
            int seats = Integer.parseInt(fields[6]);
            String driver = decode(fields[7]);
            String note = decode(fields[noteIndex]);
            String status = fields[noteIndex + 1];
            LocalDate.parse(date);
            LocalTime.parse(time);
            RidePost ride;
            if ("car".equals(vehicle) && seats >= 0 && seats <= 4) {
                ride = new CarRide(fileId, pickup, destination, date, time, driver, numberplate, ownerMatric,
                        note, seats, luggage);
            } else if ("motorcycle".equals(vehicle) && seats >= 0 && seats <= 1 && !luggage) {
                ride = new MotorcycleRide(fileId, pickup, destination, date, time, driver, numberplate,
                        ownerMatric, note);
            } else {
                throw new IllegalArgumentException("Invalid vehicle or seat count.");
            }
            if (!"AVAILABLE".equals(status) && !"JOINED".equals(status) && !"FULL".equals(status)) {
                throw new IllegalArgumentException("Invalid ride status.");
            }
            if ((seats == 0) != "FULL".equals(status)) {
                throw new IllegalArgumentException("Ride status does not match available seats.");
            }
            ride.restoreState(seats, status);
            return ride;
        } catch (NumberFormatException | java.time.format.DateTimeParseException exception) {
            throw new IllegalArgumentException("Invalid ride record.", exception);
        }
    }

    private void save(RidePost ride) throws IOException {
        String[] fields = {
            Long.toString(ride.getId()),
            ride.getVehicleType(),
            ride.getPickup(),
            ride.getDestination(),
            ride.getDate(),
            ride.getTime(),
            Integer.toString(ride.getAvailableSeats()),
            ride.getDriver(),
            ride.getNumberplate(),
            ride.getOwnerMatric(),
            Boolean.toString(ride.hasLuggage()),
            ride.getNote(),
            ride.getStatus()
        };
        StringBuilder record = new StringBuilder();
        for (int index = 0; index < fields.length; index++) {
            if (index > 0) record.append('\t');
            // Percent-encoding keeps tabs and newlines out of the tab-separated record.
            record.append(URLEncoder.encode(fields[index], StandardCharsets.UTF_8));
        }

        File file = rideFile(ride.getId());
        File temporary = new File(directory, ride.getId() + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(record.toString().getBytes(StandardCharsets.UTF_8));
            output.write(System.lineSeparator().getBytes(StandardCharsets.UTF_8));
        }
        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private File rideFile(long id) {
        return new File(directory, id + ".txt");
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
