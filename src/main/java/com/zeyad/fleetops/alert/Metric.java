package com.zeyad.fleetops.alert;

public enum Metric {
    TEMPERATURE_C("temperature_c") {
        @Override
        public Double extract(Double temperatureC, Double currentA, Double vibrationMmS, Double batteryPct) {
            return temperatureC;
        }
    },
    CURRENT_A("current_a") {
        @Override
        public Double extract(Double temperatureC, Double currentA, Double vibrationMmS, Double batteryPct) {
            return currentA;
        }
    },
    VIBRATION_MM_S("vibration_mm_s") {
        @Override
        public Double extract(Double temperatureC, Double currentA, Double vibrationMmS, Double batteryPct) {
            return vibrationMmS;
        }
    },
    BATTERY_PCT("battery_pct") {
        @Override
        public Double extract(Double temperatureC, Double currentA, Double vibrationMmS, Double batteryPct) {
            return batteryPct;
        }
    };

    private final String wireName;

    Metric(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public abstract Double extract(Double temperatureC, Double currentA, Double vibrationMmS, Double batteryPct);
}
