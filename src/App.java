import java.io.IOException;
import java.io.File;

// Portable Java backend. Android will expose these methods through its WebView bridge adapter.
// The JSON strings returned here are the contract consumed by window.HopIn in index.html.
public final class App {
    private final ProfileStore profiles;
    private final RideStore rides;

    public App(File privateDataDirectory) throws IOException {
        profiles = new ProfileStore(new File(privateDataDirectory, "profile.txt"));
        rides = new RideStore(new File(privateDataDirectory, "rides.txt"));
    }

    public synchronized String getProfileJson() {
        try {
            return "{\"name\":" + jsonString(profiles.readName()) + "}";
        } catch (IOException exception) {
            System.err.println("Could not read the saved profile: " + exception.getMessage());
            return errorJson("Could not read the saved profile.");
        }
    }

    public synchronized String saveProfile(String rawName) {
        try {
            String name = requiredText(rawName, "Name", 32);
            profiles.saveName(name);
            return "{\"name\":" + jsonString(name) + "}";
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
            json.append(rideJson(records[index]));
        }
        return json.append(']').toString();
    }

    public synchronized String createRideJson(String vehicle, String pickup, String destination, String date,
            String time, String seatValue, boolean luggage, String note) {
        try {
            String driver = profiles.readName();
            if (driver.isEmpty()) throw new InvalidRequestException("Create a profile before posting a ride.");
            RidePost ride = rides.add(vehicle, pickup, destination, date, time,
                    seatValue, driver, luggage, note);
            return rideJson(ride);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the ride: " + exception.getMessage());
            return errorJson("Could not save the ride.");
        }
    }

    private static String rideJson(RidePost ride) {
        String luggage = ride.hasLuggage() ? "Room available" : "Not available";
        return "{"
                + "\"id\":" + ride.getId() + ","
                + "\"vehicle\":" + jsonString(ride.getVehicleType()) + ","
                + "\"pickup\":" + jsonString(ride.getPickup()) + ","
                + "\"destination\":" + jsonString(ride.getDestination()) + ","
                + "\"date\":" + jsonString(ride.getDate()) + ","
                + "\"time\":" + jsonString(ride.getTime()) + ","
                + "\"seats\":" + ride.getAvailableSeats() + ","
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
        if (cleanValue.length() > maxLength) throw new InvalidRequestException(label + " is too long.");
        for (int index = 0; index < cleanValue.length(); index++) {
            if (Character.isISOControl(cleanValue.charAt(index))) {
                throw new InvalidRequestException(label + " contains unsupported characters.");
            }
        }
        return cleanValue;
    }

    private static String errorJson(String message) {
        return "{\"error\":" + jsonString(message) + "}";
    }

    private static String jsonString(String value) {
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
                    if (character < 0x20) {
                        escaped.append(String.format("\\u%04x", (int) character));
                    } else {
                        escaped.append(character);
                    }
                }
            }
        }
        return escaped.append('"').toString();
    }
}
