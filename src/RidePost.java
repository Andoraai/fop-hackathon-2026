// Shared ride data; subclasses provide the vehicle-specific rules.
public abstract class RidePost {
    private final long id;
    private final String pickup;
    private final String destination;
    private final String date;
    private final String time;
    private final String driver;
    private final String numberplate;
    private final String ownerMatric;
    private final String note;
    protected int seats;
    protected final boolean luggage;
    private String status;

    protected RidePost(long id, String pickup, String destination, String date, String time,
            String driver, String note, int seats, boolean luggage) {
        this(id, pickup, destination, date, time, driver, "", "", note, seats, luggage);
    }

    protected RidePost(long id, String pickup, String destination, String date, String time,
            String driver, String numberplate, String ownerMatric, String note, int seats, boolean luggage) {
        this.id = id;
        this.pickup = pickup;
        this.destination = destination;
        this.date = date;
        this.time = time;
        this.driver = driver;
        this.numberplate = numberplate;
        this.ownerMatric = ownerMatric;
        this.note = note;
        this.seats = seats;
        this.luggage = luggage;
        this.status = seats == 0 ? "FULL" : "AVAILABLE";
    }

    public long getId() { return id; }
    public String getPickup() { return pickup; }
    public String getDestination() { return destination; }
    public String getDate() { return date; }
    public String getTime() { return time; }
    public String getDriver() { return driver; }
    public String getNumberplate() { return numberplate; }
    public String getOwnerMatric() { return ownerMatric; }
    public String getNote() { return note; }
    public String getStatus() { return status; }
    public abstract String getVehicleType();
    public abstract int getAvailableSeats();
    public abstract boolean hasLuggage();

    void bookSeat() throws InvalidRequestException {
        if (seats <= 0) throw new InvalidRequestException("This ride is full.");
        seats--;
        status = seats == 0 ? "FULL" : "JOINED";
    }

    void restoreSeat(boolean anotherPassengerJoined) {
        seats++;
        status = anotherPassengerJoined ? "JOINED" : "AVAILABLE";
    }

    void restoreState(int availableSeats, String savedStatus) {
        seats = availableSeats;
        status = savedStatus;
    }
}
