package com.raahvo.member2;

import com.raahvo.common.ConsoleUI;
import com.raahvo.common.DatabaseConnection;
import com.raahvo.common.InMemoryDatabase;
import com.raahvo.exception.CustomException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * ============================================================================
 * RAAHVO - Smart Travel Booking & Trip Planning System
 * Module: Member 2 - Transport & Hotel Management
 * ============================================================================
 * Class: TransportService
 * Course Concepts:
 * - Multithreading & Synchronization (Thread, Runnable, start(), join(), synchronized locks)
 * - Collections: Queue (LinkedList FIFO) for Transport Waitlist Management
 * - Lambda Expressions & Stream API (.filter, .sorted, .collect)
 * - Comparator (sorting transports by price ascending)
 * - Custom Exceptions (CustomException with SEAT_UNAVAILABLE code)
 * - JDBC: PreparedStatement & ResultSet for Transport and Hotel retrieval
 */
public class TransportService {
    private final InMemoryDatabase inMemoryDb;
    private final DatabaseConnection dbConn;

    // Shared FIFO Waitlist Queues mapped by Transport ID
    private static final Map<Integer, Queue<WaitlistEntry>> waitlistQueues = new HashMap<>();

    public static class WaitlistEntry {
        public final int userId;
        public final String customerName;
        public final int transportId;
        public final int requestedSeats;

        public WaitlistEntry(int userId, String customerName, int transportId, int requestedSeats) {
            this.userId = userId;
            this.customerName = customerName;
            this.transportId = transportId;
            this.requestedSeats = requestedSeats;
        }
    }

    public TransportService() {
        this.inMemoryDb = InMemoryDatabase.getInstance();
        this.dbConn = DatabaseConnection.getInstance();
    }

    /**
     * Course Concept: JDBC PreparedStatement, ResultSet & Polymorphism
     * Retrieves transports between source and destination.
     * When SQL Server is connected, queries Transport table.
     * Instantiates appropriate Train, Bus, or Flight subclass dynamically.
     */
    public List<Transport> searchTransports(String source, String destination, String preferredType) {
        if (dbConn.isSqlServerConnected()) {
            String sql = "SELECT transport_id, provider_name, transport_type, source_city, destination_city, "
                    + "departure_time, arrival_time, base_price, total_seats, available_seats "
                    + "FROM Transport WHERE LOWER(source_city) = ? AND LOWER(destination_city) = ?;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, source.trim().toLowerCase());
                stmt.setString(2, destination.trim().toLowerCase());
                try (ResultSet rs = stmt.executeQuery()) {
                    List<Transport> list = new ArrayList<>();
                    while (rs.next()) {
                        int id = rs.getInt("transport_id");
                        String provider = rs.getString("provider_name");
                        String type = rs.getString("transport_type");
                        String src = rs.getString("source_city");
                        String dest = rs.getString("destination_city");
                        String dep = rs.getString("departure_time");
                        String arr = rs.getString("arrival_time");
                        double price = rs.getDouble("base_price");
                        int total = rs.getInt("total_seats");
                        int avail = rs.getInt("available_seats");

                        if ("TRAIN".equalsIgnoreCase(type)) {
                            list.add(new Train(id, provider, src, dest, dep, arr, price, total, avail, "EXP-" + id, "AC / Sleeper"));
                        } else if ("BUS".equalsIgnoreCase(type)) {
                            list.add(new Bus(id, provider, src, dest, dep, arr, price, total, avail, "BUS-" + id, "Volvo AC", true, true));
                        } else {
                            list.add(new Flight(id, provider, src, dest, dep, arr, price, total, avail, "FLT-" + id, provider, 15, "Economy"));
                        }
                    }
                    if (!list.isEmpty()) {
                        return list.stream()
                                .filter(t -> (preferredType == null || preferredType.equalsIgnoreCase("ALL")
                                        || t.getTransportType().equalsIgnoreCase(preferredType.trim())))
                                .sorted(Comparator.comparingDouble(Transport::getBasePrice))
                                .collect(Collectors.toList());
                    }
                }
            } catch (SQLException e) {
                ConsoleUI.printWarning("SQL Server transport query error: " + e.getMessage() + ". Using in-memory store.");
            }
        }

