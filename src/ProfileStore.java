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

// Stores EVERY profile ever created, one per line, so multiple users can
// sign up on the same device and log back in later with their matric number.
// The currently signed-in user is recorded in a separate session file, which
// is what makes a profile survive logout/login without being overwritten.
// Fields are tab-separated and URL-encoded on a single UTF-8 line.
public class ProfileStore {
    private static final int FIELD_COUNT = 3;
    private static final int MAX_PROFILES = 5000;
    private final File file;
    private final File sessionFile;

    public ProfileStore(File file) {
        this.file = file;
        // The session file lives beside profile.txt and holds just the matric
        // number of the signed-in user (empty or missing = nobody signed in).
        File parent = file.getParentFile();
        this.sessionFile = parent == null ? new File("session.txt") : new File(parent, "session.txt");
    }

    // One line per saved profile: matric, name, faculty.
    public static class Profile {
        final String matric;
        final String name;
        final String faculty;

        Profile(String matric, String name, String faculty) {
            this.matric = matric;
            this.name = name;
            this.faculty = faculty;
        }
    }

    // Reads every saved profile into a plain array (no collections).
    private synchronized Profile[] readAllProfiles() {
        Profile[] profiles = new Profile[MAX_PROFILES];
        int count = 0;
        if (!file.isFile()) return new Profile[0];
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null && count < MAX_PROFILES) {
                if (line.isEmpty()) continue;
                String[] fields = line.split("\t", -1);
                if (fields.length != FIELD_COUNT) continue;
                profiles[count++] = new Profile(decode(fields[0]), decode(fields[1]), decode(fields[2]));
            }
        } catch (IOException exception) {
            System.err.println("Could not read the profiles: " + exception.getMessage());
        }
        Profile[] result = new Profile[count];
        for (int index = 0; index < count; index++) result[index] = profiles[index];
        return result;
    }

    // Finds a saved profile by its matric number; null when not registered.
    public synchronized Profile find(String matric) {
        Profile[] all = readAllProfiles();
        for (int index = 0; index < all.length; index++) {
            if (all[index].matric.equalsIgnoreCase(matric)) return all[index];
        }
        return null;
    }

    // Finds a saved profile by its display name; null when not registered.
    public synchronized Profile findByName(String name) {
        Profile[] all = readAllProfiles();
        for (int index = 0; index < all.length; index++) {
            if (all[index].name.equalsIgnoreCase(name)) return all[index];
        }
        return null;
    }

    // Fields of another user (name, faculty, matric) so the chat screen can
    // show who you are talking to. Empty strings when no such user exists.
    public synchronized String[] readFieldsByName(String name) throws IOException {
        String[] fields = new String[FIELD_COUNT];
        fields[0] = "";
        fields[1] = "";
        fields[2] = "";
        Profile profile = findByName(name);
        if (profile == null) return fields;
        fields[0] = profile.name;
        fields[1] = profile.faculty;
        fields[2] = profile.matric;
        return fields;
    }

    // Inserts a new profile or updates the existing one matched by matric,
    // so editing your profile never duplicates it. Rejects a matric number
    // already used by a different name, and a name already used by a
    // different matric number.
    public synchronized void save(String name, String faculty, String matric) throws IOException, InvalidRequestException {
        Profile byMatric = find(matric);
        Profile byName = findByName(name);
        // Keep the other account's name and matric private in these messages.
        // The name must match EXACTLY (not just by case) for a profile edit;
        // otherwise a case change could be used to take over another account.
        if (byMatric != null && !byMatric.name.equals(name)) {
            throw new InvalidRequestException("This matric number is already registered to another student.");
        }
        if (byName != null && !byName.matric.equalsIgnoreCase(matric)) {
            throw new InvalidRequestException("This name is already taken by another student. Try adding your initials or a nickname.");
        }
        Profile[] all = readAllProfiles();
        int existing = -1;
        for (int index = 0; index < all.length; index++) {
            if (all[index].matric.equalsIgnoreCase(matric)) {
                existing = index;
                break;
            }
        }
        // Build the new file contents: same profiles, with this one replaced/added.
        String[] lines = new String[all.length + 1];
        int writeIndex = 0;
        for (int index = 0; index < all.length; index++) {
            if (index == existing) continue;
            lines[writeIndex++] = record(all[index].matric, all[index].name, all[index].faculty);
        }
        lines[writeIndex++] = record(matric, name, faculty);
        writeLines(file, lines, writeIndex);
    }

    // Records which user is signed in, so getProfileJson can restore the
    // right account after the app restarts.
    public synchronized void setSession(String matric) throws IOException {
        writeLines(sessionFile, new String[] { matric == null ? "" : matric }, 1);
    }

    // Clears the session on logout.
    public synchronized void clearSession() throws IOException {
        writeLines(sessionFile, new String[] { "" }, 1);
    }

    // Matric number of the signed-in user, or "" when nobody is signed in.
    public synchronized String readSessionMatric() throws IOException {
        if (!sessionFile.isFile()) return "";
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(sessionFile), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            return line == null ? "" : decode(line.trim());
        }
    }

    // Profile fields of the SIGNED-IN user, in order (name, faculty, matric).
    // Empty strings when nobody is signed in, preserving the old contract.
    public synchronized String[] readFields() throws IOException {
        String[] fields = new String[FIELD_COUNT];
        fields[0] = "";
        fields[1] = "";
        fields[2] = "";
        String matric = readSessionMatric();
        if (matric.isEmpty()) return fields;
        Profile profile = find(matric);
        if (profile == null) return fields;
        fields[0] = profile.name;
        fields[1] = profile.faculty;
        fields[2] = profile.matric;
        return fields;
    }

    // Kept for old callers that read just the saved name.
    public synchronized String readName() throws IOException {
        return readFields()[0];
    }

    public synchronized void saveSession(String name, String faculty, String matric) throws IOException, InvalidRequestException {
        save(name, faculty, matric);
        setSession(matric);
    }

    private static String record(String matric, String name, String faculty) {
        return encode(matric) + "\t" + encode(name) + "\t" + encode(faculty);
    }

    private void writeLines(File target, String[] lines, int count) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the profile folder.");
        }
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(target, false), StandardCharsets.UTF_8))) {
            for (int index = 0; index < count; index++) {
                writer.write(lines[index]);
                writer.newLine();
            }
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
