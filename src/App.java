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
        // Drop saved requests whose ride post was deleted, so the UI never
        // shows rides that cannot be resolved.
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

    public synchronized String registerAccount(String rawMatric, String rawName, String rawFaculty,
            String rawPassword) {
        try {
            ProfileStore.Profile profile = accounts.register(
                    rawMatric, requiredText(rawName, "Username", 32), optionalFaculty(rawFaculty, ""), "",
                    true, requiredText(rawPassword, "Password", 20));
            loadUserRideStore();
            return profileJson(profile);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not create the account: " + exception.getMessage());
            return errorJson("Could not create the account.");
        }
    }

    public synchronized String loginAccount(String rawMatric, String rawPassword) {
        try {
            ProfileStore.Profile profile = accounts.login(rawMatric, rawPassword);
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
                    notifications,
                    current.getPassword());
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
            json.append(rideJson(records[index]));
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
            return sendMessage(current, other, text, "");
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save message: " + exception.getMessage());
            return errorJson("Could not save the message.");
        }
    }

    public synchronized String getRideReplyRecipientJson(long rideId) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            RidePost ride = rides.find(rideId);
            if (ride.getOwnerMatric().isEmpty()) {
                throw new InvalidRequestException("This driver cannot receive HopIn messages.");
            }
            ProfileStore.Profile driver = findOtherAccount(ride.getOwnerMatric(), current.matric);
            return "{\"otherMatric\":" + jsonString(driver.matric) + "}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not find ride post driver: " + exception.getMessage());
            return errorJson("Could not open a conversation with the driver.");
        }
    }

    private String sendMessage(ProfileStore.Profile sender, ProfileStore.Profile recipient, String text,
            String extraFields) throws IOException, InvalidRequestException {
        MessageStore.Message message = messages.send(sender.matric, recipient.matric, text);
        String warning = "";
        try {
            notifications.add(recipient.matric, "message", sender.matric, sender.name, "");
        } catch (IOException | InvalidRequestException exception) {
            System.err.println("Message was saved, but its notification could not be saved: "
                    + exception.getMessage());
            warning = "Message sent, but its notification could not be saved.";
        }
        return withWarning("{\"sent\":true,\"sentAt\":" + message.sentAt + extraFields + "}", warning);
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
                json.append(rideJson(rides.find(id)));
                written++;
            } catch (InvalidRequestException exception) {
                System.err.println("A saved user ride has no ride post: " + id);
            }
        }
        return json.append(']').toString();
    }

    public synchronized String getRidePassengersJson(long rideId) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            RidePost ride = rides.find(rideId);
            if (!current.matric.equals(ride.getOwnerMatric())) {
                throw new InvalidRequestException("Only the ride owner can view passenger requests.");
            }
            File[] directories = userRideDirectory.listFiles();
            if (directories == null) throw new IOException("Could not read ride requests.");
            StringBuilder json = new StringBuilder("[");
            int written = 0;
            for (File directory : directories) {
                String matric = directory.getName();
                if (!directory.isDirectory() || !AccountStore.isValidMatric(matric)) continue;
                UserRideStore passengerRides = new UserRideStore(directory);
                for (UserRideStore.Entry entry : passengerRides.getEntries()) {
                    if (entry.rideId != rideId) continue;
                    if (written++ > 0) json.append(',');
                    json.append("{\"matric\":").append(jsonString(matric))
                            .append(",\"name\":").append(jsonString(entry.username))
                            .append(",\"status\":").append(jsonString(entry.status)).append('}');
                }
            }
            return json.append(']').toString();
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not load ride passengers: " + exception.getMessage());
            return errorJson("Could not load ride passengers.");
        }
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
                    json.append(rideJson(ride));
                } catch (InvalidRequestException exception) {
                    System.err.println("AI suggested a ride that no longer exists: " + answer.rideIds[index]);
                }
            }
        }
        return json.append("]}").toString();
    }

    // Picks up to MAX_ASSISTANT_RIDES rides with available seats today or later,
    // ranked by keyword overlap with the question, then by earliest pickup time.
    private synchronized AssistantService.Candidate[] findAssistantCandidates(String question) {
        if (isSmallTalk(question)) return new AssistantService.Candidate[0];
        RidePost[] records = rides.getAll();
        AssistantService.Candidate[] candidates = new AssistantService.Candidate[MAX_ASSISTANT_RIDES];
        int[] scores = new int[MAX_ASSISTANT_RIDES];
        int count = 0;
        LocalDate today = LocalDate.now();
        for (RidePost ride : records) {
            if (ride.getAvailableSeats() < 1 || LocalDate.parse(ride.getDate()).isBefore(today)) continue;
            int score = matchesQuestion(question, ride);
            // Insertion sort, highest score first; ties go to the earlier pickup.
            int position = count;
            while (position > 0 && (score > scores[position - 1]
                    || (score == scores[position - 1]
                            && pickupDateTime(ride).compareTo(pickupDateTime(candidates[position - 1])) < 0))) {
                position--;
            }
            if (position == MAX_ASSISTANT_RIDES) continue; // ranked below the top 25
            int last = Math.min(count, MAX_ASSISTANT_RIDES - 1);
            for (int shift = last; shift > position; shift--) {
                candidates[shift] = candidates[shift - 1];
                scores[shift] = scores[shift - 1];
            }
            candidates[position] = new AssistantService.Candidate(ride);
            scores[position] = score;
            if (count < MAX_ASSISTANT_RIDES) count++;
        }
        AssistantService.Candidate[] result = new AssistantService.Candidate[count];
        System.arraycopy(candidates, 0, result, 0, count);
        return result;
    }

    static boolean isSmallTalk(String question) {
        String normalized = question.trim().toLowerCase(Locale.ROOT).replaceAll("[.!?]+$", "");
        return normalized.equals("hi") || normalized.equals("hello") || normalized.equals("hey")
                || normalized.equals("good morning") || normalized.equals("good afternoon")
                || normalized.equals("good evening") || normalized.equals("thanks")
                || normalized.equals("thank you") || normalized.equals("who are you")
                || normalized.equals("what can you do");
    }

    static int matchesQuestion(String question, RidePost ride) {
        String searchable = (ride.getPickup() + " " + ride.getDestination() + " " + ride.getDate()
                + " " + ride.getTime() + " " + ride.getVehicleType()).toLowerCase(Locale.ROOT);
        String[] rideWords = searchable.split("[^\\p{L}\\p{N}]+");
        String[] words = question.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        int score = 0;
        for (int wordIndex = 0; wordIndex < words.length; wordIndex++) {
            String word = words[wordIndex];
            if (word.length() < 3) continue;
            boolean matchesRide = false;
            for (String rideWord : rideWords) {
                if (rideWord.equals(word)) {
                    matchesRide = true;
                    break;
                }
            }
            if (!matchesRide) continue;
            boolean repeated = false;
            for (int previous = 0; previous < wordIndex; previous++) {
                if (words[previous].equals(word)) {
                    repeated = true;
                    break;
                }
            }
            if (!repeated) score++;
        }
        return score;
    }

    private static String pickupDateTime(RidePost ride) {
        return ride.getDate() + "T" + ride.getTime();
    }

    private static String pickupDateTime(AssistantService.Candidate ride) {
        return ride.date + "T" + ride.time;
    }

    public synchronized String requestRide(long rideId) {
        try {
            ProfileStore.Profile profile = requireCurrentProfile();
            if (userRides.contains(rideId)) {
                throw new InvalidRequestException("You have already requested or joined this ride.");
            }
            if (userRides.getRideIds().length >= 2) {
                throw new InvalidRequestException("You can request a maximum of 2 rides at a time.");
            }
            RidePost ride = rides.find(rideId);
            if (ride.getOwnerMatric().isEmpty()) {
                throw new InvalidRequestException("This ride cannot receive account-based requests. Ask the driver to repost it.");
            }
            if (profile.matric.equals(ride.getOwnerMatric())) {
                throw new InvalidRequestException("You cannot request your own ride.");
            }
            if (ride.getAvailableSeats() < 1) throw new InvalidRequestException("This ride is full.");
            userRides.addPending(rideId, profile.name);
            // The request itself is already saved; only the driver notification
            // is best-effort, so a notification failure becomes a warning.
            String warning = "";
            try {
                ProfileStore.Profile owner = accounts.find(ride.getOwnerMatric());
                warning = notifyRideUser(owner, profile, "request",
                        ride.getPickup() + " to " + ride.getDestination(),
                        "Your request was saved, but the driver could not be notified.");
            } catch (IOException exception) {
                System.err.println("Ride request was saved, but the driver profile could not be read: "
                        + exception.getMessage());
                warning = "Your request was saved, but the driver could not be notified.";
            }
            return withWarning(rideJson(ride), warning);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not save the ride request: " + exception.getMessage());
            return errorJson("Could not save the ride request.");
        }
    }

    public synchronized String approveRideRequest(long rideId, String rawPassengerMatric) {
        try {
            ProfileStore.Profile owner = requireRideOwner(rideId);
            String passengerMatric = requiredMatric(rawPassengerMatric);
            UserRideStore passengerRides = new UserRideStore(new File(userRideDirectory, passengerMatric));
            if (!"PENDING".equals(passengerRides.getStatus(rideId))) {
                throw new InvalidRequestException("This ride request is no longer pending.");
            }
            ProfileStore.Profile passenger = accounts.find(passengerMatric);
            if (passenger == null) throw new InvalidRequestException("The requesting account no longer exists.");
            RidePost ride = rides.find(rideId);
            if (ride.getAvailableSeats() < 1) throw new InvalidRequestException("This ride is full.");

            rides.bookSeat(rideId);
            // If saving the approval fails, put the booked seat back unless the
            // same passenger is already approved from an earlier write.
            try {
                passengerRides.approve(rideId);
            } catch (IOException | InvalidRequestException exception) {
                try {
                    rides.restoreBookedSeat(rideId, hasApprovedPassenger(rideId, passengerMatric));
                } catch (IOException | InvalidRequestException rollbackException) {
                    exception.addSuppressed(rollbackException);
                }
                throw exception;
            }
            String warning = notifyRideUser(passenger, owner, "approved",
                    ride.getPickup() + " to " + ride.getDestination(),
                    "The passenger was approved, but could not be notified.");
            return withWarning("{\"approved\":true}", warning);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not approve ride request: " + exception.getMessage());
            return errorJson("Could not approve the ride request.");
        }
    }

    public synchronized String declineRideRequest(long rideId, String rawPassengerMatric) {
        try {
            ProfileStore.Profile owner = requireRideOwner(rideId);
            String passengerMatric = requiredMatric(rawPassengerMatric);
            UserRideStore passengerRides = new UserRideStore(new File(userRideDirectory, passengerMatric));
            if (!"PENDING".equals(passengerRides.getStatus(rideId))) {
                throw new InvalidRequestException("This ride request is no longer pending.");
            }
            RidePost ride = rides.find(rideId);
            ProfileStore.Profile passenger = accounts.find(passengerMatric);
            passengerRides.remove(rideId);
            String warning = notifyRideUser(passenger, owner, "declined",
                    ride.getPickup() + " to " + ride.getDestination(),
                    "The request was declined, but the passenger could not be notified.");
            return withWarning("{\"declined\":true}", warning);
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not decline ride request: " + exception.getMessage());
            return errorJson("Could not decline the ride request.");
        }
    }

    public synchronized String leaveRide(long rideId) {
        try {
            ProfileStore.Profile current = requireCurrentProfile();
            String status = userRides.getStatus(rideId);
            if (status == null) throw new InvalidRequestException("You have no request or booking for this ride.");
            if ("APPROVED".equals(status)) {
                rides.restoreBookedSeat(rideId, hasApprovedPassenger(rideId, current.matric));
            }
            try {
                userRides.remove(rideId);
            } catch (IOException exception) {
                if ("APPROVED".equals(status)) {
                    try {
                        rides.bookSeat(rideId);
                    } catch (IOException | InvalidRequestException rollbackException) {
                        exception.addSuppressed(rollbackException);
                    }
                }
                throw exception;
            }
            return "{\"left\":true}";
        } catch (InvalidRequestException exception) {
            return errorJson(exception.getMessage());
        } catch (IOException exception) {
            System.err.println("Could not leave ride: " + exception.getMessage());
            return errorJson("Could not leave the ride.");
        }
    }

    private boolean hasApprovedPassenger(long rideId, String excludingMatric) throws IOException {
        File[] directories = userRideDirectory.listFiles();
        if (directories == null) throw new IOException("Could not read ride bookings.");
        for (File directory : directories) {
            String matric = directory.getName();
            if (!directory.isDirectory() || !AccountStore.isValidMatric(matric) || matric.equals(excludingMatric)) {
                continue;
            }
            for (UserRideStore.Entry entry : new UserRideStore(directory).getEntries()) {
                if (entry.rideId == rideId && "APPROVED".equals(entry.status)) return true;
            }
        }
        return false;
    }

    public synchronized String cancelRide(long rideId) {
        try {
            requireRideOwner(rideId);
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

    private ProfileStore.Profile requireRideOwner(long rideId) throws IOException, InvalidRequestException {
        ProfileStore.Profile current = requireCurrentProfile();
        RidePost ride = rides.find(rideId);
        if (!current.matric.equals(ride.getOwnerMatric())) {
            throw new InvalidRequestException("Only the ride owner can manage this ride.");
        }
        return current;
    }

    private String notifyRideUser(ProfileStore.Profile recipient, ProfileStore.Profile sender, String type,
            String context, String failureWarning) {
        if (recipient == null) return failureWarning;
        if (!recipient.notifications) return "";
        try {
            notifications.add(recipient.matric, type, sender.matric, sender.name, context);
            return "";
        } catch (IOException | InvalidRequestException exception) {
            System.err.println("Ride update was saved, but its notification could not be saved: "
                    + exception.getMessage());
            return failureWarning;
        }
    }

    public synchronized String createRideJson(String vehicle, String pickup, String destination, String date,
            String time, String seatValue, boolean luggage, String note, String numberplate) {
        try {
            ProfileStore.Profile profile = requireCurrentProfile();
            RidePost ride = rides.add(vehicle, pickup, destination, date,
                    time, seatValue, profile.name, numberplate, profile.matric, luggage, note);
            return rideJson(ride);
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

    private String rideJson(RidePost ride) {
        String luggage = ride.hasLuggage() ? "Room available" : "Not available";
        String rideRequestStatus = userRides.getStatus(ride.getId());
        boolean joined = "APPROVED".equals(rideRequestStatus);
        boolean requested = "PENDING".equals(rideRequestStatus);
        boolean owned = !accounts.getCurrentMatric().isEmpty()
                && accounts.getCurrentMatric().equals(ride.getOwnerMatric());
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
                + "\"requested\":" + requested + ","
                + "\"owned\":" + owned + ","
                + "\"canRequest\":" + (!owned && !ride.getOwnerMatric().isEmpty()) + ","
                + "\"canReply\":" + (!owned && !ride.getOwnerMatric().isEmpty()) + ","
                + "\"driver\":" + jsonString(ride.getDriver()) + ","
                + "\"numberplate\":" + jsonString(ride.getNumberplate()) + ","
                + "\"initials\":" + jsonString(initials(ride.getDriver())) + ","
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

    // Splices a "warning" field into a JSON object that ends with "}".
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
