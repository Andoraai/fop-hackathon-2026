// HopIn assistant: an offline language engine written in plain Java.
// It tokenizes the user's question, scores intents by keyword matches,
// searches the live ride data, and composes a helpful answer.
// No Collections are used - only plain arrays with counter variables.
public class AssistantEngine {

    // One known intent the assistant can recognize and answer.
    private static final class Intent {
        private final String name;
        private final String[] keywords;
        private final String[] answers;

        Intent(String name, String[] keywords, String[] answers) {
            this.name = name;
            this.keywords = keywords;
            this.answers = answers;
        }
    }

    private static final Intent[] INTENTS = {
        new Intent("greeting",
            new String[]{"hi", "hello", "hey", "good morning", "good evening", "salam", "yo"},
            new String[]{
                "Hello! I'm the HopIn assistant. I can search rides for you (try: \"find a ride to KL Sentral\"), explain how seat requests work, or share carpooling tips. What do you need?",
                "ask me anything about HopIn - finding rides, requesting seats, messaging riders, or travelling greener."
            }),
        new Intent("find_ride",
            new String[]{"find", "search", "looking", "ride", "rides", "ride to", "ride from", "going to", "need a ride", "any ride", "available ride", "trip to", "heading"},
            new String[]{"SEARCH_RIDES"}),
        new Intent("how_request",
            new String[]{"request", "book", "seat", "join", "reserve", "grab a seat", "how do i get"},
            new String[]{
                "To request a seat: open \"Find a ride\", tap the arrow on any ride card, then press \"Request a seat\" and write a short message. The rider gets a notification instantly and a chat opens between you two in Messages."
            }),
        new Intent("how_post",
            new String[]{"post", "offer", "share a ride", "driver", "publish", "list a ride", "my car", "my trip"},
            new String[]{
                "To offer a seat: go to \"Offer a ride\", pick your vehicle (car or motorcycle), enter your pickup point, destination, date, time, and seats, then submit. Your ride is saved and students can request seats right away."
            }),
        new Intent("how_message",
            new String[]{"message", "chat", "contact", "talk", "text the rider", "reply"},
            new String[]{
                "Open \"Messages\" to see your conversations and any seat requests for your rides. Tap a conversation to chat. Every seat request automatically starts a chat thread with that passenger."
            }),
        new Intent("how_notification",
            new String[]{"notification", "notify", "bell", "alert", "unread"},
            new String[]{
                "The bell icon in the top bar shows your unread notifications. You get one when a passenger requests a seat on your ride and whenever someone messages you. Open the bell panel to read them - they are marked as read automatically."
            }),
        new Intent("luggage",
            new String[]{"luggage", "baggage", "bag", "suitcase", "bags allowed"},
            new String[]{
                "Luggage space depends on the vehicle. Car rides can offer room for luggage; motorcycle rides never allow luggage and are limited to one passenger. Check the \"Luggage\" row on the ride details page before requesting."
            }),
        new Intent("safety",
            new String[]{"safe", "safety", "trust", "stranger", "careful", "advice", "tips",
                "danger", "risky", "scam", "harass", "emergency", "worried",
                "confirm", "pickup details", "check before", "is it safe", "safe to carpool",
                "carpool safe", "carpooling safe", "safe question"},
            new String[]{
                "A few good habits: agree on the exact pickup point and time in chat, check the rider's name and vehicle details on the ride card, share your trip plan with a friend, and meet in public, well-lit campus spots. Be clear about any cost contribution before the trip."
            }),
        new Intent("carbon",
            new String[]{"carbon", "co2", "green", "environment", "sustainable", "emission", "eco", "climate",
                "carpool", "carpooling", "solo", "share", "sharing", "pollution", "traffic"},
            new String[]{
                "Every shared trip cuts emissions. A typical car emits about 170 g of CO2 per km, so one shared 10 km campus trip saves roughly 1.7 kg of CO2 compared to driving solo. Share more seats and the savings multiply - four people in one car means three solo trips avoided.",
                "Carpooling reduces solo trips directly: every seat you fill is one fewer car on the road. If four students share one ride instead of driving separately, that removes three solo trips and roughly 5 kg of CO2 from a 10 km commute - plus less traffic and parking demand around campus.",
                "Carpooling is the cheapest climate action there is: filling your empty seats removes whole cars from the road. HopIn was built exactly for this - fewer solo drives, cleaner campus air."
            }),
        new Intent("cost",
            new String[]{"cost", "price", "pay", "money", "fare", "split", "petrol", "fuel", "toll"},
            new String[]{
                "HopIn lets drivers and passengers agree on a fair contribution in chat. A simple rule: split the estimated petrol and toll cost by the number of people in the car. For a 20 km round trip at roughly RM0.30/km, that is about RM6 total, or RM2 each with three people."
            }),
        new Intent("profile",
            new String[]{"profile", "my name", "account", "faculty", "matric", "display name", "sign up"},
            new String[]{
                "Your profile holds your display name, faculty, and matric number - you set them at sign up and can update them any time on the \"My profile\" screen. Everything is saved locally by the Java backend."
            }),
        new Intent("thanks",
            new String[]{"thank", "thanks", "appreciate", "great", "awesome", "nice"},
            new String[]{
                "You're welcome! Happy to help whenever you need - just ask.",
                "Any time! Have a great ride."
            }),
        new Intent("about",
            new String[]{"what is hopin", "about", "this app", "who are you", "what can you do", "help me", "help"},
            new String[]{
                "HopIn UM is a campus ride-share community for University of Malaya students. Drivers post trips, passengers request seats, and everyone chats in the app. I'm the built-in assistant - I can search rides, explain features, and share greener-travel tips."
            })
    };

