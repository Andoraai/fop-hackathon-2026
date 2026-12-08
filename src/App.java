import java.io.IOException;
import java.io.File;

// Portable Java backend. Android will expose these methods through its WebView bridge adapter.
// The JSON strings returned here are the contract consumed by window.HopIn in index.html.
public final class App {
    private final ProfileStore profiles;
    private final RideStore rides;
    private final SeatRequestStore seatRequests;
    private final MessageStore messages;
    private final NotificationStore notifications;

    public App(File privateDataDirectory) throws IOException {
        profiles = new ProfileStore(new File(privateDataDirectory, "profile.txt"));
        rides = new RideStore(new File(privateDataDirectory, "rides.txt"));
        seatRequests = new SeatRequestStore(new File(privateDataDirectory, "seat_requests.txt"));
        messages = new MessageStore(new File(privateDataDirectory, "messages.txt"));
        notifications = new NotificationStore(new File(privateDataDirectory, "notifications.txt"));
    }

    public synchronized String getProfileJson() {
        try {
            String[] fields = profiles.readFields();
            return "{\"name\":" + jsonString(fields[0])
                    + ",\"faculty\":" + jsonString(fields[1])
                    + ",\"matric\":" + jsonString(fields[2]) + "}";
        } catch (IOException exception) {
            System.err.println("Could not read the saved profile: " + exception.getMessage());
            return errorJson("Could not read the saved profile.");
        }
    }

    // Public profile of the person you are chatting with, used by the
    // contact-info card on the chat screen so you can verify who is who.
    public synchronized String getPeerProfileJson(String rawName) {
        try {
            String name = requiredText(rawName, "Contact name", 32);
            String[] fields = profiles.readFieldsByName(name);
            if (fields[0].isEmpty()) {
                throw new InvalidRequestException("That user does not have a profile.");
            }
            return "{\"name\":" + jsonString(fields[0])
                    + ",\"faculty\":" + jsonString(fields[1])
                    + ",\"matric\":" + jsonString(fields[2]) + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not read the peer profile: " + exception.getMessage());
            return errorJson("Could not read the contact profile.");
        }
    }

    // Logs in an existing user by matric number. Only the matric number is
    // needed because the full profile was saved at sign-up and never deleted.
    public synchronized String loginJson(String rawMatric) {
        try {
            String matric = requiredText(rawMatric, "Matric number", 20);
            ProfileStore.Profile profile = profiles.find(matric);
            if (profile == null) {
                throw new InvalidRequestException("No account found for that matric number. Sign up first.");
            }
            profiles.setSession(profile.matric);
            return "{\"name\":" + jsonString(profile.name)
                    + ",\"faculty\":" + jsonString(profile.faculty)
                    + ",\"matric\":" + jsonString(profile.matric) + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not sign in: " + exception.getMessage());
            return errorJson("Could not sign in.");
        }
    }

    // Signs the current user out (rides and all profiles stay saved on disk).
    public synchronized String logoutJson() {
        try {
            profiles.clearSession();
            return "{\"ok\":true}";
        } catch (IOException exception) {
            System.err.println("Could not sign out: " + exception.getMessage());
            return errorJson("Could not sign out.");
        }
    }

    // Saves the display name, faculty, and matric number entered at sign-up
    // or on the profile screen, then signs that user in. If the matric number
    // already exists, the profile is updated instead of duplicated.
    public synchronized String saveProfile(String rawName, String rawFaculty, String rawMatric) {
        try {
            String name = requiredText(rawName, "Name", 32);
            String faculty = optionalText(rawFaculty, "Faculty", 60);
            String matric = requiredText(rawMatric, "Matric number", 20);
            if (!matric.matches("[A-Za-z0-9/-]+")) {
                throw new InvalidRequestException("Matric number can only contain letters, digits, dashes, and slashes.");
            }
            profiles.save(name, faculty, matric);
            profiles.setSession(matric);
            return "{\"name\":" + jsonString(name) + ",\"faculty\":" + jsonString(faculty)
                    + ",\"matric\":" + jsonString(matric) + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the profile: " + exception.getMessage());
            return errorJson("Could not save the profile.");
        }
    }

