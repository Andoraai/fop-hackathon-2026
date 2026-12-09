import java.io.File;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Locale;

// Coordinates local profile, ride, and booking storage for the HTTP server.
public final class App {
    private static final int MAX_ASSISTANT_RIDES = 25;
    private final ProfileStore profiles;
    private final RideStore rides;
    private final UserRideStore userRides;
    private final AssistantService assistant = new AssistantService();

    public App(File privateDataDirectory) throws IOException {
        if (privateDataDirectory == null) {
            throw new IllegalArgumentException("The private data directory must not be null.");
        }
        profiles = new ProfileStore(new File(privateDataDirectory, "userProfile/profile.txt"));
        rides = new RideStore(new File(privateDataDirectory, "ridePosts"));
        userRides = new UserRideStore(new File(privateDataDirectory, "userRideDetails"));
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
            return profileJson(profiles.read());
        } catch (IOException exception) {
            System.err.println("Could not read the saved profile: " + exception.getMessage());
            return errorJson("Could not read the saved profile.");
        }
    }

    public synchronized String saveProfile(String rawName, String faculty, String bio, boolean notifications) {
        try {
            ProfileStore.Profile profile = new ProfileStore.Profile(
                    requiredText(rawName, "Name", 32),
                    optionalText(faculty, "Faculty", 80),
                    optionalText(bio, "About you", 180),
                    notifications);
            profiles.save(profile);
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
            String username = profiles.read().name;
            if (username.isEmpty()) throw new InvalidRequestException("Create a profile before joining a ride.");
            if (userRides.contains(rideId)) throw new InvalidRequestException("You have already joined this ride.");
            if (userRides.getRideIds().length >= 2) {
                throw new InvalidRequestException("You can join a maximum of 2 rides.");
            }

            RidePost ride = rides.find(rideId);
            if (ride.getDriver().equals(username)) {
                throw new InvalidRequestException("You cannot join your own ride.");
            }
            if (ride.getAvailableSeats() < 1) throw new InvalidRequestException("This ride is full.");
            userRides.add(rideId, username);
            try {
                return rideJson(rides.bookSeat(rideId), true);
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

    public synchronized String createRideJson(String vehicle, String pickup, String destination, String date,
            String time, String seatValue, boolean luggage, String note) {
        try {
            String driver = profiles.read().name;
            if (driver.isEmpty()) throw new InvalidRequestException("Create a profile before posting a ride.");
            RidePost ride = rides.add(vehicle, pickup, destination, date,
                    time, seatValue, driver, luggage, note);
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
                + "\"name\":" + jsonString(profile.name) + ","
                + "\"faculty\":" + jsonString(profile.faculty) + ","
                + "\"bio\":" + jsonString(profile.bio) + ","
                + "\"notifications\":" + profile.notifications
                + "}";
    }

    private static String rideJson(RidePost ride, boolean joined) {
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
                + "\"driver\":" + jsonString(ride.getDriver()) + ","
                + "\"initials\":" + jsonString(initials(ride.getDriver())) + ","
                + "\"vehicleInfo\":" + jsonString(ride.getVehicleType()) + ","
                + "\"replies\":0,"
                + "\"luggage\":" + jsonString(luggage) + ","
                + "\"note\":" + jsonString(ride.getNote())
                + "}";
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
