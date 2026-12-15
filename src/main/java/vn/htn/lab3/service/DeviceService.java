package vn.htn.lab3.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import vn.htn.lab3.config.CurrentUser;
import vn.htn.lab3.config.DeviceAccessChecker;
import vn.htn.lab3.domain.Device;
import vn.htn.lab3.domain.FarmSettings;
import vn.htn.lab3.domain.LedContent;
import vn.htn.lab3.domain.Profile;
import vn.htn.lab3.repo.DeviceRepository;
import vn.htn.lab3.repo.FarmSettingsRepository;
import vn.htn.lab3.repo.LedContentRepository;
import vn.htn.lab3.repo.ProfileRepository;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DeviceService implements DeviceAccessChecker {

    private final DeviceRepository deviceRepository;
    private final ProfileRepository profileRepository;
    private final FarmSettingsRepository farmSettingsRepository;
    private final LedContentRepository ledContentRepository;
    private final ActivityLogService activityLogService;
    private final ObjectMapper objectMapper;

    public DeviceService(
            DeviceRepository deviceRepository,
            ProfileRepository profileRepository,
            FarmSettingsRepository farmSettingsRepository,
            LedContentRepository ledContentRepository,
            ActivityLogService activityLogService,
            ObjectMapper objectMapper
    ) {
        this.deviceRepository = deviceRepository;
        this.profileRepository = profileRepository;
        this.farmSettingsRepository = farmSettingsRepository;
        this.ledContentRepository = ledContentRepository;
        this.activityLogService = activityLogService;
        this.objectMapper = objectMapper;
    }

    public record DeviceView(
            Long id,
            String uid,
            String type,
            String name,
            String location,
            UUID ownerId,
            String ownerEmail,
            boolean online,
            Instant lastSeen,
            String statusJson,
            Instant createdAt
    ) {
    }

    @Override
    public boolean canAccess(String deviceUid, CurrentUser user) {
        if (user == null) {
            return false;
        }
        if (user.isAdmin()) {
            return true;
        }
        return deviceRepository.findByUid(deviceUid)
                .map(d -> d.getOwnerId() != null && d.getOwnerId().equals(user.id()))
                .orElse(false);
    }

    public Device requireDevice(String uid, CurrentUser user) {
        Device device = deviceRepository.findByUid(uid)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy thiết bị: " + uid));
        if (!user.isAdmin() && (device.getOwnerId() == null || !device.getOwnerId().equals(user.id()))) {
            throw ApiException.forbidden("Bạn không có quyền truy cập thiết bị: " + uid);
        }
        return device;
    }

    public Device requireDevice(String uid, String expectedType, CurrentUser user) {
        Device device = requireDevice(uid, user);
        if (!expectedType.equalsIgnoreCase(device.getType())) {
            throw ApiException.badRequest("Thiết bị " + uid + " không phải loại " + expectedType);
        }
        return device;
    }

    public List<DeviceView> listForUser(CurrentUser user, String typeFilter) {
        List<Device> devices;
        boolean hasType = typeFilter != null && !typeFilter.isBlank();
        if (user.isAdmin()) {
            devices = hasType
                    ? deviceRepository.findByTypeOrderByUidAsc(typeFilter.toLowerCase())
                    : deviceRepository.findAllByOrderByTypeAscUidAsc();
        } else {
            devices = hasType
                    ? deviceRepository.findByOwnerIdAndTypeOrderByUidAsc(user.id(), typeFilter.toLowerCase())
                    : deviceRepository.findByOwnerIdOrderByTypeAscUidAsc(user.id());
        }
        return toViews(devices);
    }

    @Transactional
    public DeviceView createDevice(String uid, String type, String name, String location, UUID ownerId, CurrentUser actor) {
        String cleanUid = uid == null ? "" : uid.trim().toLowerCase();
        if (!cleanUid.matches("^[a-z0-9][a-z0-9-_]{1,62}$")) {
            throw ApiException.badRequest("UID chỉ gồm chữ thường, số, dấu - hoặc _ (2-63 ký tự)");
        }
        String cleanType = type == null ? "" : type.trim().toLowerCase();
        if (!"farm".equals(cleanType) && !"led".equals(cleanType)) {
            throw ApiException.badRequest("Loại thiết bị phải là 'farm' hoặc 'led'");
        }
        if (deviceRepository.existsByUid(cleanUid)) {
            throw ApiException.conflict("UID thiết bị đã tồn tại: " + cleanUid);
        }
        if (ownerId != null && !profileRepository.existsById(ownerId)) {
            throw ApiException.notFound("Không tìm thấy chủ sở hữu được chọn");
        }

        Instant now = Instant.now();
        Device device = new Device();
        device.setUid(cleanUid);
        device.setType(cleanType);
        device.setName(name == null || name.isBlank() ? cleanUid : name.trim());
        device.setLocation(location == null ? "" : location.trim());
        device.setOwnerId(ownerId);
        device.setOnline(false);
        device.setCreatedAt(now);
        device.setUpdatedAt(now);
        Device saved = deviceRepository.save(device);

        ensureDeviceDefaults(saved);

        activityLogService.record(actor, saved.getUid(), "DEVICE_CREATE",
                "Tạo thiết bị " + saved.getType() + " (" + saved.getName() + ")");
        return toView(saved, ownerId != null ? profileRepository.findById(ownerId).orElse(null) : null);
    }

    @Transactional
    public void ensureDeviceDefaults(Device device) {
        if ("farm".equals(device.getType()) && !farmSettingsRepository.existsById(device.getId())) {
            FarmSettings fs = new FarmSettings();
            fs.setDeviceId(device.getId());
            fs.setMode("AUTO");
            fs.setSoilMin(30.0);
            fs.setSoilMax(60.0);
            fs.setTempMax(32.0);
            fs.setLightMin(300.0);
            fs.setWaterMin(15.0);
            fs.setUpdatedAt(Instant.now());
            farmSettingsRepository.save(fs);
        } else if ("led".equals(device.getType()) && !ledContentRepository.existsById(device.getId())) {
            LedContent lc = new LedContent();
            lc.setDeviceId(device.getId());
            lc.setPlaylistJson(objectMapper.writeValueAsString(List.of(
                    Map.of("text", "Chào mừng đến cửa hàng!", "effect", "SCROLL_LEFT", "speed", 55, "pause", 1500)
            )));
            lc.setBrightness(8);
            lc.setAutoBrightness(false);
            lc.setPower(true);
            lc.setScheduleEnabled(false);
            lc.setOnTime("07:00");
            lc.setOffTime("22:00");
            lc.setVersion(1);
            lc.setUpdatedAt(Instant.now());
            ledContentRepository.save(lc);
        }
    }

    @Transactional
    public DeviceView updateDevice(String uid, String name, String location, CurrentUser actor) {
        Device device = requireDevice(uid, actor);
        if (name != null && !name.isBlank()) {
            device.setName(name.trim());
        }
        if (location != null) {
            device.setLocation(location.trim());
        }
        device.setUpdatedAt(Instant.now());
        Device saved = deviceRepository.save(device);
        activityLogService.record(actor, saved.getUid(), "DEVICE_UPDATE",
                "Cập nhật tên/vị trí: " + saved.getName() + " - " + saved.getLocation());
        Profile owner = saved.getOwnerId() != null ? profileRepository.findById(saved.getOwnerId()).orElse(null) : null;
        return toView(saved, owner);
    }

    @Transactional
    public DeviceView assignOwner(String uid, UUID ownerId, CurrentUser actor) {
        Device device = deviceRepository.findByUid(uid)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy thiết bị: " + uid));
        Profile owner = null;
        if (ownerId != null) {
            owner = profileRepository.findById(ownerId)
                    .orElseThrow(() -> ApiException.notFound("Không tìm thấy người dùng: " + ownerId));
        }
        device.setOwnerId(ownerId);
        device.setUpdatedAt(Instant.now());
        Device saved = deviceRepository.save(device);
        activityLogService.record(actor, saved.getUid(), "DEVICE_ASSIGN",
                "Gán chủ sở hữu: " + (owner != null ? owner.getEmail() : "Chưa gán"));
        return toView(saved, owner);
    }

    @Transactional
    public void deleteDevice(String uid, CurrentUser actor) {
        Device device = deviceRepository.findByUid(uid)
                .orElseThrow(() -> ApiException.notFound("Không tìm thấy thiết bị: " + uid));
        deviceRepository.delete(device);
        activityLogService.record(actor, uid, "DEVICE_DELETE", "Xóa thiết bị " + device.getName());
    }

    private List<DeviceView> toViews(List<Device> devices) {
        Map<UUID, Profile> profiles = profileRepository.findAll().stream()
                .collect(Collectors.toMap(Profile::getId, Function.identity()));
        return devices.stream()
                .map(d -> toView(d, d.getOwnerId() != null ? profiles.get(d.getOwnerId()) : null))
                .toList();
    }

    private DeviceView toView(Device d, Profile owner) {
        return new DeviceView(
                d.getId(),
                d.getUid(),
                d.getType(),
                d.getName(),
                d.getLocation(),
                d.getOwnerId(),
                owner != null ? owner.getEmail() : null,
                d.isOnline(),
                d.getLastSeen(),
                d.getStatusJson(),
                d.getCreatedAt()
        );
    }
}
