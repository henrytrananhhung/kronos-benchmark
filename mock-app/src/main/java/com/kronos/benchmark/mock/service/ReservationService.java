package com.kronos.benchmark.mock.service;

import com.kronos.benchmark.mock.config.MockProperties;
import com.kronos.benchmark.mock.exception.ApiException;
import com.kronos.benchmark.mock.model.Account;
import com.kronos.benchmark.mock.model.BookingWindow;
import com.kronos.benchmark.mock.model.Charge;
import com.kronos.benchmark.mock.model.Fault;
import com.kronos.benchmark.mock.model.Reservation;
import com.kronos.benchmark.mock.repository.ParkingRepository;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Reservations and the parking board. A reservation and its charge happen in one transaction. */
@Service
public class ReservationService {

    private final ParkingRepository repository;
    private final BookingCalendar calendar;
    private final IdGenerator ids;
    private final FaultInjector faults;
    private final MockProperties properties;

    public ReservationService(ParkingRepository repository, BookingCalendar calendar, IdGenerator ids,
            FaultInjector faults, MockProperties properties) {
        this.repository = repository;
        this.calendar = calendar;
        this.ids = ids;
        this.faults = faults;
        this.properties = properties;
    }

    public record Board(LocalDate date, Set<Integer> reservedSpaces) {
    }

    public Board board(Account account) {
        LocalDate date = calendar.windowFor(account).date();
        Set<Integer> reserved = repository.inTransaction(() -> repository.reservations().stream()
                .filter(reservation -> reservation.date().equals(date))
                .map(Reservation::spaceId)
                .collect(Collectors.toCollection(HashSet::new)));
        return new Board(date, reserved);
    }

    public Reservation reserve(Account account, long vehicleId, int spaceId) {
        BookingWindow window = requireValid(account, vehicleId, spaceId);
        return repository.inTransaction(() -> reserveInTransaction(account, spaceId, window.date()));
    }

    /** Refuses a reservation that is already impossible, before it is accepted for later. */
    void requirePossible(Account account, long vehicleId, int spaceId) {
        LocalDate date = requireValid(account, vehicleId, spaceId).date();
        repository.inTransaction(() -> {
            if (repository.findByVehicle(date, vehicleId) != null) {
                throw vehicleTaken();
            }
            if (repository.findBySpace(date, spaceId) != null) {
                throw spaceTaken();
            }
            return null;
        });
    }

    /** Checks everything that does not depend on other reservations, and returns the booking time. */
    BookingWindow requireValid(Account account, long vehicleId, int spaceId) {
        if (vehicleId != account.vehicleId()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "VEHICLE_NOT_OWNED", "The vehicle belongs to somebody else");
        }
        if (spaceId < 1 || spaceId > properties.spaces()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SPACE_NOT_FOUND", "There is no such space");
        }
        BookingWindow window = calendar.windowFor(account);
        if (!window.isOpen(calendar.now())) {
            throw ApiException.conflict("BOOKING_CLOSED", "Booking opens at " + properties.openingTime());
        }
        return window;
    }

    private Reservation reserveInTransaction(Account account, int spaceId, LocalDate date) {
        // The batch may have been cleaned while this request was waiting.
        if (!repository.isActive(account)) {
            throw ApiException.conflict("BATCH_CLOSED", "This test data was already removed");
        }
        if (repository.findByVehicle(date, account.vehicleId()) != null) {
            throw vehicleTaken();
        }
        if (repository.findBySpace(date, spaceId) != null && !faults.strikes(Fault.DOUBLE_BOOKING)) {
            throw spaceTaken();
        }
        if (account.balanceMinor() < properties.priceMinor()) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_BALANCE", "The balance does not cover the price");
        }
        Reservation reservation = new Reservation("r-" + ids.next(), account, spaceId, date);
        repository.addReservation(reservation);
        charge(account, reservation);
        if (faults.strikes(Fault.DOUBLE_CHARGE)) {
            charge(account, reservation);
        }
        return reservation;
    }

    private static ApiException vehicleTaken() {
        return ApiException.conflict("VEHICLE_ALREADY_RESERVED", "The vehicle already has a space on this day");
    }

    private static ApiException spaceTaken() {
        return ApiException.conflict("SPACE_ALREADY_RESERVED", "The space is already reserved");
    }

    private void charge(Account account, Reservation reservation) {
        account.charge(new Charge("c-" + ids.next(), reservation.reservationId(), properties.priceMinor()));
    }
}
