// Shared ride data; subclasses provide the vehicle-specific rules.
public abstract class RidePost {
    private final long id;
    private final String pickup;
    private final String destination;
    private final String date;
    private final String time;
    private final String driver;
    // Rider identity details captured at post time so passengers can verify
    // the driver before requesting a seat.
    private final String driverFaculty;
    private final String driverMatric;
    private final String note;
    protected final int seats;
    protected final boolean luggage;
    // True once the rider has closed the offer (e.g. passenger picked up);
    // closed rides no longer accept seat requests.
    protected boolean closed;

    protected RidePost(long id, String pickup, String destination, String date, String time,
            String driver, String driverFaculty, String driverMatric, String note,
            int seats, boolean luggage) {
        this.id = id;
        this.pickup = pickup;
        this.destination = destination;
        this.date = date;
        this.time = time;
        this.driver = driver;
        this.driverFaculty = driverFaculty;
        this.driverMatric = driverMatric;
        this.note = note;
        this.seats = seats;
        this.luggage = luggage;
        this.closed = false;
    }

    public long getId() { return id; }
    public String getPickup() { return pickup; }
    public String getDestination() { return destination; }
    public String getDate() { return date; }
    public String getTime() { return time; }
    public String getDriver() { return driver; }
    public String getDriverFaculty() { return driverFaculty; }
    public String getDriverMatric() { return driverMatric; }
    public String getNote() { return note; }
    public boolean isClosed() { return closed; }
    public void markClosed() { closed = true; }
    public abstract String getVehicleType();
    public abstract int getAvailableSeats();
    public abstract boolean hasLuggage();
}
