package com.kronos.benchmark.mock.parking.mapper;

import com.kronos.benchmark.mock.parking.model.Account;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.mapstruct.Named;

/**
 * What a mapper may read of an {@link Account}. It has no bean getters on purpose, so MapStruct sees nothing of it, and
 * the login token can only leave through code that names it.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class AccountFields {

    @Named("userId")
    static String userId(Account account) {
        return String.valueOf(account.userId());
    }

    @Named("vehicleId")
    static long vehicleId(Account account) {
        return account.vehicleId();
    }

    @Named("openingMinor")
    static long openingMinor(Account account) {
        return account.openingMinor();
    }
}