    // Backwards-compatible single-argument save used by older callers.
    public synchronized String saveProfile(String rawName) {
        return saveProfile(rawName, null, null);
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
            String[] profileFields = profiles.readFields();
            RidePost ride = rides.add(vehicle, pickup, destination, date, time,
                    seatValue, driver, profileFields[1], profileFields[2], luggage, note);
            return rideJson(ride);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the ride: " + exception.getMessage());
            return errorJson("Could not save the ride.");
        }
    }

    // Rider closes their own ride after the passenger is picked up; the offer
    // then stops accepting seat requests.
    public synchronized String closeRideJson(long rideId) {
        try {
            String user = profiles.readName();
            if (user.isEmpty()) throw new InvalidRequestException("Create a profile first.");
            rides.close(rideId, user);
            return "{\"ok\":true,\"id\":" + rideId + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not close the ride: " + exception.getMessage());
            return errorJson("Could not close the ride.");
        }
    }

    // Passenger asks the rider for a seat on a posted ride. Saves the request,
    // notifies the rider, and opens a chat thread between the two users.
    public synchronized String requestSeatJson(long rideId, String rawMessage) {
        try {
            String passenger = profiles.readName();
            if (passenger.isEmpty()) throw new InvalidRequestException("Create a profile first.");
            RidePost ride = rides.findById(rideId);
            if (ride == null) throw new InvalidRequestException("That ride no longer exists.");
            if (ride.getDriver().equals(passenger)) {
                throw new InvalidRequestException("You cannot request a seat on your own ride.");
            }
            if (ride.isClosed()) {
                throw new InvalidRequestException("This ride offer has been closed by the rider and is no longer accepting requests.");
            }
            if (ride.getAvailableSeats() < 1) {
                throw new InvalidRequestException("This ride has no seats left.");
            }
            String message = requiredText(rawMessage, "Request message", 220);
            SeatRequestStore.SeatRequest request =
                    seatRequests.add(rideId, passenger, ride.getDriver(), message);

            // The rider is notified that a seat was requested.
            notifications.add("seat", ride.getDriver(), passenger, Long.toString(rideId));

            // A chat thread opens with the request as the first message so both
            // users can keep talking in the Messages section.
            messages.add(rideId, passenger, ride.getDriver(), "[Seat request] " + message);
            notifications.add("message", ride.getDriver(), passenger, "");

            StringBuilder json = new StringBuilder("{");
            json.append("\"passenger\":").append(jsonString(passenger)).append(',');
            json.append("\"driver\":").append(jsonString(ride.getDriver())).append(',');
            json.append("\"rideId\":").append(rideId).append(',');
            json.append("\"unread\":").append(notifications.unreadCount(ride.getDriver()));
            return json.append('}').toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the seat request: " + exception.getMessage());
            return errorJson("Could not save the seat request.");
        }
    }

    // Unread notification list for the signed-in user (used by the bell icon).
    public synchronized String getNotificationsJson() {
        try {
            String user = profiles.readName();
            if (user.isEmpty()) return "[]";
            NotificationStore.Notification[] items = notifications.getFor(user);
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < items.length; index++) {
                if (index > 0) json.append(',');
                json.append("{")
                        .append("\"type\":").append(jsonString(items[index].getType())).append(',')
                        .append("\"from\":").append(jsonString(items[index].getContext1())).append(',')
                        .append("\"rideId\":").append(jsonString(items[index].getContext2())).append(',')
                        .append("\"time\":").append(jsonString(items[index].getTimestamp())).append(',')
                        .append("\"read\":").append(items[index].isRead())
                        .append('}');
            }
            return json.append(']').toString();
        } catch (IOException exception) {
            System.err.println("Could not read notifications: " + exception.getMessage());
            return errorJson("Could not read notifications.");
        }
    }

    public synchronized String markNotificationsReadJson() {
        try {
            String user = profiles.readName();
            if (!user.isEmpty()) notifications.markAllRead(user);
            return "{\"ok\":true}";
        } catch (IOException exception) {
            System.err.println("Could not update notifications: " + exception.getMessage());
            return errorJson("Could not update notifications.");
        }
    }

    // Seat requests addressed to the signed-in rider.
    public synchronized String getSeatRequestsJson() {
        try {
            String driver = profiles.readName();
            if (driver.isEmpty()) return "[]";
            SeatRequestStore.SeatRequest[] items = seatRequests.getForDriver(driver);
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < items.length; index++) {
                if (index > 0) json.append(',');
                RidePost ride = rides.findById(items[index].getRideId());
                json.append("{")
                        .append("\"passenger\":").append(jsonString(items[index].getPassenger())).append(',')
                        .append("\"initials\":").append(jsonString(initials(items[index].getPassenger()))).append(',')
                        .append("\"rideId\":").append(items[index].getRideId()).append(',')
                        .append("\"rideLabel\":").append(jsonString(ride == null
                                ? "Removed ride"
                                : ride.getPickup() + " to " + ride.getDestination())).append(',')
                        .append("\"message\":").append(jsonString(items[index].getMessage())).append(',')
                        .append("\"time\":").append(jsonString(items[index].getTimestamp()))
                        .append('}');
            }
            return json.append(']').toString();
        } catch (IOException exception) {
            System.err.println("Could not read seat requests: " + exception.getMessage());
            return errorJson("Could not read seat requests.");
        }
    }

    // Every conversation the signed-in user participates in, with the latest
    // message preview and unread-message count per conversation.
    public synchronized String getConversationsJson() {
        try {
            String user = profiles.readName();
            if (user.isEmpty()) return "[]";
            MessageStore.Message[] all = messages.getAll();
            String[] partners = new String[all.length];
            long[] rideIds = new long[all.length];
            String[] previews = new String[all.length];
            String[] times = new String[all.length];
            int[] unread = new int[all.length];
            int conversationCount = 0;

            // Plain arrays with a counter, per the no-collections rule.
            for (int index = 0; index < all.length; index++) {
                MessageStore.Message message = all[index];
                boolean involvesUser = message.getSender().equals(user) || message.getRecipient().equals(user);
                if (!involvesUser) continue;
                String partner = message.getSender().equals(user)
                        ? message.getRecipient() : message.getSender();
                int found = -1;
                for (int scan = 0; scan < conversationCount; scan++) {
                    if (partners[scan].equals(partner)) {
                        found = scan;
                        break;
                    }
                }
                if (found == -1) {
                    found = conversationCount++;
                    partners[found] = partner;
                    rideIds[found] = message.getRideId();
                    unread[found] = 0;
                }
                previews[found] = message.getText();
                times[found] = message.getTimestamp();
                if (message.getRecipient().equals(user)) unread[found]++;
            }

            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < conversationCount; index++) {
                if (index > 0) json.append(',');
                json.append("{")
                        .append("\"person\":").append(jsonString(partners[index])).append(',')
                        .append("\"initials\":").append(jsonString(initials(partners[index]))).append(',')
                        .append("\"rideId\":").append(rideIds[index]).append(',')
                        .append("\"preview\":").append(jsonString(previews[index])).append(',')
                        .append("\"time\":").append(jsonString(times[index])).append(',')
                        .append("\"unread\":").append(unread[index])
                        .append('}');
            }
            return json.append(']').toString();
        } catch (IOException exception) {
            System.err.println("Could not read conversations: " + exception.getMessage());
            return errorJson("Could not read conversations.");
        }
    }

    // Full chat history between the signed-in user and one other person.
    public synchronized String getMessagesJson(String rawPartner) {
        try {
            String user = profiles.readName();
            if (user.isEmpty()) throw new InvalidRequestException("Create a profile first.");
            String partner = requiredText(rawPartner, "Contact name", 32);
            MessageStore.Message[] items = messages.getBetween(user, partner);
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < items.length; index++) {
                if (index > 0) json.append(',');
                boolean mine = items[index].getSender().equals(user);
                json.append("{")
                        .append("\"mine\":").append(mine).append(',')
                        .append("\"text\":").append(jsonString(items[index].getText())).append(',')
                        .append("\"time\":").append(jsonString(items[index].getTimestamp()))
                        .append('}');
            }
            return json.append(']').toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not read messages: " + exception.getMessage());
            return errorJson("Could not read messages.");
        }
    }

    // Sends a chat message to another user and notifies them.
    public synchronized String sendMessageJson(String rawRecipient, String rawText) {
        try {
            String sender = profiles.readName();
            if (sender.isEmpty()) throw new InvalidRequestException("Create a profile first.");
            String recipient = requiredText(rawRecipient, "Contact name", 32);
            String text = requiredText(rawText, "Message", 500);
            MessageStore.Message message = messages.add(0, sender, recipient, text);
            notifications.add("message", recipient, sender, "");
            return "{"
                    + "\"mine\":true,"
                    + "\"text\":" + jsonString(message.getText()) + ","
                    + "\"time\":" + jsonString(message.getTimestamp())
                    + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the message: " + exception.getMessage());
            return errorJson("Could not save the message.");
        }
    }

    // Profile statistics: rides the user has shared and trips they have joined
    // (seat requests they made). Zero when the user has none.
    public synchronized String getStatsJson() {
        try {
            String user = profiles.readName();
            int shared = 0;
            int joined = 0;
            if (!user.isEmpty()) {
                RidePost[] allRides = rides.getAll();
                for (int index = 0; index < allRides.length; index++) {
                    if (allRides[index].getDriver().equals(user)) shared++;
                }
                joined = countRequestsByPassenger(user);
            }
            return "{\"shared\":" + shared + ",\"joined\":" + joined + "}";
        } catch (IOException exception) {
            System.err.println("Could not read the stats: " + exception.getMessage());
            return errorJson("Could not read the stats.");
        }
    }

    private synchronized int countRequestsByPassenger(String user) {
        SeatRequestStore.SeatRequest[] all = seatRequests.getAll();
        int total = 0;
        for (int index = 0; index < all.length; index++) {
            if (all[index].getPassenger().equals(user)) total++;
        }
        return total;
    }

    // Answers a free-form question using the offline AssistantEngine and the
    // current ride data, so the assistant can search rides through chat.
    public synchronized String askAssistantJson(String rawQuestion) {
        try {
            String[] fields = profiles.readFields();
            String answer = AssistantEngine.answer(rawQuestion, rides.getAll(), fields[0]);
            return "{\"answer\":" + jsonString(answer) + "}";
        } catch (IOException exception) {
            System.err.println("Could not read the profile for the assistant: " + exception.getMessage());
            return errorJson("Could not read the profile.");
        }
    }

    private String rideJson(RidePost ride) {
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
                + "\"driverFaculty\":" + jsonString(ride.getDriverFaculty()) + ","
                + "\"driverMatric\":" + jsonString(ride.getDriverMatric()) + ","
                + "\"initials\":" + jsonString(initials(ride.getDriver())) + ","
                + "\"vehicleInfo\":" + jsonString(ride.getVehicleType()) + ","
                + "\"replies\":" + this.messages.countForRide(ride.getId()) + ","
                + "\"luggage\":" + jsonString(luggage) + ","
                + "\"note\":" + jsonString(ride.getNote()) + ","
                + "\"closed\":" + ride.isClosed()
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

    // Optional field: trimmed and length-checked, but an empty value is allowed.
    private static String optionalText(String value, String label, int maxLength) throws InvalidRequestException {
        String cleanValue = value == null ? "" : value.trim();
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
