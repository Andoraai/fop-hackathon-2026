import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.net.URLEncoder;

public class UserRideStore {
    private static final int MAX_BOOKINGS = 2;
    private final File directory;
    private final long[] rideIds = new long[MAX_BOOKINGS];
    private final String[] usernames = new String[MAX_BOOKINGS];
    private int count;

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

    public synchronized boolean contains(long rideId) {
        for (int index = 0; index < count; index++) {
            if (rideIds[index] == rideId) return true;
        }
        return false;
    }

    public synchronized void add(long rideId, String username) throws IOException, InvalidRequestException {
        if (contains(rideId)) throw new InvalidRequestException("You have already joined this ride.");
        if (count == MAX_BOOKINGS) throw new InvalidRequestException("You can join a maximum of 2 rides.");

        File file = bookingFile(rideId);
        if (file.exists()) throw new IOException("A booking record for this ride already exists.");
        String record;
        try {
            record = rideId + "\t" + URLEncoder.encode(username, StandardCharsets.UTF_8.name()) + "\t"
                    + System.currentTimeMillis() + System.lineSeparator();
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IOException("UTF-8 is not available.", exception);
        }
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            output.write(record.getBytes(StandardCharsets.UTF_8));
        }
        rideIds[count] = rideId;
        usernames[count] = username;
        count++;
    }

    public synchronized void remove(long rideId) throws IOException {
        for (int index = 0; index < count; index++) {
            if (rideIds[index] == rideId) {
                if (!bookingFile(rideId).delete()) throw new IOException("Could not undo the ride booking.");
                for (int shift = index; shift < count - 1; shift++) {
                    rideIds[shift] = rideIds[shift + 1];
                    usernames[shift] = usernames[shift + 1];
                }
                count--;
                rideIds[count] = 0;
                usernames[count] = null;
                return;
            }
        }
    }

    private void load() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the user ride details folder.");
        for (File file : files) {
            if (!file.isFile() || !file.getName().endsWith(".txt")) continue;
            try {
                long rideId = Long.parseLong(file.getName().substring(0, file.getName().length() - 4));
                String[] fields = new String(java.nio.file.Files.readAllBytes(file.toPath()),
                        StandardCharsets.UTF_8).trim().split("\t", -1);
                if (rideId < 1 || fields.length != 3 || Long.parseLong(fields[0]) != rideId
                        || Long.parseLong(fields[2]) < 0 || count == MAX_BOOKINGS) {
                    throw new IllegalArgumentException("Invalid user ride detail.");
                }
                rideIds[count] = rideId;
                usernames[count] = URLDecoder.decode(fields[1], StandardCharsets.UTF_8.name());
                count++;
            } catch (IOException | IllegalArgumentException exception) {
                System.err.println("Removing damaged user ride detail " + file.getName() + ".");
                if (!file.delete()) {
                    System.err.println("Could not remove damaged user ride detail " + file.getName() + ".");
                }
            }
        }
    }

    private File bookingFile(long rideId) {
        return new File(directory, rideId + ".txt");
    }
}
