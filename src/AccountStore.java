import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

// Keeps each demo account in its own text file and remembers the active account locally.
public final class AccountStore {
    private static final int MAX_ACCOUNTS = 1000;
    private final File directory;
    private final File currentFile;
    private String currentMatric;

    public AccountStore(File directory) throws IOException {
        if (directory == null) throw new IllegalArgumentException("The account folder must not be null.");
        this.directory = directory;
        if (!directory.exists() && !directory.mkdirs()) throw new IOException("Could not create the account folder.");
        currentFile = new File(directory, "current.txt");
        currentMatric = readCurrentMatric();
    }

    public synchronized ProfileStore.Profile current() throws IOException {
        return currentMatric.isEmpty() ? emptyProfile() : readProfile(currentMatric);
    }

    public synchronized ProfileStore.Profile register(String rawMatric, String name, String faculty, String bio,
            boolean notifications, String password) throws IOException, InvalidRequestException {
        String matric = validateMatric(rawMatric);
        String cleanPassword = validatePassword(password);
        File file = profileFile(matric);
        if (file.exists()) throw new InvalidRequestException("An account already uses this matric number. Log in instead.");
        if (usernameExists(name, "")) throw new InvalidRequestException("That username is already in use.");
        if (countAccounts() >= MAX_ACCOUNTS) throw new InvalidRequestException("Account storage is full.");

        ProfileStore.Profile profile = new ProfileStore.Profile(matric, name, faculty, bio, notifications,
                cleanPassword);
        new ProfileStore(file).save(profile);
        activate(matric);
        return profile;
    }

    public synchronized ProfileStore.Profile login(String rawMatric, String password)
            throws IOException, InvalidRequestException {
        String matric = validateMatric(rawMatric);
        String cleanPassword = validatePassword(password);
        if (!profileFile(matric).isFile()) {
            throw new InvalidRequestException("No account was found for that matric number.");
        }
        ProfileStore.Profile profile = readProfile(matric);
        // Legacy accounts saved before passwords existed get the entered password
        // as theirs on first login; every later login must match it.
        if (profile.getPassword().isEmpty()) {
            ProfileStore.Profile updated = new ProfileStore.Profile(profile.matric, profile.name,
                    profile.faculty, profile.bio, profile.notifications, cleanPassword);
            new ProfileStore(profileFile(matric)).save(updated);
            profile = updated;
        } else if (!profile.getPassword().equals(cleanPassword)) {
            throw new InvalidRequestException("That password is incorrect.");
        }
        activate(matric);
        return profile;
    }

    public synchronized ProfileStore.Profile find(String rawMatric) throws IOException, InvalidRequestException {
        String matric = validateMatric(rawMatric);
        return profileFile(matric).isFile() ? readProfile(matric) : null;
    }

    public synchronized void saveCurrent(ProfileStore.Profile profile) throws IOException, InvalidRequestException {
        if (currentMatric.isEmpty()) throw new InvalidRequestException("Log in before saving your profile.");
        if (!currentMatric.equals(profile.matric)) throw new InvalidRequestException("The matric number cannot be changed.");
        if (usernameExists(profile.name, currentMatric)) {
            throw new InvalidRequestException("That username is already in use.");
        }
        new ProfileStore(profileFile(currentMatric)).save(profile);
    }

    public synchronized void logout() throws IOException {
        if (currentFile.exists() && !currentFile.delete()) throw new IOException("Could not clear the active account.");
        currentMatric = "";
    }

    public synchronized ProfileStore.Profile[] otherAccounts() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the account folder.");
        ProfileStore.Profile[] accounts = new ProfileStore.Profile[MAX_ACCOUNTS];
        int count = 0;
        for (File file : files) {
            String name = file.getName();
            if (!file.isFile() || !name.endsWith(".txt")) continue;
            String matric = name.substring(0, name.length() - 4);
            if (!isValidMatric(matric) || matric.equals(currentMatric)) continue;
            try {
                ProfileStore.Profile profile = readProfile(matric);
                if (matric.equals(profile.matric) && count < accounts.length) accounts[count++] = profile;
            } catch (IOException exception) {
                System.err.println("Skipping damaged account " + matric + ": " + exception.getMessage());
            }
        }
        ProfileStore.Profile[] result = new ProfileStore.Profile[count];
        System.arraycopy(accounts, 0, result, 0, count);
        return result;
    }

    public synchronized String getCurrentMatric() {
        return currentMatric;
    }

    static boolean isValidMatric(String matric) {
        return matric != null && matric.matches("[0-9]{8}");
    }

    private String validateMatric(String rawMatric) throws InvalidRequestException {
        String matric = rawMatric == null ? "" : rawMatric.trim();
        if (!isValidMatric(matric)) throw new InvalidRequestException("Matric number must be exactly 8 digits.");
        return matric;
    }

    // Passwords are limited to 1..20 letters as required by the sign-up rules.
    private static String validatePassword(String rawPassword) throws InvalidRequestException {
        String password = rawPassword == null ? "" : rawPassword.trim();
        if (password.isEmpty()) throw new InvalidRequestException("Password is required.");
        if (password.length() > 20) throw new InvalidRequestException("Password must be at most 20 letters.");
        for (int index = 0; index < password.length(); index++) {
            if (Character.isISOControl(password.charAt(index))) {
                throw new InvalidRequestException("Password contains unsupported characters.");
            }
        }
        return password;
    }

    private ProfileStore.Profile readProfile(String matric) throws IOException {
        ProfileStore.Profile profile = new ProfileStore(profileFile(matric)).read();
        if (!matric.equals(profile.matric)) throw new IOException("The saved account does not match its matric number.");
        return profile;
    }

    private int countAccounts() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the account folder.");
        int count = 0;
        for (File file : files) {
            String name = file.getName();
            if (file.isFile() && name.endsWith(".txt")
                    && isValidMatric(name.substring(0, name.length() - 4))) count++;
        }
        return count;
    }

    private boolean usernameExists(String username, String exceptMatric) throws IOException {
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Could not read the account folder.");
        for (File file : files) {
            String name = file.getName();
            if (!file.isFile() || !name.endsWith(".txt")) continue;
            String matric = name.substring(0, name.length() - 4);
            if (!isValidMatric(matric) || matric.equals(exceptMatric)) continue;
            if (normalized.equals(readProfile(matric).name.trim().toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private String readCurrentMatric() throws IOException {
        if (!currentFile.isFile()) return "";
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(currentFile), StandardCharsets.UTF_8))) {
            String matric = reader.readLine();
            if (!isValidMatric(matric)) throw new IOException("The saved active account is malformed.");
            if (!profileFile(matric).isFile()) {
                System.err.println("The saved active account no longer exists; showing the sign-up screen.");
                if (!currentFile.delete()) throw new IOException("Could not clear the missing active account.");
                return "";
            }
            return matric;
        }
    }

    private void activate(String matric) throws IOException {
        try (FileOutputStream output = new FileOutputStream(currentFile, false)) {
            output.write((matric + System.lineSeparator()).getBytes(StandardCharsets.UTF_8));
        }
        currentMatric = matric;
    }

    private File profileFile(String matric) {
        return new File(directory, matric + ".txt");
    }

    private static ProfileStore.Profile emptyProfile() {
        return new ProfileStore.Profile("", "", "", "", true, "");
    }
}
