public final class CarRide extends RidePost {
    public CarRide(long id, String pickup, String destination, String date, String time,
            String driver, String driverFaculty, String driverMatric, String note,
            int seats, boolean luggage) {
        super(id, pickup, destination, date, time, driver, driverFaculty, driverMatric,
                note, seats, luggage);
    }

    @Override
    public String getVehicleType() { return "car"; }

    @Override
    public int getAvailableSeats() { return seats; }

    @Override
    public boolean hasLuggage() { return luggage; }
}
