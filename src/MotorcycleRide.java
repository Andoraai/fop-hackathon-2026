public final class MotorcycleRide extends RidePost {
    public MotorcycleRide(long id, String pickup, String destination, String date, String time,
            String driver, String note) {
        super(id, pickup, destination, date, time, driver, note, 1, false);
    }

    public MotorcycleRide(long id, String pickup, String destination, String date, String time,
            String driver, String numberplate, String ownerMatric, String note) {
        super(id, pickup, destination, date, time, driver, numberplate, ownerMatric, note, 1, false);
    }

    @Override
    public String getVehicleType() { return "motorcycle"; }

    @Override
    public int getAvailableSeats() { return seats; }

    @Override
    public boolean hasLuggage() { return false; }
}
