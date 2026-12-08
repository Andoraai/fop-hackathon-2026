import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Locale;

// Coordinates local profile, ride, and booking storage for the HTTP server.
public final class App {
    private static final int MAX_ASSISTANT_RIDES = 25;
    private static final String[] FACULTIES = {
        "Faculty of Built Environment",
        "Faculty of Languages and Linguistics",
        "Faculty of Pharmacy",
        "Faculty of Engineering",
        "Faculty of Education",
        "Faculty of Dentistry",
        "Faculty of Business and Economics",
        "Faculty of Medicine",
        "Faculty of Science",
        "Faculty of Computer Science and Information Technology",
        "Faculty of Arts and Social Sciences",
        "Faculty of Creative Arts",
        "Faculty of Law",
        "Faculty of Sport and Exercise Sciences",
        "Other / UM community"
    };
    private final AccountStore accounts;
    private final MessageStore messages;
    private final NotificationStore notifications;
    private final RideStore rides;
    private final File userRideDirectory;
    private UserRideStore userRides;
    private final AssistantService assistant = new AssistantService();

    public App(File privateDataDirectory) throws IOException {
        if (privateDataDirectory == null) {
            throw new IllegalArgumentException("The private data directory must not be null.");
        }
        accounts = new AccountStore(new File(privateDataDirectory, "userProfile"));
        messages = new MessageStore(new File(privateDataDirectory, "messages"));
        notifications = new NotificationStore(new File(privateDataDirectory, "notifications"));
        rides = new RideStore(new File(privateDataDirectory, "ridePosts"));
        userRideDirectory = new File(privateDataDirectory, "userRideDetails");
        loadUserRideStore();
    }

    private void loadUserRideStore() throws IOException {
        String matric = accounts.getCurrentMatric();
        userRides = new UserRideStore(new File(userRideDirectory, matric.isEmpty() ? "guest" : matric));
        for (long rideId : userRides.getRideIds()) {
            try {
                rides.find(rideId);
            } catch (InvalidRequestException exception) {
                userRides.remove(rideId);
            }
        }
    }

    public synchronized String getProfileJson() {
        try {
            return profileJson(accounts.current());
        } catch (IOException exception) {
            System.err.println("Could not read the saved profile: " + exception.getMessage());
            return errorJson("Could not read the saved profile.");
        }
    }

    public synchronized String registerAccount(String rawMatric, String rawName, String rawFaculty) {
        try {
            ProfileStore.Profile profile = accounts.register(
                    rawMatric, requiredText(rawName, "Username", 32), optionalFaculty(rawFaculty, ""), "", true);
            loadUserRideStore();
            return profileJson(profile);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not create the account: " + exception.getMessage());
            return errorJson("Could not create the account.");
        }
    }

    public synchronized String loginAccount(String rawMatric) {
        try {
            ProfileStore.Profile profile = accounts.login(rawMatric);
            loadUserRideStore();
            return profileJson(profile);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not log in: " + exception.getMessage());
            return errorJson("Could not log in to this account.");
        }
    }

    public synchronized String logout() {
        try {
            accounts.logout();
            loadUserRideStore();
            return profileJson(accounts.current());
        } catch (IOException exception) {
            System.err.println("Could not log out: " + exception.getMessage());
            return errorJson("Could not log out.");
        }
    }

