public final class CarRide extends RidePost {
    public CarRide(long id, String pickup, String destination, String date, String time,
            String driver, String note, int seats, boolean luggage) {
        super(id, pickup, destination, date, time, driver, note, seats, luggage);
    }

    public CarRide(long id, String pickup, String destination, String date, String time,
            String driver, String numberplate, String ownerMatric, String note, int seats, boolean luggage) {
        super(id, pickup, destination, date, time, driver, numberplate, ownerMatric, note, seats, luggage);
    }

    @Override
    public String getVehicleType() { return "car"; }

    @Override
    public int getAvailableSeats() { return seats; }

    @Override
    public boolean hasLuggage() { return luggage; }
}
