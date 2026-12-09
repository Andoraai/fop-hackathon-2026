import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public class UserRideStore {
    private static final int MAX_BOOKINGS = 2;
    private final File directory;
    private final long[] rideIds = new long[MAX_BOOKINGS];
    private final String[] usernames = new String[MAX_BOOKINGS];
    private final long[] requestedAt = new long[MAX_BOOKINGS];
    private final String[] statuses = new String[MAX_BOOKINGS];
    private int count;

    public static final class Entry {
        public final long rideId;
        public final String username;
        public final String status;

        Entry(long rideId, String username, String status) {
            this.rideId = rideId;
            this.username = username;
            this.status = status;
        }
    }

    public UserRideStore(File directory) throws IOException {
        if (directory == null) throw new IllegalArgumentException("The user ride details folder must not be null.");
        this.directory = directory;
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IOException("Could not create the user ride details folder.");
        }
        load();
    }

    public synchronized long[] getRideIds() {
        long[] result = new long[count];
        System.arraycopy(rideIds, 0, result, 0, count);
        return result;
    }

    public synchronized Entry[] getEntries() {
        Entry[] result = new Entry[count];
        for (int index = 0; index < count; index++) {
            result[index] = new Entry(rideIds[index], usernames[index], statuses[index]);
        }
        return result;
    }

    public synchronized String getStatus(long rideId) {
        int index = indexOf(rideId);
        return index < 0 ? null : statuses[index];
    }

    public synchronized boolean contains(long rideId) {
        return indexOf(rideId) >= 0;
    }

    public synchronized void addPending(long rideId, String username) throws IOException, InvalidRequestException {
        if (contains(rideId)) throw new InvalidRequestException("You have already requested or joined this ride.");
        if (count == MAX_BOOKINGS) throw new InvalidRequestException("You can join a maximum of 2 rides.");

        rideIds[count] = rideId;
        usernames[count] = username;
        requestedAt[count] = System.currentTimeMillis();
        statuses[count] = "PENDING";
        try {
            saveEntry(count);
            count++;
        } catch (IOException exception) {
            clear(count);
            throw exception;
        }
    }

    public synchronized void approve(long rideId) throws IOException, InvalidRequestException {
        int index = indexOf(rideId);
        if (index < 0 || !"PENDING".equals(statuses[index])) {
            throw new InvalidRequestException("This ride request is no longer pending.");
        }
        statuses[index] = "APPROVED";
        try {
            saveEntry(index);
        } catch (IOException exception) {
            statuses[index] = "PENDING";
            throw exception;
        }
    }

    public synchronized void remove(long rideId) throws IOException {
        int index = indexOf(rideId);
        if (index < 0) return;
        if (!bookingFile(rideId).delete()) throw new IOException("Could not remove the ride request or booking.");
        for (int shift = index; shift < count - 1; shift++) {
            rideIds[shift] = rideIds[shift + 1];
            usernames[shift] = usernames[shift + 1];
            requestedAt[shift] = requestedAt[shift + 1];
            statuses[shift] = statuses[shift + 1];
        }
        clear(--count);
    }

    private void load() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the user ride details folder.");
        for (File file : files) {
            if (!file.isFile() || !file.getName().endsWith(".txt")) continue;
            try {
                long rideId = Long.parseLong(file.getName().substring(0, file.getName().length() - 4));
                String[] fields = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                        .trim().split("\t", -1);
                if (rideId < 1 || (fields.length != 3 && fields.length != 4)
                        || Long.parseLong(fields[0]) != rideId || Long.parseLong(fields[2]) < 0
                        || count == MAX_BOOKINGS) {
                    throw new IllegalArgumentException("Invalid user ride detail.");
                }
                // Legacy booking files represent confirmed seats, not pending requests.
                String status = fields.length == 3 ? "APPROVED" : fields[3];
                if (!"PENDING".equals(status) && !"APPROVED".equals(status)) {
                    throw new IllegalArgumentException("Invalid ride request status.");
                }
                rideIds[count] = rideId;
                usernames[count] = URLDecoder.decode(fields[1], StandardCharsets.UTF_8.name());
                requestedAt[count] = Long.parseLong(fields[2]);
                statuses[count] = status;
                count++;
            } catch (IOException | IllegalArgumentException exception) {
                System.err.println("Removing damaged user ride detail " + file.getName() + ".");
                if (!file.delete()) {
                    System.err.println("Could not remove damaged user ride detail " + file.getName() + ".");
                }
            }
        }
    }

    private void saveEntry(int index) throws IOException {
        File file = bookingFile(rideIds[index]);
        File temporary = new File(directory, rideIds[index] + ".tmp");
        String record;
        try {
            record = rideIds[index] + "\t" + URLEncoder.encode(usernames[index], StandardCharsets.UTF_8.name())
                    + "\t" + requestedAt[index] + "\t" + statuses[index] + System.lineSeparator();
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IOException("UTF-8 is not available.", exception);
        }
        try (FileOutputStream output = new FileOutputStream(temporary, false)) {
            output.write(record.getBytes(StandardCharsets.UTF_8));
        }
        try {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    private int indexOf(long rideId) {
        for (int index = 0; index < count; index++) {
            if (rideIds[index] == rideId) return index;
        }
        return -1;
    }

    private void clear(int index) {
        rideIds[index] = 0;
        usernames[index] = null;
        requestedAt[index] = 0;
        statuses[index] = null;
    }

    private File bookingFile(long rideId) {
        return new File(directory, rideId + ".txt");
    }
}