    // Fallback answers used when no intent scores high enough.
    private static final String[] FALLBACKS = {
        "I'm not sure I caught that. I can search rides (try \"find a ride to KL Sentral\"), explain seat requests, messaging, notifications, cost splitting, or carpooling tips. What would you like?",
        "Hmm, I don't have an answer for that yet. Try asking about finding rides, requesting a seat, chatting with riders, luggage rules, or cutting CO2 on your commute."
    };

    private static final java.util.Random random = new java.util.Random();

    // Splits the question into lowercase word tokens (letters and digits only).
    private static String[] tokenize(String question) {
        String clean = question.toLowerCase().replaceAll("[^a-z0-9 ]", " ").trim();
        if (clean.isEmpty()) return new String[0];
        String[] rough = clean.split("\\s+");
        int keepCount = 0;
        for (int index = 0; index < rough.length; index++) {
            if (!rough[index].isEmpty()) keepCount++;
        }
        String[] tokens = new String[keepCount];
        int kept = 0;
        for (int index = 0; index < rough.length; index++) {
            if (!rough[index].isEmpty()) tokens[kept++] = rough[index];
        }
        return tokens;
    }

    // Produces the assistant's answer for a question, using live ride data for search.
    public static String answer(String question, RidePost[] rides, String userName) {
        if (question == null || question.trim().isEmpty()) {
            return "Type a question and I'll do my best - for example \"find a ride to KL Sentral\".";
        }
        String lower = question.toLowerCase();
        String[] tokens = tokenize(question);

        Intent best = null;
        int bestScore = 0;
        for (int index = 0; index < INTENTS.length; index++) {
            int score = scoreIntent(INTENTS[index], lower, tokens);
            // Ties prefer a specific topic over the generic ride search, so
            // "is my ride safe" answers the safety question, not a ride list.
            boolean better = score > bestScore
                    || (score == bestScore && best != null && "find_ride".equals(best.name)
                        && !"find_ride".equals(INTENTS[index].name));
            if (better) {
                bestScore = score;
                best = INTENTS[index];
            }
        }

        // Ride search: with a place word it lists matches; a bare "find a ride"
        // lists every ride that still has seats available.
        if (best != null && "find_ride".equals(best.name) && bestScore >= 2) {
            if (hasPlacePattern(lower)) {
                String searchResult = searchRides(lower, rides);
                if (searchResult != null) return searchResult;
            }
            return listAvailableRides(rides);
        }

        // Any intent with at least one keyword hit wins over the place search,
        // so questions like "is it safe?" are answered even without "to X".
        if (best != null && bestScore >= 1 && !"find_ride".equals(best.name)) {
            String[] answers = best.answers;
            String picked = answers[random.nextInt(answers.length)];
            if ("greeting".equals(best.name) && userName != null && !userName.isEmpty()) {
                // The second greeting variant has no leading "Hi!" so it composes well.
                return "Hello, " + userName + "! " + answers[answers.length - 1];
            }
            return picked;
        }

        // No intent matched: only treat it as a ride search when a "to/from X"
        // pattern is present; otherwise admit the question is not understood.
        if (hasPlacePattern(lower) || lower.contains("ride ")) {
            String searchResult = searchRides(lower, rides);
            if (searchResult != null) return searchResult;
        }
        return FALLBACKS[random.nextInt(FALLBACKS.length)];
    }

    // Counts keyword hits: full phrase matches score 2, single words score 1.
    private static int scoreIntent(Intent intent, String lower, String[] tokens) {
        int score = 0;
        for (int index = 0; index < intent.keywords.length; index++) {
            String keyword = intent.keywords[index];
            if (keyword.contains(" ")) {
                if (lower.contains(keyword)) score += 2;
            } else {
                for (int token = 0; token < tokens.length; token++) {
                    if (tokens[token].equals(keyword) || (keyword.length() > 4 && tokens[token].startsWith(keyword))) {
                        score++;
                        break;
                    }
                }
            }
        }
        return score;
    }

    // True when the question names a direction pattern like "to X" / "from X".
    private static boolean hasPlacePattern(String lower) {
        return lower.contains(" to ") || lower.contains(" from ") || lower.contains(" towards ")
                || lower.contains(" going ") || lower.contains(" ke ");
    }

