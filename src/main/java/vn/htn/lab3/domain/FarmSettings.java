package vn.htn.lab3.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "farm_settings", schema = "public")
public class FarmSettings {

    @Id
    @Column(name = "device_id")
    private Long deviceId;

    @Column(nullable = false, length = 16)
    private String mode = "AUTO";

    @Column(name = "soil_min", nullable = false)
    private double soilMin = 30.0;

    @Column(name = "soil_max", nullable = false)
    private double soilMax = 60.0;

    @Column(name = "temp_max", nullable = false)
    private double tempMax = 32.0;

    @Column(name = "light_min", nullable = false)
    private double lightMin = 300.0;

    @Column(name = "water_min", nullable = false)
    private double waterMin = 15.0;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(Long deviceId) {
        this.deviceId = deviceId;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public double getSoilMin() {
        return soilMin;
    }

    public void setSoilMin(double soilMin) {
        this.soilMin = soilMin;
    }

    public double getSoilMax() {
        return soilMax;
    }

    public void setSoilMax(double soilMax) {
        this.soilMax = soilMax;
    }

    public double getTempMax() {
        return tempMax;
    }

    public void setTempMax(double tempMax) {
        this.tempMax = tempMax;
    }

    public double getLightMin() {
        return lightMin;
    }

    public void setLightMin(double lightMin) {
        this.lightMin = lightMin;
    }

    public double getWaterMin() {
        return waterMin;
    }

    public void setWaterMin(double waterMin) {
        this.waterMin = waterMin;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
