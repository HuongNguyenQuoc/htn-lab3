package vn.htn.lab3.config;

public interface DeviceAccessChecker {
    boolean canAccess(String deviceUid, CurrentUser user);
}
