package com.kronos.benchmark.mock.dto;

import java.time.LocalDate;
import java.util.List;

public record SpacesResponse(LocalDate date, List<Space> spaces) {

    public record Space(int id, int number, boolean reserved) {
    }
}
