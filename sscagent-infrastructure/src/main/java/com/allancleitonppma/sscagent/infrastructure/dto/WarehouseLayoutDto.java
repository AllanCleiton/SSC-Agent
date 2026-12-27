package com.allancleitonppma.sscagent.infrastructure.dto;

import java.util.List;

public record WarehouseLayoutDto(List<ChamberDto> chambers) {

    public record ChamberDto(String code, String name, int streetCount) {
    }
}