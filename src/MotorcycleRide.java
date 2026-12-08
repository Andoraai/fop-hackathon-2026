public final class MotorcycleRide extends RidePost {
    public MotorcycleRide(long id, String pickup, String destination, String date, String time,
            String driver, String driverFaculty, String driverMatric, String note) {
        super(id, pickup, destination, date, time, driver, driverFaculty, driverMatric,
                note, 1, false);
    }

    @Override
    public String getVehicleType() { return "motorcycle"; }

    // Motorcycle limits are enforced in Java even if a client sends different values.
    @Override
    public int getAvailableSeats() { return 1; }

    @Override
    public boolean hasLuggage() { return false; }
}
