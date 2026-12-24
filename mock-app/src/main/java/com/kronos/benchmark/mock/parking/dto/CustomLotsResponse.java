package com.kronos.benchmark.mock.parking.dto;

import java.util.List;

/** The parking board with text IDs and a state instead of a flag. */
public record CustomLotsResponse(Data data) {

    public record Data(List<Lot> lots) {
    }

    public record Lot(String ref, String state) {
    }
}
