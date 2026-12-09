import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class AssistantServiceTest {
    public static void main(String[] args) throws Exception {
        testDotEnvValue();
        AssistantService.Candidate[] candidates = {
            new AssistantService.Candidate(new CarRide(
                    7, "UM Central", "KL Sentral", "2026-12-09", "09:30",
                    "Driver Name Must Stay Local", "Private note must stay local", 2, false))
        };
        testRequestPrivacy(candidates);
        testQuestionIntent();
        testValidatedOutput(candidates);
        testProviderFieldOrder(candidates);
        testMalformedOutput(candidates);
        System.out.println("Assistant service tests passed.");
    }

    private static void testDotEnvValue() throws Exception {
        Path file = Files.createTempFile("hopin-config-test", ".env");
        try {
            Files.writeString(file, "# local settings\nILMU_API_KEY = \"rotated-test-key\"\nILMU_MODEL=nemo-super\n",
                    StandardCharsets.UTF_8);
            check("rotated-test-key".equals(AssistantService.readDotEnvValue(file, "ILMU_API_KEY")));
            check("nemo-super".equals(AssistantService.readDotEnvValue(file, "ILMU_MODEL")));
            check(AssistantService.readDotEnvValue(file, "MISSING") == null);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void testRequestPrivacy(AssistantService.Candidate[] candidates) {
        String request = AssistantService.requestJson("ilmu-glm-5.3", "Find KL Sentral", candidates);
        check(request.contains("\"model\":\"ilmu-glm-5.3\""));
        check(request.contains("\"response_format\":{\"type\":\"json_object\"}"));
        check(request.contains("\"role\":\"system\""));
        check(request.contains("KL Sentral"));
        check(!request.contains("Driver Name Must Stay Local"));
        check(!request.contains("Private note must stay local"));
    }

    private static void testQuestionIntent() {
        RidePost ride = new CarRide(7, "UM Central", "KL Sentral", "2026-12-09", "09:30",
                "Driver", "", 2, false);
        check(App.isSmallTalk("Hello!"));
        check(!App.isSmallTalk("What pickup details should I confirm?"));
        check(App.matchesQuestion("Anything going to KL Sentral?", ride) > 0);
        check(App.matchesQuestion("Anything going to KL Sentral KL Sentral?", ride) == 1);
    }

    private static void testValidatedOutput(AssistantService.Candidate[] candidates) throws Exception {
        String modelJson = "{\"answer\":\"Found a ride to KL Sentral.\\nCheck details before booking.\","
                + "\"ride_ids\":[7,999,7]}";
        AssistantService.Answer answer = AssistantService.parseResponse(providerResponse(modelJson), candidates);
        check(answer.text.equals("Found a ride to KL Sentral.\nCheck details before booking."));
        check(answer.rideCount == 1 && answer.rideIds[0] == 7);
    }

    private static void testMalformedOutput(AssistantService.Candidate[] candidates) throws Exception {
        expectInvalidOutput("{}", candidates);
        expectInvalidOutput("{\"answer\":\"Try\",\"ride_ids\":[x]}", candidates);
    }

    private static void testProviderFieldOrder(AssistantService.Candidate[] candidates) throws Exception {
        String modelJson = "{\"answer\":\"A ride is available.\",\"ride_ids\":[7]}";
        String providerResponse = "{\"choices\":[{\"message\":{\"content\":"
                + App.jsonString(modelJson) + ",\"role\":\"assistant\"}}]}";
        check(AssistantService.parseResponse(providerResponse, candidates).rideCount == 1);
    }

    private static void expectInvalidOutput(String modelJson, AssistantService.Candidate[] candidates)
            throws Exception {
        try {
            AssistantService.parseResponse(providerResponse(modelJson), candidates);
            throw new AssertionError("Malformed model output was accepted.");
        } catch (java.io.IOException expected) {
            // Invalid provider output must not become a successful assistant reply.
        }
    }

    private static String providerResponse(String modelJson) {
        return "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":"
                + App.jsonString(modelJson) + "}}]}";
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError("Assistant service test failed.");
    }
}
