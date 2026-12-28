package com.allancleitonppma.sscagent.infrastructure.config;

import com.allancleitonppma.sscagent.application.ports.WarehouseLayoutRepository;
import com.allancleitonppma.sscagent.domain.model.warehouse.AccessProfile;
import com.allancleitonppma.sscagent.domain.model.warehouse.WarehouseLayout;
import com.allancleitonppma.sscagent.infrastructure.dto.AddressProfile;
import com.allancleitonppma.sscagent.infrastructure.dto.WarehouseLayoutDto;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class JsonWarehouseLayoutRepository implements WarehouseLayoutRepository {

    private final Path dataDir;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JsonWarehouseLayoutRepository() {
        this(Path.of("Data"));
    }

    public JsonWarehouseLayoutRepository(Path dataDir) {
        this.dataDir = dataDir;
    }

    @Override
    public WarehouseLayout loadLayout() throws IOException {
        WarehouseLayoutDto dto = objectMapper.readValue(
                dataDir.resolve("warehouse-layout.json").toFile(),
                WarehouseLayoutDto.class);

        List<WarehouseLayout.ChamberLayout> chambers = dto.chambers().stream()
                .map(chamber -> new WarehouseLayout.ChamberLayout(
                        chamber.code(), chamber.name(), chamber.streetCount()))
                .toList();

        return new WarehouseLayout(chambers);
    }

    @Override
    public AccessProfile loadAccessProfile() throws IOException {
        return new AccessProfile(
                new AddressProfileLoader()
                        .load(dataDir.resolve("addressProfile.yaml"))
                        .getAddressProfile());
    }

    public void saveLayout(WarehouseLayout layout) throws IOException {
        WarehouseLayoutDto dto = new WarehouseLayoutDto(
                layout.chambers().stream()
                        .map(chamber -> new WarehouseLayoutDto.ChamberDto(
                                chamber.code(), chamber.name(),
                                chamber.streetCount()))
                        .toList());
        Path file = dataDir.resolve("warehouse-layout.json");
        Files.createDirectories(dataDir);
        new ObjectMapper()
                .writerWithDefaultPrettyPrinter()
                .writeValue(file.toFile(), dto);
    }

    public void saveAccessProfile(AccessProfile profile)
            throws IOException {
        AddressProfile dto = new AddressProfile();
        dto.setAddressProfile(new java.util.TreeMap<>(profile.weights()));
        Path file = dataDir.resolve("addressProfile.yaml");
        Files.createDirectories(dataDir);
        new tools.jackson.dataformat.yaml.YAMLMapper()
                .writeValue(file.toFile(), dto);
    }
}