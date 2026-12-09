// Custom exception for problems talking to the external AI service
// (missing API key, network failure, or an unreadable API response).
public class AiServiceException extends Exception {
    public AiServiceException(String message) {
        super(message);
    }
}
