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

// Stores the profile as tab-separated fields (name, faculty, matric number) on
// one UTF-8 line so the Android app can restore the profile on its next launch.
public class ProfileStore {
    private static final int FIELD_COUNT = 3;
    private final File file;

    public ProfileStore(File file) {
        this.file = file;
    }

    // One record per profile field, in saved order.
    public synchronized String[] readFields() throws IOException {
        String[] fields = new String[FIELD_COUNT];
        if (!file.isFile()) {
            fields[0] = "";
            fields[1] = "";
            fields[2] = "";
            return fields;
        }
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            String[] saved = line == null ? new String[0] : line.split("\t", -1);
            for (int index = 0; index < FIELD_COUNT; index++) {
                fields[index] = index < saved.length ? URLDecoder.decode(saved[index], StandardCharsets.UTF_8) : "";
            }
            return fields;
        }
    }

    public synchronized String readName() throws IOException {
        return readFields()[0];
    }

    public synchronized void save(String name, String faculty, String matric) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the profile folder.");
        }
        String[] fields = { name == null ? "" : name, faculty == null ? "" : faculty, matric == null ? "" : matric };
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8))) {
            for (int index = 0; index < fields.length; index++) {
                if (index > 0) writer.write('\t');
                // Encode each field so separators or line breaks cannot corrupt the record.
                writer.write(URLEncoder.encode(fields[index], StandardCharsets.UTF_8));
            }
        }
    }
}
