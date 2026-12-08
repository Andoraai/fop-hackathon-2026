import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

public final class AccountMessagingTest {
    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("hopin-account-test");
        try {
            testAccountsMessagesAndRideOwnership(data.toFile());
            System.out.println("Account and messaging tests passed.");
        } finally {
            deleteRecursively(data.toFile());
        }
    }

    private static void testAccountsMessagesAndRideOwnership(File data) throws Exception {
        App app = new App(data);
        check(app.getAccountsJson().contains("\"error\""));
        check(app.registerAccount("1234567", "Alice", "Faculty of Science").contains("\"error\""));
        check(app.registerAccount("12345678", "Alice", "Faculty of Science").contains("\"loggedIn\":true"));
        check(app.registerAccount("12345678", "Another Alice", "Faculty of Science").contains("\"error\""));

        app.logout();
        check(app.loginAccount("99999999").contains("\"error\""));
        check(app.registerAccount("87654321", "alice", "Faculty of Science").contains("\"error\""));
        check(app.registerAccount("87654321", "Bob", "Science").contains("\"error\""));
        check(app.registerAccount("87654321", "Bob", "Faculty of Business and Economics")
                .contains("\"loggedIn\":true"));
        check(app.getAccountsJson().contains("Alice"));
        check(app.sendMessageJson("12345678", "Hello from Bob").contains("\"sent\":true"));
        check(app.getUnreadCountsJson().contains("\"messages\":0"));
        check(app.getConversationJson("12345678").contains("\"mine\":true"));

        check(!app.createRideJson("car", "UM Central", "KL Sentral", "2030-01-15", "09:30",
                "2", false, "").contains("\"error\""));
        check(app.getRidesJson().contains("\"owned\":true"));
        check(app.logout().contains("\"loggedIn\":false"));
        check(app.loginAccount("12345678").contains("\"loggedIn\":true"));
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
        check(app.saveProfile("12345678", "Alice", "Faculty of Science", "Local demo profile", false)
                .contains("\"faculty\":\"Faculty of Science\""));
        check(app.bookRide(1).contains("\"joined\":true"));
        check(app.getUserRidesJson().contains("\"id\":1"));
        check(app.cancelRide(1).contains("\"error\""));
        check(app.getRidesJson().contains("\"id\":1"));

        check(app.loginAccount("87654321").contains("\"loggedIn\":true"));
        App reloaded = new App(data);
        check(reloaded.getProfileJson().contains("\"matric\":\"87654321\""));
        check(reloaded.getConversationJson("12345678").contains("Hello from Bob"));
        check(reloaded.getUnreadCountsJson().contains("\"notifications\":1"));
        check(reloaded.getNotificationsJson().contains("\"type\":\"seat\""));
        check(reloaded.markNotificationsReadJson().contains("\"ok\":true"));
        check(reloaded.getUnreadCountsJson().contains("\"notifications\":0"));
        check("[]".equals(reloaded.getUserRidesJson()));
        check(reloaded.cancelRide(1).contains("\"removed\":true"));
        check("[]".equals(reloaded.getRidesJson()));
        check(!new File(new File(data, "ridePosts"), "1.txt").exists());
        check(reloaded.loginAccount("12345678").contains("\"faculty\":\"Faculty of Science\""));
        check(reloaded.getProfileJson().contains("\"bio\":\"Local demo profile\""));
        check(reloaded.getUnreadCountsJson().contains("\"messages\":0"));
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