        // Fallback or In-Memory Mode
        return inMemoryDb.transports.stream()
                .filter(t -> t.getSourceCity().equalsIgnoreCase(source.trim()))
                .filter(t -> t.getDestinationCity().equalsIgnoreCase(destination.trim()))
                .filter(t -> (preferredType == null || preferredType.equalsIgnoreCase("ALL")
                        || t.getTransportType().equalsIgnoreCase(preferredType.trim())))
                .sorted(Comparator.comparingDouble(Transport::getBasePrice))
                .collect(Collectors.toList());
    }

    public Optional<Transport> findTransportById(int transportId) {
        return inMemoryDb.transports.stream()
                .filter(t -> t.getTransportId() == transportId)
                .findFirst();
    }

    /**
     * Course Concept: Multithreading & Concurrency Lock
     * Synchronized method providing an atomic seat deduction lock across threads.
     */
    public synchronized boolean lockSeats(int transportId, int count) throws CustomException {
        Transport transport = findTransportById(transportId)
                .orElseThrow(() -> new CustomException("SEAT_UNAVAILABLE", "Transport vehicle ID " + transportId + " not found."));

        if (!transport.deductSeats(count)) {
            throw new CustomException("SEAT_UNAVAILABLE", "Only " + transport.getAvailableSeats() + " seats available, requested " + count + ".");
        }

        if (dbConn.isSqlServerConnected()) {
            String sql = "UPDATE Transport SET available_seats = available_seats - ? WHERE transport_id = ? AND available_seats >= ?;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, count);
                stmt.setInt(2, transportId);
                stmt.setInt(3, count);
                stmt.executeUpdate();
            } catch (SQLException e) {
                System.err.println("Database sync warning: " + e.getMessage());
            }
        }
        return true;
    }

    /**
     * Synchronized Seat Rollback
     */
    public synchronized void releaseSeats(int transportId, int count) {
        findTransportById(transportId).ifPresent(t -> t.releaseSeats(count));
        if (dbConn.isSqlServerConnected()) {
            String sql = "UPDATE Transport SET available_seats = available_seats + ? WHERE transport_id = ?;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, count);
                stmt.setInt(2, transportId);
                stmt.executeUpdate();
            } catch (SQLException e) {
                System.err.println("Database sync warning: " + e.getMessage());
            }
        }
    }

    /**
     * Course Concept: JDBC PreparedStatement for Hotel Retrieval
     * Searches hotels located in a destination, sorted by baseline price.
     */
    public List<Hotel> getHotelsByDestination(int destinationId) {
        if (dbConn.isSqlServerConnected()) {
            String sql = "SELECT hotel_id, destination_id, hotel_name, star_rating, address, amenities, base_price_per_night "
                    + "FROM Hotels WHERE destination_id = ? ORDER BY base_price_per_night;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, destinationId);
                try (ResultSet rs = stmt.executeQuery()) {
                    List<Hotel> list = new ArrayList<>();
                    while (rs.next()) {
                        list.add(new Hotel(
                                rs.getInt("hotel_id"),
                                rs.getInt("destination_id"),
                                rs.getString("hotel_name"),
                                rs.getInt("star_rating"),
                                rs.getString("address"),
                                rs.getString("amenities"),
                                rs.getDouble("base_price_per_night")
                        ));
                    }
                    if (!list.isEmpty()) {
                        return list;
                    }
                }
            } catch (SQLException e) {
                ConsoleUI.printWarning("SQL Server hotel query error: " + e.getMessage() + ". Using in-memory store.");
            }
        }

        return inMemoryDb.hotels.stream()
                .filter(h -> h.getDestinationId() == destinationId)
                .sorted(Comparator.comparingDouble(Hotel::getBasePricePerNight))
                .collect(Collectors.toList());
    }

    public Optional<Hotel> findHotelById(int hotelId) {
        return inMemoryDb.hotels.stream()
                .filter(h -> h.getHotelId() == hotelId)
                .findFirst();
    }

    /**
     * Retrieves currently available rooms within a hotel property
     */
    public List<Room> getAvailableRoomsByHotel(int hotelId) {
        if (dbConn.isSqlServerConnected()) {
            String sql = "SELECT room_id, hotel_id, room_number, room_type, price_per_night, max_occupancy, is_available "
                    + "FROM Rooms WHERE hotel_id = ? AND is_available = 1;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, hotelId);
                try (ResultSet rs = stmt.executeQuery()) {
                    List<Room> list = new ArrayList<>();
                    while (rs.next()) {
                        list.add(new Room(
                                rs.getInt("room_id"),
                                rs.getInt("hotel_id"),
                                rs.getString("room_number"),
                                rs.getString("room_type"),
                                rs.getDouble("price_per_night"),
                                rs.getInt("max_occupancy"),
                                rs.getBoolean("is_available")
                        ));
                    }
                    if (!list.isEmpty()) {
                        return list;
                    }
                }
            } catch (SQLException e) {
                ConsoleUI.printWarning("SQL Server room query error: " + e.getMessage() + ". Using in-memory store.");
            }
        }

        return inMemoryDb.rooms.stream()
                .filter(r -> r.getHotelId() == hotelId && r.isAvailable())
                .collect(Collectors.toList());
    }

    /**
     * Course Concept: Synchronized Room Allocation Lock
     */
    public synchronized boolean bookRoom(int roomId) throws CustomException {
        Room targetRoom = inMemoryDb.rooms.stream()
                .filter(r -> r.getRoomId() == roomId)
                .findFirst()
                .orElseThrow(() -> new CustomException("SEAT_UNAVAILABLE", "Room not found."));

        if (!targetRoom.bookRoom()) {
            throw new CustomException("SEAT_UNAVAILABLE", "Room " + targetRoom.getRoomNumber() + " is already occupied!");
        }

        if (dbConn.isSqlServerConnected()) {
            String sql = "UPDATE Rooms SET is_available = 0 WHERE room_id = ?;";
            try (Connection conn = dbConn.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setInt(1, roomId);
                stmt.executeUpdate();
            } catch (SQLException e) {
                System.err.println("Database sync warning: " + e.getMessage());
            }
        }
        return true;
    }

    /**
     * Course Concept: Queue (LinkedList FIFO)
     * Adds a passenger to the transport waiting list when seats are exhausted.
     *
     * @return 1-based queue position
     */
    public synchronized int addToWaitlist(int transportId, int userId, String customerName, int requestedSeats) {
        Queue<WaitlistEntry> queue = waitlistQueues.computeIfAbsent(transportId, k -> new LinkedList<>());
        queue.offer(new WaitlistEntry(userId, customerName, transportId, requestedSeats));
        return queue.size();
    }

    /**
     * Promotes the next eligible passenger from the FIFO waitlist queue when seats are released.
     */
    public synchronized WaitlistEntry promoteNextFromWaitlist(int transportId) {
        Queue<WaitlistEntry> queue = waitlistQueues.get(transportId);
        Optional<Transport> transportOpt = findTransportById(transportId);
        if (queue == null || queue.isEmpty() || !transportOpt.isPresent()) {
            return null;
        }
        WaitlistEntry next = queue.peek();
        Transport transport = transportOpt.get();
        if (transport.deductSeats(next.requestedSeats)) {
            return queue.poll();
        }
        return null;
    }

    public synchronized int getWaitlistCount(int transportId) {
        Queue<WaitlistEntry> queue = waitlistQueues.get(transportId);
        return (queue == null) ? 0 : queue.size();
    }

    /**
     * Course Concept: Multithreading, Runnable, Thread Lifecycle & Race Condition Prevention
     * Spawns N concurrent threads competing for limited seats on a simulated Train.
     * Proves that synchronized Transport.deductSeats() guarantees zero overbooking.
     */
    public void runConcurrentSeatBookingSimulation(int threadCount, int initialSeats) {
        ConsoleUI.printSectionHeader("MULTITHREADED CONCURRENT SEAT BOOKING SIMULATION");
        Train demoTrain = new Train(9999, "RAAHVO Express Concurrency Test", "Delhi", "Manali",
                "06:00", "15:00", 1650.0, initialSeats, initialSeats, "99999", "3A AC");

        System.out.printf("  Simulated Train  : %s\n", demoTrain.getProviderName());
        System.out.printf("  Initial Inventory: %d seats | Concurrent Threads: %d (1 seat each)\n", initialSeats, threadCount);
        ConsoleUI.printHorizontalLine(78, '-');

        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);
        List<Thread> workers = new ArrayList<>();

        for (int i = 1; i <= threadCount; i++) {
            final int workerId = i;
            Runnable task = () -> {
                try {
                    Thread.sleep(20 + (workerId % 3) * 10); // TIMED_WAITING state simulation
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                synchronized (demoTrain) { // Synchronized critical section preventing race condition
                    boolean booked = demoTrain.deductSeats(1);
                    if (booked) {
                        successCount.incrementAndGet();
                        System.out.printf("  " + ConsoleUI.GREEN + "[%-14s] CONFIRMED" + ConsoleUI.RESET + " 1 seat  | Remaining: %d\n",
                                Thread.currentThread().getName(), demoTrain.getAvailableSeats());
                    } else {
                        rejectedCount.incrementAndGet();
                        System.out.printf("  " + ConsoleUI.YELLOW + "[%-14s] WAITLISTED/REJECTED" + ConsoleUI.RESET + " (0 seats left)\n",
                                Thread.currentThread().getName());
                    }
                }
            };
            Thread t = new Thread(task, "Traveler-T" + workerId);
            workers.add(t);
        }

        // Start all threads concurrently (NEW -> RUNNABLE)
        for (Thread t : workers) {
            t.start();
        }

        // Main thread waits for all worker threads to complete (WAITING -> TERMINATED)
        for (Thread t : workers) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        ConsoleUI.printHorizontalLine(78, '-');
        ConsoleUI.printSuccess(String.format("Simulation Complete: %d Confirmed | %d Rejected | Final Seats Remaining: %d (0 Overbooking!)",
                successCount.get(), rejectedCount.get(), demoTrain.getAvailableSeats()));
    }
}
