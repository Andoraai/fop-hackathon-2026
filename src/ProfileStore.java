import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.net.URLEncoder;

public class ProfileStore {
    private static final String FORMAT = "HOPIN_PROFILE_V2";
    private static final String LEGACY_FORMAT = "HOPIN_PROFILE_V1";
    private final File file;

    public ProfileStore(File file) {
        if (file == null) throw new IllegalArgumentException("The profile file must not be null.");
        this.file = file;
    }

    public static final class Profile {
        final String matric;
        final String name;
        final String faculty;
        final String bio;
        final boolean notifications;

        Profile(String matric, String name, String faculty, String bio, boolean notifications) {
            this.matric = matric;
            this.name = name;
            this.faculty = faculty;
            this.bio = bio;
            this.notifications = notifications;
        }
    }

    public synchronized Profile read() throws IOException {
        if (!file.isFile()) return new Profile("", "", "", "", true);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            if (line == null || line.isEmpty()) return new Profile("", "", "", "", true);
            if (!line.startsWith(FORMAT + "\t") && !line.startsWith(LEGACY_FORMAT + "\t")) {
                return new Profile("", line.trim(), "", "", true);
            }

            String[] fields = line.split("\t", -1);
            boolean legacy = line.startsWith(LEGACY_FORMAT + "\t");
            if ((!legacy && fields.length != 6) || (legacy && fields.length != 5)
                    || (!"true".equals(fields[fields.length - 1])
                    && !"false".equals(fields[fields.length - 1]))) {
                throw new IOException("The saved profile file is malformed.");
            }
            try {
                if (legacy) {
                    return new Profile("", decode(fields[1]), decode(fields[2]), decode(fields[3]),
                            Boolean.parseBoolean(fields[4]));
                }
                return new Profile(decode(fields[1]), decode(fields[2]), decode(fields[3]), decode(fields[4]),
                        Boolean.parseBoolean(fields[5]));
            } catch (IllegalArgumentException exception) {
                throw new IOException("The saved profile file is malformed.", exception);
            }
        }
    }

    public synchronized void save(Profile profile) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the profile folder.");
        }
        try (FileOutputStream output = new FileOutputStream(file, false)) {
            String line = FORMAT + "\t" + encode(profile.matric) + "\t" + encode(profile.name) + "\t"
                    + encode(profile.faculty) + "\t" + encode(profile.bio) + "\t" + profile.notifications;
            output.write(line.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String encode(String value) throws IOException {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
    }

    private static String decode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException exception) {
            throw new IllegalArgumentException("UTF-8 is not available.", exception);
        }
    }
}
