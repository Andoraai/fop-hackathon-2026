import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;

public class ProfileStore {
    private final File file;

    public ProfileStore(File file) {
        this.file = file;
    }

    // Store one UTF-8 name so the Android app can restore the profile on its next launch.
    public synchronized String readName() throws IOException {
        if (!file.isFile()) return "";
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String name = reader.readLine();
            return name == null ? "" : name.trim();
        }
    }

    public synchronized void saveName(String name) throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create the profile folder.");
        }
        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(file, false), StandardCharsets.UTF_8))) {
            writer.write(name);
        }
    }
}
