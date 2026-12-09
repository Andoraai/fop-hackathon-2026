import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

// AI assistant backend. Sends the conversation to the Google Gemini API and
// returns the reply text. Chat history is kept in plain arrays with a counter
// (no Java Collections) so it survives while the app is running.
public final class AIAssistant {
    // Simple record of one chat turn, stored in a plain array.
    private static class ChatTurn {
        final String question;
        final String answer;
        ChatTurn(String question, String answer) {
            this.question = question;
            this.answer = answer;
        }
    }

    private static final int MAX_HISTORY = 20; // turns kept as conversation context
    private final File keyFile;
    private final ChatTurn[] history = new ChatTurn[MAX_HISTORY];
    private int historyCount = 0;

    public AIAssistant(File privateDataDirectory) {
        this.keyFile = new File(privateDataDirectory, "gemini_key.txt");
    }

    // Ask Gemini a question. The recent history is included so follow-up
    // questions ("and what about luggage?") stay in context.
    public synchronized String ask(String question, String appContext) throws AiServiceException, IOException {
        String cleanQuestion = question == null ? "" : question.trim();
        if (cleanQuestion.isEmpty()) {
            throw new AiServiceException("Please type a question first.");
        }
        if (cleanQuestion.length() > 500) {
            throw new AiServiceException("Your question is too long. Keep it under 500 characters.");
        }

        String apiKey = readApiKey();
        String reply = callGemini(apiKey, cleanQuestion, appContext);

        remember(cleanQuestion, reply);
        return reply;
    }

    // The API key is read from gemini_key.txt so it is not hard-coded in the source.
    private String readApiKey() throws AiServiceException, IOException {
        if (!keyFile.exists()) {
            throw new AiServiceException(
                    "AI is not set up yet. Put your Gemini API key in a file named gemini_key.txt.");
        }
        try (Scanner scanner = new Scanner(keyFile, StandardCharsets.UTF_8)) {
            if (!scanner.hasNextLine()) {
                throw new AiServiceException("The gemini_key.txt file is empty.");
            }
            String key = scanner.nextLine().trim();
            if (key.isEmpty()) {
                throw new AiServiceException("The gemini_key.txt file is empty.");
            }
            return key;
        }
    }

    // Build the JSON request body manually, then POST it to the Gemini
    // generateContent endpoint and extract the reply text from the response.
    private String callGemini(String apiKey, String question, String appContext)
            throws AiServiceException, IOException {
        StringBuilder body = new StringBuilder();
        body.append("{\"contents\":[");
        // Replay recent turns so the model remembers the conversation.
        for (int index = 0; index < historyCount; index++) {
            appendTurn(body, "user", history[index].question);
            appendTurn(body, "model", history[index].answer);
        }
        // System-style instruction plus the live app data and the new question.
        String instruction = "You are the HopIn assistant, a friendly helper inside a University of "
                + "Malaya campus ride-sharing app. Answer briefly (max 120 words) in the user's language. "
                + "Current ride posts in the app: " + appContext;
        appendTurn(body, "user", instruction + "\n\nUser question: " + question);
        body.append("],\"generationConfig\":{\"temperature\":0.7,\"maxOutputTokens\":300}}");

        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        java.net.URL url = new java.net.URL("https://generativelanguage.googleapis.com/v1beta/models/"
                + "gemini-2.0-flash:generateContent?key=" + apiKey);
        javax.net.ssl.HttpsURLConnection connection =
                (javax.net.ssl.HttpsURLConnection) url.openConnection();
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(30000);

        try (OutputStream output = connection.getOutputStream()) {
            output.write(payload);
        }

        int status = connection.getResponseCode();
        InputStream stream = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
        String response = readAll(stream);
        connection.disconnect();

        if (status >= 400) {
            throw new AiServiceException(
                    "The AI service rejected the request (HTTP " + status + "). Check your API key.");
        }
        String text = extractReplyText(response);
        if (text.isEmpty()) {
            throw new AiServiceException("The AI service returned an empty answer. Please try again.");
        }
        return text;
    }

    // Append one Gemini content turn: {"role":"...","parts":[{"text":"..."}]}
    private static void appendTurn(StringBuilder body, String role, String text) {
        if (body.charAt(body.length() - 1) != '[') body.append(',');
        body.append("{\"role\":\"").append(role).append("\",\"parts\":[{\"text\":")
                .append(jsonEscape(text)).append("}]}");
    }

    // Read the whole stream into one string.
    private static String readAll(InputStream stream) throws IOException {
        if (stream == null) return "";
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int read;
        while ((read = stream.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        stream.close();
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }

    // Pull the "text" field out of candidates[0].content.parts[0] without a
    // JSON library: find the first candidates block, then the first "text" key.
    private static String extractReplyText(String response) {
        int candidatesAt = response.indexOf("\"candidates\"");
        if (candidatesAt < 0) return "";
        int textKeyAt = response.indexOf("\"text\":", candidatesAt);
        if (textKeyAt < 0) return "";
        int quoteStart = response.indexOf('"', textKeyAt + 7);
        if (quoteStart < 0) return "";
        StringBuilder result = new StringBuilder();
        for (int index = quoteStart + 1; index < response.length(); index++) {
            char character = response.charAt(index);
            if (character == '\\') {
                index++;
                if (index >= response.length()) break;
                char escaped = response.charAt(index);
                switch (escaped) {
                    case 'n' -> result.append('\n');
                    case 't' -> result.append('\t');
                    case 'r' -> { /* drop carriage returns */ }
                    case '"' -> result.append('"');
                    case '\\' -> result.append('\\');
                    default -> result.append(escaped);
                }
            } else if (character == '"') {
                return result.toString();
            } else {
                result.append(character);
            }
        }
        return result.toString();
    }

    // Wrap a string as a JSON literal with escaping, same rules as App.jsonString.
    private static String jsonEscape(String value) {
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

    // Store the latest turn in the fixed-size array, shifting out the oldest.
    private void remember(String question, String answer) {
        if (historyCount == MAX_HISTORY) {
            for (int index = 1; index < MAX_HISTORY; index++) {
                history[index - 1] = history[index];
            }
            historyCount--;
        }
        history[historyCount++] = new ChatTurn(question, answer);
    }
}
