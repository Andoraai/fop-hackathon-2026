import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

public final class AccountMessagingTest {
    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("hopin-account-test");
        try {
            testAccountsMessagesAndRideOwnership(data.toFile());
            testRideRequestLimit();
            testLegacyRideBooking();
            testLegacyRideFileFormats();
            System.out.println("Account and messaging tests passed.");
        } finally {
            deleteRecursively(data.toFile());
        }
    }

    private static void testAccountsMessagesAndRideOwnership(File data) throws Exception {
        App app = new App(data);
        check(app.getAccountsJson().contains("\"error\""));
        check(app.registerAccount("1234567", "Alice", "Faculty of Science", "pass").contains("\"error\""));
        check(app.registerAccount("12345678", "Alice", "Faculty of Science", "pass").contains("\"loggedIn\":true"));
        check(app.registerAccount("12345678", "Another Alice", "Faculty of Science", "pass").contains("\"error\""));

        app.logout();
        check(app.loginAccount("99999999", "pass").contains("\"error\""));
        check(app.registerAccount("87654321", "alice", "Faculty of Science", "pass").contains("\"error\""));
        check(app.registerAccount("87654321", "Bob", "Science", "pass").contains("\"error\""));
        check(app.registerAccount("87654321", "Bob", "Faculty of Business and Economics", "pass")
                .contains("\"loggedIn\":true"));
        check(app.getAccountsJson().contains("Alice"));
        check(app.sendMessageJson("12345678", "Hello from Bob").contains("\"sent\":true"));
        check(app.getUnreadCountsJson().contains("\"messages\":0"));
        check(app.getConversationJson("12345678").contains("\"mine\":true"));

        check(!app.createRideJson("car", "UM Central", "KL Sentral", "2030-01-15", "09:30",
                "2", false, "", "WXY1234").contains("\"error\""));
        check(app.getRidesJson().contains("\"owned\":true"));
        check(app.logout().contains("\"loggedIn\":false"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        check(app.getUnreadCountsJson().contains("\"messages\":1"));
        check(app.getUnreadCountsJson().contains("\"notifications\":1"));
        check(app.getConversationJson("87654321").contains("Hello from Bob"));
        check(app.getConversationJson("87654321").contains("\"mine\":false"));
        check(app.getUnreadCountsJson().contains("\"messages\":0"));
        check(app.getNotificationsJson().contains("\"type\":\"message\""));
        check(app.markNotificationsReadJson().contains("\"ok\":true"));
        check(app.getUnreadCountsJson().contains("\"notifications\":0"));
        check(app.saveProfile("12345678", "bOb", "Faculty of Science", "Local demo profile", false)
                .contains("\"error\""));
        check(app.saveProfile("12345678", "Alice", "Faculty of Science", "Local demo profile", true)
                .contains("\"faculty\":\"Faculty of Science\""));
        check(app.getRideReplyRecipientJson(1).contains("\"otherMatric\":\"87654321\""));
        check(!app.getConversationJson("87654321").contains("[Replied to your post]"));
        check(app.sendMessageJson("87654321", "[Replied to your post] I have room to join.")
                .contains("\"sent\":true"));
        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        check(app.getConversationJson("12345678").contains("[Replied to your post]"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        String request = app.requestRide(1);
        check(request.contains("\"requested\":true"));
        check(request.contains("\"joined\":false"));
        check(request.contains("\"seats\":2"));
        check(app.getUserRidesJson().contains("\"requested\":true"));
        check(app.getRidePassengersJson(1).contains("\"error\""));
        check(app.approveRideRequest(1, "12345678").contains("\"error\""));
        check(app.cancelRide(1).contains("\"error\""));
        check(app.getRidesJson().contains("\"id\":1"));

        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        check(app.getRidePassengersJson(1).contains("\"status\":\"PENDING\""));
        check(app.declineRideRequest(1, "12345678").contains("\"declined\":true"));
        check(app.getRidesJson().contains("\"seats\":2"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        check("[]".equals(app.getUserRidesJson()));
        check(app.getNotificationsJson().contains("\"type\":\"declined\""));
        check(app.requestRide(1).contains("\"requested\":true"));
        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        check(app.approveRideRequest(1, "12345678").contains("\"approved\":true"));
        check(app.getRidePassengersJson(1).contains("\"status\":\"APPROVED\""));
        check(app.getRidesJson().contains("\"seats\":1"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        check(app.getUserRidesJson().contains("\"joined\":true"));
        check(app.getNotificationsJson().contains("\"type\":\"approved\""));
        check(app.leaveRide(1).contains("\"left\":true"));
        check("[]".equals(app.getUserRidesJson()));
        check(app.getRidesJson().contains("\"seats\":2"));
        check(app.getRidesJson().contains("\"status\":\"AVAILABLE\""));

        check(app.logout().contains("\"loggedIn\":false"));
        check(app.registerAccount("55555555", "Charlie", "Faculty of Science", "pass")
                .contains("\"loggedIn\":true"));
        check(app.requestRide(1).contains("\"requested\":true"));
        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        check(app.approveRideRequest(1, "55555555").contains("\"approved\":true"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        check(app.requestRide(1).contains("\"requested\":true"));
        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        check(app.approveRideRequest(1, "12345678").contains("\"approved\":true"));
        check(app.getRidesJson().contains("\"seats\":0"));
        check(app.loginAccount("12345678", "pass").contains("\"loggedIn\":true"));
        check(app.leaveRide(1).contains("\"left\":true"));
        check(app.getRidesJson().contains("\"seats\":1"));
        check(app.getRidesJson().contains("\"status\":\"JOINED\""));
        check(app.loginAccount("55555555", "pass").contains("\"loggedIn\":true"));
        check(app.leaveRide(1).contains("\"left\":true"));
        check(app.getRidesJson().contains("\"seats\":2"));
        check(app.getRidesJson().contains("\"status\":\"AVAILABLE\""));

        check(app.loginAccount("87654321", "pass").contains("\"loggedIn\":true"));
        App reloaded = new App(data);
        check(reloaded.getProfileJson().contains("\"matric\":\"87654321\""));
        check(reloaded.getConversationJson("12345678").contains("Hello from Bob"));
        check(reloaded.getUnreadCountsJson().contains("\"notifications\":5"));
        check(reloaded.getNotificationsJson().contains("\"type\":\"request\""));
        check(reloaded.markNotificationsReadJson().contains("\"ok\":true"));
        check(reloaded.getUnreadCountsJson().contains("\"notifications\":0"));
        check("[]".equals(reloaded.getUserRidesJson()));
        check(reloaded.cancelRide(1).contains("\"removed\":true"));
        check("[]".equals(reloaded.getRidesJson()));
        check(!new File(new File(data, "ridePosts"), "1.txt").exists());
        check(reloaded.loginAccount("12345678", "pass").contains("\"faculty\":\"Faculty of Science\""));
        check(reloaded.getProfileJson().contains("\"bio\":\"Local demo profile\""));
        check(reloaded.getUnreadCountsJson().contains("\"messages\":0"));
    }

    private static void testRideRequestLimit() throws Exception {
        Path data = Files.createTempDirectory("hopin-ride-limit-test");
        try {
            App app = new App(data.toFile());
            check(app.registerAccount("11111111", "Driver", "Faculty of Science", "pass").contains("\"loggedIn\":true"));
            for (int ride = 0; ride < 3; ride++) {
                check(!app.createRideJson("car", "UM Central", "KL Sentral", "2030-01-15", "09:30",
                        "2", false, "", "WXY1234").contains("\"error\""));
            }
            app.logout();
            check(app.registerAccount("22222222", "Passenger", "Faculty of Science", "pass").contains("\"loggedIn\":true"));
            check(app.requestRide(1).contains("\"requested\":true"));
            check(app.requestRide(2).contains("\"requested\":true"));
            check(app.requestRide(3).contains("\"error\""));
            check(app.leaveRide(1).contains("\"left\":true"));
            check(app.requestRide(3).contains("\"requested\":true"));
        } finally {
            deleteRecursively(data.toFile());
        }
    }

    private static void testLegacyRideBooking() throws Exception {
        Path data = Files.createTempDirectory("hopin-legacy-ride-test");
        try {
            File passengerFolder = new File(data.toFile(), "userRideDetails");
            check(passengerFolder.mkdirs());
            Files.writeString(new File(passengerFolder, "7.txt").toPath(),
                    "7\tPassenger\t1" + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8);
            UserRideStore store = new UserRideStore(passengerFolder);
            check("APPROVED".equals(store.getStatus(7)));
        } finally {
            deleteRecursively(data.toFile());
        }
    }

    // Ride files were written in three formats over time: 11 fields (no
    // numberplate/owner), 12 (one extra), and 13 (both). All must still load.
    private static void testLegacyRideFileFormats() throws Exception {
        Path data = Files.createTempDirectory("hopin-ride-format-test");
        try {
            File rideFolder = new File(data.toFile(), "ridePosts");
            check(rideFolder.mkdirs());
            Files.writeString(new File(rideFolder, "1.txt").toPath(),
                    "1\tcar\tUM Central\tKL Sentral\t2030-01-15\t09:30\t2\tDriver\tfalse\t\tAVAILABLE"
                            + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8);
            Files.writeString(new File(rideFolder, "2.txt").toPath(),
                    "2\tcar\tUM Central\tKL Sentral\t2030-01-15\t09:30\t2\tDriver\t12345678\tfalse\t\tAVAILABLE"
                            + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8);
            Files.writeString(new File(rideFolder, "3.txt").toPath(),
                    "3\tcar\tUM Central\tKL Sentral\t2030-01-15\t09:30\t2\tDriver\tWXY1234\t12345678\tfalse\t\tAVAILABLE"
                            + System.lineSeparator(), java.nio.charset.StandardCharsets.UTF_8);
            RideStore rides = new RideStore(rideFolder);
            check("".equals(rides.find(1).getOwnerMatric()));
            check("12345678".equals(rides.find(2).getOwnerMatric()));
            check("WXY1234".equals(rides.find(3).getNumberplate()));
            check("12345678".equals(rides.find(3).getOwnerMatric()));
        } finally {
            deleteRecursively(data.toFile());
        }
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        if (!file.delete()) throw new AssertionError("Could not clean test data.");
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Account and messaging test failed.");
    }
}