    // Looks for "to X" / "from X" patterns and matches them against ride places.
    private static String searchRides(String lower, RidePost[] rides) {
        String[] places = extractPlaces(lower);
        if (places.length == 0) return null;
        RidePost[] matches = new RidePost[rides.length];
        int matchCount = 0;
        for (int index = 0; index < rides.length; index++) {
            if (rides[index].isClosed()) continue;
            String route = (rides[index].getPickup() + " " + rides[index].getDestination()).toLowerCase();
            for (int place = 0; place < places.length; place++) {
                if (route.contains(places[place])) {
                    matches[matchCount++] = rides[index];
                    break;
                }
            }
        }
        if (matchCount == 0) {
            return "I couldn't find any ride mentioning " + joinWords(places)
                    + ". Post one yourself from \"Offer a ride\", or try another place name.";
        }
        StringBuilder result = new StringBuilder("I found ");
        result.append(matchCount == 1 ? "a ride" : Integer.toString(matchCount) + " rides").append(" matching your search:");
        int shown = Math.min(matchCount, 5);
        for (int index = 0; index < shown; index++) {
            RidePost ride = matches[index];
            result.append("\n\u2022 ").append(ride.getPickup()).append(" \u2192 ").append(ride.getDestination())
                    .append(" | ").append(ride.getDate()).append(" ").append(ride.getTime())
                    .append(" | ").append(ride.getAvailableSeats()).append(ride.getAvailableSeats() == 1 ? " seat" : " seats")
                    .append(" | driver: ").append(ride.getDriver());
        }
        if (matchCount > shown) result.append("\n...and ").append(matchCount - shown).append(" more.");
        result.append("\n[OPEN_FIND_RIDE]");
        return result.toString();
    }

    // Extracts candidate place words after "to"/"from"/"towards" or any capitalized-
    // style nouns; falls back to words longer than 3 characters.
    private static String[] extractPlaces(String lower) {
        String[] patterns = {" to ", " from ", " towards ", " going ", " ke "};
        String[] found = new String[16];
        int count = 0;
        for (int index = 0; index < patterns.length && count < found.length; index++) {
            int at = lower.indexOf(patterns[index]);
            while (at >= 0 && count < found.length) {
                int start = at + patterns[index].length();
                int end = lower.indexOf(' ', start + 1);
                String place = end < 0 ? lower.substring(start) : lower.substring(start, end);
                place = place.trim();
                if (place.length() >= 3 && !isStopWord(place)) {
                    found[count++] = place;
                }
                at = lower.indexOf(patterns[index], end < 0 ? lower.length() : end);
            }
        }
        if (count == 0) {
            // No "to/from" pattern: use longer words as place guesses.
            String[] tokens = tokenize(lower);
            for (int index = 0; index < tokens.length && count < found.length; index++) {
                if (tokens[index].length() > 3 && !isStopWord(tokens[index])) found[count++] = tokens[index];
            }
        }
        String[] places = new String[count];
        for (int index = 0; index < count; index++) places[index] = found[index];
        return places;
    }

    private static boolean isStopWord(String word) {
        String[] stops = {"ride", "rides", "find", "search", "seat", "need", "want", "look", "looking", "campus", "help", "trip", "today", "tomorrow", "please", "there", "that", "this", "with", "have", "any", "the", "and", "for", "you", "are", "can"};
        for (int index = 0; index < stops.length; index++) {
            if (stops[index].equals(word)) return true;
        }
        return false;
    }

    private static String joinWords(String[] words) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < words.length && index < 3; index++) {
            if (index > 0) text.append(" or ");
            text.append('"').append(words[index]).append('"');
        }
        return text.toString();
    }

    // Used when the user asks for rides without naming a place: lists every
    // ride that still has at least one seat available.
    private static String listAvailableRides(RidePost[] rides) {
        RidePost[] available = new RidePost[rides.length];
        int availableCount = 0;
        for (int index = 0; index < rides.length; index++) {
            if (!rides[index].isClosed() && rides[index].getAvailableSeats() >= 1) {
                available[availableCount++] = rides[index];
            }
        }
        if (availableCount == 0) {
            return "Every ride is fully booked right now. Be the first to add one - use \"Offer a ride\" to share your trip!";
        }
        StringBuilder result = new StringBuilder("Here are all the rides with seats still available:");
        int shown = Math.min(availableCount, 6);
        for (int index = 0; index < shown; index++) {
            RidePost ride = available[index];
            result.append("\n\u2022 ").append(ride.getPickup()).append(" \u2192 ").append(ride.getDestination())
                    .append(" | ").append(ride.getDate()).append(" ").append(ride.getTime())
                    .append(" | ").append(ride.getAvailableSeats()).append(ride.getAvailableSeats() == 1 ? " seat" : " seats")
                    .append(" | driver: ").append(ride.getDriver());
        }
        if (availableCount > shown) result.append("\n...and ").append(availableCount - shown).append(" more.");
        result.append("\n[OPEN_FIND_RIDE]");
        return result.toString();
    }
}
