package com.allancleitonppma.sscagent.domain.model.entities.stockEntities;



public class Address implements Comparable<Address> {

    private  String original;
    private  String zone;
    private  String street;
    private  String module;
    private  String level;
    private  Integer peso;

    public Address() {}


    public Address(String original, String zone, String street, String module, String level, Integer peso) {
        this.original = original;
        this.zone = zone;
        this.street = street;
        this.module = module;
        this.level = level;
        this.peso = peso;
    }

    /**
     * Ordena os endereços pelo peso da posição física,
     * priorizando posições de menor dificuldade de coleta.
     */
    @Override
    public int compareTo(Address other) {
        return Integer.compare(this.peso, other.peso);
    }

    public String getOriginal() {
        return original;
    }

    public String getZone() {
        return zone;
    }

    public String getStreet() {
        return street;
    }

    public String getModule() {
        return module;
    }

    public String getLevel() {
        return level;
    }

    public Integer getPeso() {
        return peso;
    }

    /** Endereço de verdade, ou o marcador de sem endereço? */
    public boolean isAddressed() {
        return zone != null && !"XXXXX".equals(zone);
    }

    /** Código da câmara, igual ao code do WarehouseLayout. */
    public String chamberCode() {
        return zone;
    }

    /** Número da rua: R11 vira 11. */
    public int streetNumber() {
        return digitsOf(street);
    }

    /** Número do nível: A01 vira 1. */
    public int levelNumber() {
        return digitsOf(level);
    }

    /** Profundidade na rua: A, B ou C. */
    public String depth() {
        return module;
    }

    /** Código da posição no formato do addressProfile: 01B. */
    public String positionCode() {
        if (!isAddressed()) {
            return "XXX";
        }
        return String.format("%02d%s", levelNumber(), module);
    }

    private static int digitsOf(String value) {
        if (value == null) {
            return 0;
        }
        String digits = value.replaceAll("\\D", "");
        return digits.isEmpty() ? 0 : Integer.parseInt(digits);
    }

    @Override
    public String toString() {
        return "Address{" +
                "original='" + original + '\'' +
                ", zone='" + zone + '\'' +
                ", street='" + street + '\'' +
                ", module='" + module + '\'' +
                ", level='" + level + '\'' +
                ", peso=" + peso +
                '}';
    }
}

