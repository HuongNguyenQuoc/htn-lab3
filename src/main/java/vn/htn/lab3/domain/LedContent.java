package vn.htn.lab3.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "led_contents", schema = "public")
public class LedContent {

    @Id
    @Column(name = "device_id")
    private Long deviceId;

    @Column(name = "playlist_json", nullable = false, columnDefinition = "text")
    private String playlistJson = "[]";

    @Column(nullable = false)
    private int brightness = 8;

    @Column(name = "auto_brightness", nullable = false)
    private boolean autoBrightness = false;

    @Column(nullable = false)
    private boolean power = true;

    @Column(name = "schedule_enabled", nullable = false)
    private boolean scheduleEnabled = false;

    @Column(name = "on_time", length = 5)
    private String onTime = "07:00";

    @Column(name = "off_time", length = 5)
    private String offTime = "22:00";

    @Column(nullable = false)
    private int version = 1;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public Long getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(Long deviceId) {
        this.deviceId = deviceId;
    }

    public String getPlaylistJson() {
        return playlistJson;
    }

    public void setPlaylistJson(String playlistJson) {
        this.playlistJson = playlistJson;
    }

    public int getBrightness() {
        return brightness;
    }

    public void setBrightness(int brightness) {
        this.brightness = brightness;
    }

    public boolean isAutoBrightness() {
        return autoBrightness;
    }

    public void setAutoBrightness(boolean autoBrightness) {
        this.autoBrightness = autoBrightness;
    }

    public boolean isPower() {
        return power;
    }

    public void setPower(boolean power) {
        this.power = power;
    }

    public boolean isScheduleEnabled() {
        return scheduleEnabled;
    }

    public void setScheduleEnabled(boolean scheduleEnabled) {
        this.scheduleEnabled = scheduleEnabled;
    }

    public String getOnTime() {
        return onTime;
    }

    public void setOnTime(String onTime) {
        this.onTime = onTime;
    }

    public String getOffTime() {
        return offTime;
    }

    public void setOffTime(String offTime) {
        this.offTime = offTime;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
