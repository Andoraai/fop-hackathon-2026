// Shared ride data; subclasses provide the vehicle-specific rules.
public abstract class RidePost {
    private final long id;
    private final String pickup;
    private final String destination;
    private final String date;
    private final String time;
    private final String driver;
    private final String note;
    protected final int seats;
    protected final boolean luggage;

    protected RidePost(long id, String pickup, String destination, String date, String time,
            String driver, String note, int seats, boolean luggage) {
        this.id = id;
        this.pickup = pickup;
        this.destination = destination;
        this.date = date;
        this.time = time;
        this.driver = driver;
        this.note = note;
        this.seats = seats;
        this.luggage = luggage;
    }

    public long getId() { return id; }
    public String getPickup() { return pickup; }
    public String getDestination() { return destination; }
    public String getDate() { return date; }
    public String getTime() { return time; }
    public String getDriver() { return driver; }
    public String getNote() { return note; }
    public abstract String getVehicleType();
    public abstract int getAvailableSeats();
    public abstract boolean hasLuggage();
}