    public synchronized String saveProfile(String rawMatric, String rawName, String faculty, String bio,
            boolean notifications) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            String matric = requiredMatric(rawMatric);
            if (!current.matric.equals(matric)) {
                throw new InvalidRequestException("The matric number cannot be changed.");
            }
            ProfileStore.Profile profile = new ProfileStore.Profile(
                    current.matric,
                    requiredText(rawName, "Username", 32),
                    optionalFaculty(faculty, current.faculty),
                    optionalText(bio, "About you", 180),
                    notifications);
            accounts.saveCurrent(profile);
            return profileJson(profile);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the profile: " + exception.getMessage());
            return errorJson("Could not save the profile.");
        }
    }

    public synchronized String getRidesJson() {
        RidePost[] records = rides.getAll();
        StringBuilder json = new StringBuilder("[");
        for (int index = 0; index < records.length; index++) {
            if (index > 0) json.append(',');
            json.append(rideJson(records[index], userRides.contains(records[index].getId())));
        }
        return json.append(']').toString();
    }

    public synchronized String getAccountsJson() {
        try {
            requireCurrentProfile();
            ProfileStore.Profile[] otherAccounts = accounts.otherAccounts();
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < otherAccounts.length; index++) {
                if (index > 0) json.append(',');
                json.append(profileJson(otherAccounts[index]));
            }
            return json.append(']').toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not read accounts: " + exception.getMessage());
            return errorJson("Could not load other accounts.");
        }
    }

    public synchronized String getConversationJson(String rawOtherMatric) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            ProfileStore.Profile other = findOtherAccount(rawOtherMatric, current.matric);
            MessageStore.Message[] conversation = messages.read(current.matric, other.matric);
            messages.markRead(current.matric, other.matric);
            StringBuilder json = new StringBuilder("{\"matric\":")
                    .append(jsonString(other.matric))
                    .append(",\"name\":").append(jsonString(other.name))
                    .append(",\"messages\":[");
            for (int index = 0; index < conversation.length; index++) {
                if (index > 0) json.append(',');
                MessageStore.Message message = conversation[index];
                json.append("{\"senderMatric\":").append(jsonString(message.senderMatric))
                        .append(",\"text\":").append(jsonString(message.text))
                        .append(",\"sentAt\":").append(message.sentAt)
                        .append(",\"mine\":").append(current.matric.equals(message.senderMatric)).append('}');
            }
            return json.append("]}").toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not load conversation: " + exception.getMessage());
            return errorJson("Could not load this conversation.");
        }
    }

    public synchronized String sendMessageJson(String rawOtherMatric, String text) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            ProfileStore.Profile other = findOtherAccount(rawOtherMatric, current.matric);
            MessageStore.Message message = messages.send(current.matric, other.matric, text);
            String warning = "";
            try {
                notifications.add(other.matric, "message", current.matric, current.name, "");
            } catch (IOException | InvalidRequestException exception) {
                System.err.println("Message was saved, but its notification could not be saved: "
                        + exception.getMessage());
                warning = "Message sent, but its notification could not be saved.";
            }
            return withWarning("{\"sent\":true,\"sentAt\":" + message.sentAt + "}", warning);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save message: " + exception.getMessage());
            return errorJson("Could not save the message.");
        }
    }

    public synchronized String getUnreadCountsJson() {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            ProfileStore.Profile[] otherAccounts = accounts.otherAccounts();
            int unreadMessages = 0;
            for (ProfileStore.Profile other : otherAccounts) {
                unreadMessages += messages.unreadCount(current.matric, other.matric);
            }
            return "{\"messages\":" + unreadMessages + ",\"notifications\":"
                    + notifications.unreadCount(current.matric) + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not read unread counts: " + exception.getMessage());
            return errorJson("Could not load unread counts.");
        }
    }

    public synchronized String getNotificationsJson() {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            NotificationStore.Notification[] records = notifications.getFor(current.matric);
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < records.length; index++) {
                if (index > 0) json.append(',');
                NotificationStore.Notification notification = records[index];
                json.append("{\"type\":").append(jsonString(notification.type))
                        .append(",\"senderMatric\":").append(jsonString(notification.senderMatric))
                        .append(",\"senderName\":").append(jsonString(notification.senderName))
                        .append(",\"context\":").append(jsonString(notification.context))
                        .append(",\"sentAt\":").append(notification.sentAt)
                        .append(",\"read\":").append(notification.read).append('}');
            }
            return json.append(']').toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not read notifications: " + exception.getMessage());
            return errorJson("Could not load notifications.");
        }
    }

    public synchronized String markNotificationsReadJson() {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            notifications.markAllRead(current.matric);
            return "{\"ok\":true}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not mark notifications read: " + exception.getMessage());
            return errorJson("Could not update notifications.");
        }
    }

    public synchronized String getUserRidesJson() {
        StringBuilder json = new StringBuilder("[");
        long[] ids = userRides.getRideIds();
        int written = 0;
        for (long id : ids) {
            try {
                if (written > 0) json.append(',');
                json.append(rideJson(rides.find(id), true));
                written++;
            } catch (InvalidRequestException exception) {
                System.err.println("A saved user ride has no ride post: " + id);
            }
        }
        return json.append(']').toString();
    }

    public String askAssistantJson(String rawQuestion) throws IOException {
        String question;
        try {
            question = requiredText(rawQuestion, "Question", 500);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        }

        AssistantService.Candidate[] candidates = findAssistantCandidates(question);
        AssistantService.Answer answer = assistant.ask(question, candidates);
        StringBuilder json = new StringBuilder("{\"answer\":")
                .append(jsonString(answer.text))
                .append(",\"rides\":[");
        int written = 0;
        synchronized (this) {
            for (int index = 0; index < answer.rideCount; index++) {
                try {
                    RidePost ride = rides.find(answer.rideIds[index]);
                    if (ride.getAvailableSeats() < 1) continue;
                    if (written++ > 0) json.append(',');
                    json.append(rideJson(ride, userRides.contains(ride.getId())));
                } catch (InvalidRequestException exception) {
                    System.err.println("AI suggested a ride that no longer exists: " + answer.rideIds[index]);
                }
            }
        }
        return json.append("]}").toString();
    }

    private synchronized AssistantService.Candidate[] findAssistantCandidates(String question) {
        if (!isRideSearchQuestion(question)) return new AssistantService.Candidate[0];
        RidePost[] records = rides.getAll();
        AssistantService.Candidate[] candidates = new AssistantService.Candidate[MAX_ASSISTANT_RIDES];
        int count = 0;
        LocalDate today = LocalDate.now();
        for (RidePost ride : records) {
            if (ride.getAvailableSeats() > 0 && !LocalDate.parse(ride.getDate()).isBefore(today)
                    && matchesQuestion(question, ride)) {
                candidates[count++] = new AssistantService.Candidate(ride);
                if (count == MAX_ASSISTANT_RIDES) break;
            }
        }
        if (count == 0) {
            for (RidePost ride : records) {
                if (ride.getAvailableSeats() > 0 && !LocalDate.parse(ride.getDate()).isBefore(today)) {
                    candidates[count++] = new AssistantService.Candidate(ride);
                    if (count == MAX_ASSISTANT_RIDES) break;
                }
            }
        }
        AssistantService.Candidate[] result = new AssistantService.Candidate[count];
        System.arraycopy(candidates, 0, result, 0, count);
        return result;
    }

    static boolean isRideSearchQuestion(String question) {
        String normalized = question.toLowerCase(Locale.ROOT);
        return normalized.contains("find") || normalized.contains("search")
                || normalized.contains("looking for") || normalized.contains("want a ride")
                || normalized.contains("need a ride") || normalized.contains("need a lift")
                || normalized.contains("get me a ride") || normalized.contains("available ride")
                || normalized.contains("show me")
                || normalized.contains("any ride") || normalized.contains("any rides")
                || normalized.contains("ride to") || normalized.contains("rides to")
                || normalized.contains("ride from") || normalized.contains("rides from")
                || normalized.contains("car from") || normalized.contains("car to")
                || normalized.contains("motorcycle from") || normalized.contains("motorcycle to")
                || normalized.contains("going to") || normalized.contains("heading to")
                || normalized.contains("get to") || normalized.contains("get from");
    }

    private static boolean matchesQuestion(String question, RidePost ride) {
        String searchable = (ride.getPickup() + " " + ride.getDestination() + " " + ride.getDate()
                + " " + ride.getTime() + " " + ride.getVehicleType()).toLowerCase(Locale.ROOT);
        String[] words = question.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        for (String word : words) {
            if (word.length() >= 3 && searchable.contains(word)) return true;
        }
        return false;
    }

    public synchronized String bookRide(long rideId) {
        try {
            ProfileStore.Profile profile = requireCurrentProfile();
            if (userRides.contains(rideId)) throw new InvalidRequestException("You have already joined this ride.");
            if (userRides.getRideIds().length >= 2) {
                throw new InvalidRequestException("You can join a maximum of 2 rides.");
            }

            RidePost ride = rides.find(rideId);
            if (profile.matric.equals(ride.getOwnerMatric())
                    || (ride.getOwnerMatric().isEmpty() && ride.getDriver().equals(profile.name))) {
                throw new InvalidRequestException("You cannot join your own ride.");
            }
            if (ride.getAvailableSeats() < 1) throw new InvalidRequestException("This ride is full.");
            userRides.add(rideId, profile.name);
            try {
                RidePost bookedRide = rides.bookSeat(rideId);
                String warning = "";
                if (!ride.getOwnerMatric().isEmpty()) {
                    try {
                        ProfileStore.Profile owner = accounts.find(ride.getOwnerMatric());
                        if (owner != null && owner.notifications) {
                            notifications.add(owner.matric, "seat", profile.matric, profile.name,
                                    ride.getPickup() + " to " + ride.getDestination());
                        }
                    } catch (IOException | InvalidRequestException exception) {
                        System.err.println("Ride booking was saved, but its notification could not be saved: "
                                + exception.getMessage());
                        warning = "Your seat is booked, but the ride owner couldn't be notified.";
                    }
                }
                return withWarning(rideJson(bookedRide, true), warning);
            } catch (IOException | InvalidRequestException exception) {
                try {
                    userRides.remove(rideId);
                } catch (IOException cleanupException) {
                    exception.addSuppressed(cleanupException);
                }
                throw exception;
            }
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the ride booking: " + exception.getMessage());
            return errorJson("Could not save the ride booking.");
        }
    }

    public synchronized String cancelRide(long rideId) {
        try {
            ProfileStore.Profile profile = requireCurrentProfile();
            RidePost ride = rides.find(rideId);
            if (!profile.matric.equals(ride.getOwnerMatric())) {
                throw new InvalidRequestException("You can only cancel a ride you posted.");
            }
            rides.remove(rideId);
            if (userRides.contains(rideId)) userRides.remove(rideId);
            return "{\"removed\":true}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not cancel ride: " + exception.getMessage());
            return errorJson("Could not remove the ride post.");
        }
    }

    public synchronized String createRideJson(String vehicle, String pickup, String destination, String date,
            String time, String seatValue, boolean luggage, String note) {
        try {
            ProfileStore.Profile profile = requireCurrentProfile();
            RidePost ride = rides.add(vehicle, pickup, destination, date,
                    time, seatValue, profile.name, profile.matric, luggage, note);
            return rideJson(ride, false);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the ride: " + exception.getMessage());
            return errorJson("Could not save the ride.");
        }
    }

    private static String profileJson(ProfileStore.Profile profile) {
        return "{"
                + "\"matric\":" + jsonString(profile.matric) + ","
                + "\"name\":" + jsonString(profile.name) + ","
                + "\"faculty\":" + jsonString(profile.faculty) + ","
                + "\"bio\":" + jsonString(profile.bio) + ","
                + "\"notifications\":" + profile.notifications + ","
                + "\"loggedIn\":" + !profile.matric.isEmpty()
                + "}";
    }

    private String rideJson(RidePost ride, boolean joined) {
        String luggage = ride.hasLuggage() ? "Room available" : "Not available";
        return "{"
                + "\"id\":" + ride.getId() + ","
                + "\"vehicle\":" + jsonString(ride.getVehicleType()) + ","
                + "\"pickup\":" + jsonString(ride.getPickup()) + ","
                + "\"destination\":" + jsonString(ride.getDestination()) + ","
                + "\"date\":" + jsonString(ride.getDate()) + ","
                + "\"time\":" + jsonString(ride.getTime()) + ","
                + "\"seats\":" + ride.getAvailableSeats() + ","
                + "\"status\":" + jsonString(ride.getStatus()) + ","
                + "\"joined\":" + joined + ","
                + "\"owned\":" + (!accounts.getCurrentMatric().isEmpty()
                        && accounts.getCurrentMatric().equals(ride.getOwnerMatric())) + ","
                + "\"driver\":" + jsonString(ride.getDriver()) + ","
                + "\"initials\":" + jsonString(initials(ride.getDriver())) + ","
                + "\"vehicleInfo\":" + jsonString(ride.getVehicleType()) + ","
                + "\"replies\":0,"
                + "\"luggage\":" + jsonString(luggage) + ","
                + "\"note\":" + jsonString(ride.getNote())
                + "}";
    }

    private ProfileStore.Profile requireCurrentProfile() throws IOException, InvalidRequestException {
        ProfileStore.Profile profile = accounts.current();
        if (profile.matric.isEmpty()) throw new InvalidRequestException("Sign up or log in before continuing.");
        return profile;
    }

    private ProfileStore.Profile findOtherAccount(String rawMatric, String currentMatric)
            throws IOException, InvalidRequestException {
        String matric = requiredMatric(rawMatric);
        if (matric.equals(currentMatric)) throw new InvalidRequestException("You cannot message yourself.");
        ProfileStore.Profile profile = accounts.find(matric);
        if (profile == null) throw new InvalidRequestException("That account does not exist.");
        return profile;
    }

    private static String initials(String name) {
        String[] parts = name.trim().split("\\s+");
        StringBuilder result = new StringBuilder();
        for (int index = 0; index < parts.length && index < 2; index++) {
            if (!parts[index].isEmpty()) result.append(Character.toUpperCase(parts[index].charAt(0)));
        }
        return result.toString();
    }

    private static String requiredText(String value, String label, int maxLength) throws InvalidRequestException {
        String cleanValue = value == null ? "" : value.trim();
        if (cleanValue.isEmpty()) throw new InvalidRequestException(label + " is required.");
        return validateText(cleanValue, label, maxLength);
    }

    private static String optionalText(String value, String label, int maxLength) throws InvalidRequestException {
        String cleanValue = value == null ? "" : value.trim();
        return cleanValue.isEmpty() ? "" : validateText(cleanValue, label, maxLength);
    }

    private static String optionalFaculty(String value, String previousFaculty) throws InvalidRequestException {
        String faculty = optionalText(value, "Faculty", 80);
        if (!faculty.isEmpty() && !faculty.equals(previousFaculty) && !isSupportedFaculty(faculty)) {
            throw new InvalidRequestException("Choose a faculty from the provided options.");
        }
        return faculty;
    }

    private static boolean isSupportedFaculty(String faculty) {
        for (String option : FACULTIES) {
            if (option.equals(faculty)) return true;
        }
        return false;
    }

    private static String withWarning(String json, String warning) {
        if (warning.isEmpty()) return json;
        return json.substring(0, json.length() - 1) + ",\"warning\":" + jsonString(warning) + "}";
    }

    private static String requiredMatric(String value) throws InvalidRequestException {
        String matric = value == null ? "" : value.trim();
        if (!AccountStore.isValidMatric(matric)) {
            throw new InvalidRequestException("Matric number must be exactly 8 digits.");
        }
        return matric;
    }

    private static String validateText(String value, String label, int maxLength) throws InvalidRequestException {
        if (value.length() > maxLength) throw new InvalidRequestException(label + " is too long.");
        for (int index = 0; index < value.length(); index++) {
            if (Character.isISOControl(value.charAt(index))) {
                throw new InvalidRequestException(label + " contains unsupported characters.");
            }
        }
        return value;
    }

    static String errorJson(String message) {
        return "{\"error\":" + jsonString(message) + "}";
    }

    static String jsonString(String value) {
        StringBuilder escaped = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> escaped.append("\\\"");
                case '\\' -> escaped.append("\\\\");
                case '\n' -> escaped.append("\\n");
                case '\r' -> escaped.append("\\r");
                case '\t' -> escaped.append("\\t");
                default -> {
                    if (character < 0x20) escaped.append(String.format("\\u%04x", (int) character));
                    else escaped.append(character);
                }
            }
        }
        return escaped.append('"').toString();
    }
}
